package com.xuejitai.controller;

import com.xuejitai.common.ApiResponse;
import com.xuejitai.common.Guards;
import com.xuejitai.dto.BatchRequest;
import com.xuejitai.dto.CourseRequest;
import com.xuejitai.dto.MembersRequest;
import com.xuejitai.dto.NameRequest;
import com.xuejitai.dto.SaveGradesRequest;
import com.xuejitai.dto.VersionRequest;
import com.xuejitai.service.BatchService;
import com.xuejitai.service.ChangeService;
import com.xuejitai.service.CourseService;
import com.xuejitai.service.GradeCsvService;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import javax.validation.Valid;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;

/** 课程、批次成绩、成员、变更记录（教师端） */
@RestController
@RequestMapping("/api")
public class CourseController {

    private final CourseService courseService;
    private final BatchService batchService;
    private final ChangeService changeService;
    private final GradeCsvService gradeCsvService;

    public CourseController(CourseService courseService, BatchService batchService, ChangeService changeService,
                            GradeCsvService gradeCsvService) {
        this.courseService = courseService;
        this.batchService = batchService;
        this.changeService = changeService;
        this.gradeCsvService = gradeCsvService;
    }

    @GetMapping("/courses")
    public ApiResponse list() {
        Guards.teacher();
        return ApiResponse.ok(courseService.list());
    }

    @PostMapping("/courses")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse create(@Valid @RequestBody CourseRequest req) {
        Guards.teacher();
        return ApiResponse.ok(courseService.create(req.getCode(), req.getName()));
    }

    @GetMapping("/courses/{code}")
    public ApiResponse detail(@PathVariable String code) {
        Guards.teacher();
        return ApiResponse.ok(courseService.detail(code));
    }

    @PatchMapping("/courses/{code}")
    public ApiResponse rename(@PathVariable String code, @Valid @RequestBody NameRequest req) {
        Guards.teacher();
        return ApiResponse.ok("课程名称已更新", courseService.rename(code, req.getName()));
    }

    @DeleteMapping("/courses/{code}")
    public ApiResponse delete(@PathVariable String code) {
        Guards.teacher();
        return ApiResponse.ok("课程已删除", courseService.delete(code));
    }

    @PostMapping("/courses/{code}/batches")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse createBatch(@PathVariable String code, @Valid @RequestBody BatchRequest req) {
        Guards.teacher();
        return ApiResponse.ok("批次已开设", batchService.createBatch(code, req.getKlass(), req.getClassId(), req.getSemesterId()));
    }

    @DeleteMapping("/courses/{code}/batches/{klass}")
    public ApiResponse deleteBatch(@PathVariable String code, @PathVariable String klass) {
        Guards.teacher();
        return ApiResponse.ok("批次已删除", batchService.deleteBatch(code, klass));
    }

    @GetMapping("/courses/{code}/stats")
    public ApiResponse stats(@PathVariable String code) {
        Guards.teacher();
        return ApiResponse.ok(courseService.stats(code));
    }

    @GetMapping("/courses/{code}/batches/{klass}")
    public ApiResponse batch(@PathVariable String code, @PathVariable String klass) {
        Guards.teacher();
        return ApiResponse.ok(batchService.detail(code, klass));
    }

    @GetMapping("/courses/{code}/batches/{klass}/history")
    public ApiResponse history(@PathVariable String code, @PathVariable String klass,
                               @RequestParam(required = false) Integer revision) {
        Guards.teacher();
        return ApiResponse.ok(batchService.history(code, klass, revision));
    }

    @PostMapping("/courses/{code}/batches/{klass}/history/{revision}/restore")
    public ApiResponse restore(@PathVariable String code, @PathVariable String klass,
                               @PathVariable int revision, @Valid @RequestBody VersionRequest request) {
        Guards.teacher();
        return ApiResponse.ok(batchService.restore(code, klass, revision, request.getVersion()));
    }

    @PutMapping("/courses/{code}/batches/{klass}/grades")
    public ApiResponse saveGrades(@PathVariable String code, @PathVariable String klass,
                                  @Valid @RequestBody SaveGradesRequest req) {
        Guards.teacher();
        return ApiResponse.ok("已阶段性保存（草稿，不公布）", batchService.saveGrades(code, klass, req));
    }

    @GetMapping("/courses/{code}/batches/{klass}/grades.csv")
    public ResponseEntity<byte[]> exportGrades(@PathVariable String code, @PathVariable String klass) {
        Guards.teacher();
        byte[] body = gradeCsvService.export(code, klass);
        ContentDisposition disposition = ContentDisposition.attachment()
                .filename(code + "_" + klass + "_成绩.csv", StandardCharsets.UTF_8).build();
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(body);
    }

    @PostMapping("/courses/{code}/batches/{klass}/grades/preview")
    public ApiResponse previewGrades(@PathVariable String code, @PathVariable String klass,
                                     @RequestParam Integer version, @RequestBody byte[] content) {
        Guards.teacher();
        return ApiResponse.ok("复核完成", gradeCsvService.preview(code, klass, version, content));
    }

    @PostMapping("/courses/{code}/batches/{klass}/grades/import")
    public ApiResponse importGrades(@PathVariable String code, @PathVariable String klass,
                                    @RequestParam Integer version, @RequestBody byte[] content) {
        Guards.teacher();
        return ApiResponse.ok("已导入（草稿，不公布）", gradeCsvService.importCsv(code, klass, version, content));
    }

    @PostMapping("/courses/{code}/batches/{klass}/confirm")
    public ApiResponse confirm(@PathVariable String code, @PathVariable String klass,
                               @Valid @RequestBody VersionRequest req) {
        Guards.teacher();
        return ApiResponse.ok("已最终确认并公布", batchService.confirm(code, klass, req.getVersion()));
    }

    @PostMapping("/courses/{code}/batches/{klass}/reopen")
    public ApiResponse reopen(@PathVariable String code, @PathVariable String klass,
                              @Valid @RequestBody VersionRequest req) {
        Guards.teacher();
        return ApiResponse.ok("已退回草稿，公布已撤销", batchService.reopen(code, klass, req.getVersion()));
    }

    @PostMapping("/courses/{code}/batches/{klass}/members")
    public ApiResponse addMembers(@PathVariable String code, @PathVariable String klass,
                                  @Valid @RequestBody MembersRequest req) {
        Guards.teacher();
        return ApiResponse.ok(batchService.addMembers(code, klass, req.getNos()));
    }

    @DeleteMapping("/courses/{code}/batches/{klass}/members/{no}")
    public ApiResponse removeMember(@PathVariable String code, @PathVariable String klass,
                                    @PathVariable String no) {
        Guards.teacher();
        return ApiResponse.ok(batchService.removeMember(code, klass, no));
    }

    @GetMapping("/changes")
    public ApiResponse changes(@RequestParam(required = false) String course,
                               @RequestParam(defaultValue = "10") int limit) {
        Guards.teacher();
        return ApiResponse.ok(changeService.recent(course, limit));
    }

    @GetMapping("/changes/page")
    public ApiResponse changePage(@RequestParam(required = false) String course,
                                  @RequestParam(required = false) String kind,
                                  @RequestParam(required = false) String keyword,
                                  @RequestParam(required = false) String from,
                                  @RequestParam(required = false) String to,
                                  @RequestParam(defaultValue = "1") int page,
                                  @RequestParam(defaultValue = "20") int size) {
        Guards.teacher();
        return ApiResponse.ok(changeService.page(course, kind, keyword, from, to, page, size));
    }
}
