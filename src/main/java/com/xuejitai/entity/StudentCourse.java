package com.xuejitai.entity;

import com.baomidou.mybatisplus.annotation.TableName;

/**
 * 学生选课成绩：历史学期与「非本系统课程」的成绩。
 * 当前学期若命中本系统课程（t_course + 学生所在班级的批次），以批次状态为准，见 StudentGradeService。
 */
@TableName("t_student_course")
public class StudentCourse {
    private Long id;
    private String studentNo;
    private String semesterId;
    private String courseCode;
    private String courseName;
    private String teacherName;
    private String status;
    private Integer score;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getStudentNo() { return studentNo; }
    public void setStudentNo(String studentNo) { this.studentNo = studentNo; }
    public String getSemesterId() { return semesterId; }
    public void setSemesterId(String semesterId) { this.semesterId = semesterId; }
    public String getCourseCode() { return courseCode; }
    public void setCourseCode(String courseCode) { this.courseCode = courseCode; }
    public String getCourseName() { return courseName; }
    public void setCourseName(String courseName) { this.courseName = courseName; }
    public String getTeacherName() { return teacherName; }
    public void setTeacherName(String teacherName) { this.teacherName = teacherName; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public Integer getScore() { return score; }
    public void setScore(Integer score) { this.score = score; }
}
