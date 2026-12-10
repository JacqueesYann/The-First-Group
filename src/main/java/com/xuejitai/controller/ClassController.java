package com.xuejitai.controller;

import com.xuejitai.common.ApiResponse;
import com.xuejitai.common.Guards;
import com.xuejitai.dto.EnrollmentRequest;
import com.xuejitai.dto.NameRequest;
import com.xuejitai.dto.StudentRequest;
import com.xuejitai.dto.TransferRequest;
import com.xuejitai.service.ClassService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import javax.validation.Valid;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** 班级与学生（教师端） */
@RestController
@RequestMapping("/api")
public class ClassController {

    private final ClassService classService;

    public ClassController(ClassService classService) {
        this.classService = classService;
    }

    @GetMapping("/classes")
    public ApiResponse list() {
        Guards.teacher();
        return ApiResponse.ok(classService.list());
    }

    @GetMapping("/classes/{name}/students")
    public ApiResponse roster(@PathVariable String name) {
        Guards.teacher();
        return ApiResponse.ok(classService.roster(name));
    }

    @PostMapping("/classes")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse create(@Valid @RequestBody NameRequest req) {
        Guards.teacher();
        return ApiResponse.ok(classService.create(req.getName()));
    }

    @PatchMapping("/classes/{name}")
    public ApiResponse rename(@PathVariable String name, @Valid @RequestBody NameRequest req) {
        Guards.teacher();
        return ApiResponse.ok(classService.rename(name, req.getName()));
    }

    @DeleteMapping("/classes/{name}")
    public ApiResponse delete(@PathVariable String name) {
        Guards.teacher();
        return ApiResponse.ok("班级已删除，学生与成绩保留", classService.delete(name));
    }

    @PostMapping("/classes/{name}/students")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse addStudent(@PathVariable String name, @Valid @RequestBody StudentRequest req) {
        Guards.teacher();
        return ApiResponse.ok(classService.addStudent(name, req.getNo(), req.getName()));
    }

    @PatchMapping("/students/{no}")
    public ApiResponse renameStudent(@PathVariable String no, @Valid @RequestBody NameRequest req) {
        Guards.teacher();
        return ApiResponse.ok(classService.renameStudent(no, req.getName()));
    }

    @PostMapping("/students/{no}/transfer")
    public ApiResponse transfer(@PathVariable String no, @Valid @RequestBody TransferRequest req) {
        Guards.teacher();
        return ApiResponse.ok(classService.transfer(no, req.getToClass()));
    }

    @GetMapping("/students/unassigned")
    public ApiResponse unassigned() {
        Guards.teacher();
        return ApiResponse.ok(classService.unassigned());
    }

    /** 编辑学籍档案：入学年份 / 专业 / 学籍状态，变化即写异动记录 */
    @PatchMapping("/students/{no}/enrollment")
    public ApiResponse updateEnrollment(@PathVariable String no, @RequestBody EnrollmentRequest req) {
        Guards.teacher();
        return ApiResponse.ok("学籍信息已更新", classService.updateEnrollment(no, req));
    }

    /** 学籍异动流水：student 为空返回全部，limit 最大 200 */
    @GetMapping("/status-changes")
    public ApiResponse statusChanges(@RequestParam(required = false) String student,
                                     @RequestParam(defaultValue = "50") int limit) {
        Guards.teacher();
        return ApiResponse.ok(classService.statusChanges(student, limit));
    }
}
