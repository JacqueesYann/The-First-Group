package com.xuejitai.service;

import com.xuejitai.common.ApiException;
import com.xuejitai.common.ApiResponse;
import com.xuejitai.common.ScoreUtil;
import com.xuejitai.dto.GradeItem;
import com.xuejitai.dto.SaveGradesRequest;
import com.xuejitai.entity.Batch;
import com.xuejitai.entity.Grade;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 批次成绩的 CSV 导出 / 导入。
 * 格式：表头「学号,姓名,成绩」，每行一名学生；成绩留空表示未录入。
 * 预览和写入共享名单核验，写入时由 BatchService 再做版本校验和事务保存。
 */
@Service
public class GradeCsvService {

    static final String HEADER = "学号,姓名,成绩";
    private static final int MAX_BYTES = 1024 * 1024;
    private static final int MAX_ROWS = 2000;
    private static final byte[] UTF8_BOM = {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};

    private final BatchService batchService;

    public GradeCsvService(BatchService batchService) {
        this.batchService = batchService;
    }

    private List<String> identity(Batch batch, String code) {
        return java.util.Arrays.asList("XJT:" + batch.getSemesterId(), "course:" + code, "batch:" + batch.getId());
    }

    /** 带 UTF-8 BOM，Excel 直接双击打开不乱码 */
    public byte[] export(String code, String klass) {
        Batch batch = batchService.requireBatch(code, klass);
        StringBuilder sb = new StringBuilder();
        for (String value : identity(batch, code)) {
            if (sb.length() > 0) sb.append(',');
            sb.append(cell(value));
        }
        sb.append("\r\n").append(HEADER).append("\r\n");
        for (Grade g : batchService.gradesOf(batch.getId())) {
            sb.append(cell(g.getStudentNo())).append(',')
                    .append(cell(g.getStudentName())).append(',')
                    .append(g.getScore() == null ? "" : g.getScore().toString())
                    .append("\r\n");
        }
        byte[] body = sb.toString().getBytes(StandardCharsets.UTF_8);
        byte[] out = new byte[UTF8_BOM.length + body.length];
        System.arraycopy(UTF8_BOM, 0, out, 0, UTF8_BOM.length);
        System.arraycopy(body, 0, out, UTF8_BOM.length, body.length);
        return out;
    }

    /**
     * 成绩为空的行跳过（不清空已有成绩），避免一张只填了部分学生的表把其他人的分数抹掉。
     */
    @Transactional
    public Map<String, Object> importCsv(String code, String klass, Integer version, byte[] content) {
        return process(code, klass, version, content, false);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> preview(String code, String klass, Integer version, byte[] content) {
        return process(code, klass, version, content, true);
    }

    private Map<String, Object> process(String code, String klass, Integer version, byte[] content, boolean preview) {
        if (content == null || content.length == 0) {
            throw ApiException.badRequest("INVALID_CSV", "文件为空");
        }
        if (content.length > MAX_BYTES) {
            throw ApiException.badRequest("INVALID_CSV", "文件超过 1MB");
        }
        List<List<String>> records = parseRecords(decode(content));
        Batch batch = batchService.requireBatch(code, klass);
        if ("confirmed".equals(batch.getStatus())) {
            throw ApiException.forbidden("CONFIRMED_LOCKED", "该批次已公布，请先退回草稿");
        }
        batchService.checkVersion(batch, version);
        Map<String, Grade> roster = new java.util.LinkedHashMap<>();
        for (Grade g : batchService.gradesOf(batch.getId())) roster.put(g.getStudentNo(), g);
        List<Map<String, Object>> changes = new ArrayList<>();
        List<Map<String, Object>> identityErrors = new ArrayList<>();
        int added = 0, crossed = 0;
        List<GradeItem> items = new ArrayList<GradeItem>();
        List<Map<String, Object>> offenders = new ArrayList<Map<String, Object>>();
        Set<String> seen = new HashSet<String>();
        int skipped = 0;
        List<String> header = java.util.Arrays.asList("学号", "姓名", "成绩");
        if (records.isEmpty() || !identity(batch, code).equals(records.get(0))) {
            throw ApiException.badRequest("CSV_BATCH_MISMATCH", "文件缺少批次标识或学期、课程、批次不符，请重新导出目标批次模板");
        }
        int first = records.size() > 1 && header.equals(records.get(1)) ? 2 : 1;
        if (records.size() - first > MAX_ROWS) {
            throw ApiException.badRequest("INVALID_CSV", "单次最多导入 " + MAX_ROWS + " 条记录");
        }
        for (int i = first; i < records.size(); i++) {
            List<String> cols = records.get(i);
            int lineNo = i + 1;
            String no = cols.isEmpty() ? "" : cols.get(0).trim();
            String rowError = null;
            if (cols.size() != 3) {
                rowError = "第 " + lineNo + " 条记录必须恰有三列：" + HEADER;
            } else if (!no.matches("\\d{6,12}")) {
                rowError = "第 " + lineNo + " 条记录学号无效";
            } else if (!seen.add(no)) {
                rowError = "第 " + lineNo + " 行学号 " + no + " 重复";
            }
            if (rowError != null) {
                if (!preview) throw ApiException.badRequest("INVALID_CSV", rowError);
                offenders.add(ApiResponse.map("record", lineNo, "no", no, "reason", rowError,
                        "name", cols.size() > 1 ? cols.get(1) : "", "value", cols.size() > 2 ? cols.get(2) : ""));
                continue;
            }
            String raw = cols.get(2).trim();
            if (raw.isEmpty()) {
                skipped++;
                continue;
            }
            if (!raw.matches("[0-9]+(?:\\.0+)?") || Double.parseDouble(raw) > 100) {
                offenders.add(ApiResponse.map("record", lineNo, "no", no, "name", cols.get(1).trim(), "value", raw,
                        "reason", "第 " + lineNo + " 行：请输入 0–100 的整数"));
                continue;
            }
            Double score = Double.valueOf(raw);
            Grade student = roster.get(no);
            String name = cols.get(1).trim();
            String expected = student == null ? "" : student.getStudentName();
            if (student == null || !(name.equals(expected) ||
                    (expected.matches("^[=+@-].*") && name.equals("'" + expected)))) {
                identityErrors.add(ApiResponse.map("record", lineNo, "no", no, "name", name, "value", raw, "reason",
                        "第 " + lineNo + " 条：" + (student == null ? "不在本批次" : "姓名应为 " + expected)));
                continue;
            }
            Integer old = student.getScore();
            int next = score.intValue();
            if (old == null || old != next) {
                boolean crossing = old != null && (old < ScoreUtil.PASS_LINE) != (next < ScoreUtil.PASS_LINE);
                if (old == null) added++;
                if (crossing) crossed++;
                changes.add(ApiResponse.map("no", no, "name", expected, "from", old, "to", next,
                        "crossing", crossing, "record", lineNo));
            }
            GradeItem item = new GradeItem();
            item.setNo(no);
            item.setScore(score);
            items.add(item);
        }
        if (preview) {
            offenders.addAll(identityErrors);
            List<Map<String, Object>> missing = new ArrayList<>();
            for (Grade g : roster.values()) {
                if (g.getScore() == null && !seen.contains(g.getStudentNo())) {
                    missing.add(ApiResponse.map("no", g.getStudentNo(), "name", g.getStudentName()));
                }
            }
            return ApiResponse.map("changes", changes, "added", added, "crossed", crossed,
                    "unchanged", items.size() - changes.size(), "skipped", skipped,
                    "offenders", offenders, "absentMissing", missing);
        }
        if (!offenders.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_SCORE",
                    "有 " + offenders.size() + " 处非法值，请修正后再导入", ApiResponse.map("offenders", offenders));
        }

        if (!identityErrors.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "ROSTER_MISMATCH",
                    "学号和姓名与批次名单不符", ApiResponse.map("offenders", identityErrors));
        }
        if (items.isEmpty()) throw ApiException.badRequest("EMPTY_IMPORT", "没有可导入的成绩");
        if (changes.isEmpty()) {
            Map<String, Object> same = batchService.detail(code, klass);
            same.put("changed", 0);
            same.put("imported", items.size());
            same.put("skipped", skipped);
            return same;
        }
        SaveGradesRequest req = new SaveGradesRequest();
        req.setVersion(version);
        req.setGrades(items);
        Map<String, Object> result = batchService.saveGrades(code, klass, req, "CSV 导入");
        result.put("imported", items.size());
        result.put("skipped", skipped);
        return result;
    }

    /** Excel 另存为 CSV 在中文 Windows 上默认是 GBK：严格按 UTF-8 解码失败时退回 GBK */
    private static String decode(byte[] content) {
        int offset = 0;
        if (content.length >= 3 && content[0] == UTF8_BOM[0] && content[1] == UTF8_BOM[1] && content[2] == UTF8_BOM[2]) {
            offset = 3;
        }
        ByteBuffer buf = ByteBuffer.wrap(content, offset, content.length - offset);
        try {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(buf).toString();
        } catch (CharacterCodingException e) {
            if (offset == 0) {
                try {
                    return Charset.forName("GBK").newDecoder()
                            .decode(ByteBuffer.wrap(content)).toString();
                } catch (CharacterCodingException invalidGbk) {
                    // 两种编码均未通过严格解码。
                }
            }
            throw ApiException.badRequest("INVALID_CSV", "文件编码无效，请使用 UTF-8 或 GBK");
        }
    }

    /** CSV record parser. Quoted fields may contain line breaks. */
    static List<String> parseLine(String line) {
        return parseRecords(line).get(0);
    }

    private static List<List<String>> parseRecords(String csv) {
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder value = new StringBuilder();
        boolean quoted = false;
        boolean closed = false;
        for (int i = 0; i <= csv.length(); i++) {
            boolean end = i == csv.length();
            char c = end ? '\n' : csv.charAt(i);
            if (quoted) {
                if (end) throw ApiException.badRequest("INVALID_CSV", "引号字段未闭合");
                if (c == '"' && i + 1 < csv.length() && csv.charAt(i + 1) == '"') {
                    value.append('"');
                    i++;
                } else if (c == '"') {
                    quoted = false;
                    closed = true;
                } else {
                    value.append(c);
                }
            } else if (c == ',' || c == '\r' || c == '\n') {
                row.add(value.toString());
                value.setLength(0);
                closed = false;
                if (c != ',') {
                    if (row.size() > 1 || !row.get(0).trim().isEmpty()) rows.add(row);
                    if (rows.size() > MAX_ROWS + 2) {
                        throw ApiException.badRequest("INVALID_CSV", "单次最多导入 " + MAX_ROWS + " 条记录");
                    }
                    row = new ArrayList<>();
                    if (c == '\r' && i + 1 < csv.length() && csv.charAt(i + 1) == '\n') i++;
                }
            } else if (c == '"' && !closed && value.length() == 0) {
                quoted = true;
            } else {
                if (closed || c == '"') throw ApiException.badRequest("INVALID_CSV", "CSV 引号位置无效");
                value.append(c);
            }
        }
        return rows;
    }

    /** 转义逗号/引号；以 = + - @ 开头的文本加前缀 '，防止 Excel 把它当公式执行 */
    static String cell(String value) {
        String v = value == null ? "" : value;
        if (!v.isEmpty() && "=+-@".indexOf(v.charAt(0)) >= 0) {
            v = "'" + v;
        }
        if (v.contains(",") || v.contains("\"") || v.contains("\n") || v.contains("\r")) {
            v = "\"" + v.replace("\"", "\"\"") + "\"";
        }
        return v;
    }
}
