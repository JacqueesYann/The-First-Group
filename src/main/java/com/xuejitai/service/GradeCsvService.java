package com.xuejitai.service;

import com.xuejitai.common.ApiException;
import com.xuejitai.common.ApiResponse;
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
 * 导入只负责解析，校验（0–100 整数、学生须在批次内、已确认只读、版本号）全部复用 BatchService.saveGrades。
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

    /** 带 UTF-8 BOM，Excel 直接双击打开不乱码 */
    public byte[] export(String code, String klass) {
        Batch batch = batchService.requireBatch(code, klass);
        StringBuilder sb = new StringBuilder(HEADER).append("\r\n");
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
        if (content == null || content.length == 0) {
            throw ApiException.badRequest("INVALID_CSV", "文件为空");
        }
        if (content.length > MAX_BYTES) {
            throw ApiException.badRequest("INVALID_CSV", "文件超过 1MB");
        }
        String[] lines = decode(content).split("\r\n|\n|\r");
        if (lines.length > MAX_ROWS + 1) {
            throw ApiException.badRequest("INVALID_CSV", "单次最多导入 " + MAX_ROWS + " 行");
        }

        List<GradeItem> items = new ArrayList<GradeItem>();
        List<Map<String, Object>> offenders = new ArrayList<Map<String, Object>>();
        Set<String> seen = new HashSet<String>();
        int skipped = 0;
        for (int i = 0; i < lines.length; i++) {
            if (lines[i].trim().isEmpty()) {
                continue;
            }
            List<String> cols = parseLine(lines[i]);
            String no = cols.get(0).trim();
            if (i == 0 && !no.matches("\\d+")) {
                continue;                       // 表头
            }
            int lineNo = i + 1;
            if (cols.size() < 3) {
                throw ApiException.badRequest("INVALID_CSV", "第 " + lineNo + " 行列数不足，应为：" + HEADER);
            }
            if (!seen.add(no)) {
                throw ApiException.badRequest("INVALID_CSV", "第 " + lineNo + " 行学号 " + no + " 重复");
            }
            String raw = cols.get(2).trim();
            if (raw.isEmpty()) {
                skipped++;
                continue;
            }
            Double score;
            try {
                score = Double.valueOf(raw);
            } catch (NumberFormatException e) {
                offenders.add(ApiResponse.map("no", no, "name", cols.get(1).trim(), "value", raw,
                        "reason", "第 " + lineNo + " 行：请输入 0–100 的整数"));
                continue;
            }
            GradeItem item = new GradeItem();
            item.setNo(no);
            item.setScore(score);
            items.add(item);
        }
        if (!offenders.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_SCORE",
                    "有 " + offenders.size() + " 处非法值，请修正后再导入", ApiResponse.map("offenders", offenders));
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
            return new String(content, offset, content.length - offset, Charset.forName("GBK"));
        }
    }

    /** 单行 CSV：支持双引号包裹与 "" 转义 */
    static List<String> parseLine(String line) {
        List<String> out = new ArrayList<String>();
        StringBuilder cur = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (quoted) {
                if (c == '"' && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                    cur.append('"');
                    i++;
                } else if (c == '"') {
                    quoted = false;
                } else {
                    cur.append(c);
                }
            } else if (c == '"') {
                quoted = true;
            } else if (c == ',') {
                out.add(cur.toString());
                cur.setLength(0);
            } else {
                cur.append(c);
            }
        }
        out.add(cur.toString());
        return out;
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
