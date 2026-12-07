package com.xuejitai.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.xuejitai.entity.StudentCourse;
import org.apache.ibatis.annotations.Mapper;

/** 学生选课成绩：单表操作走 BaseMapper，复杂查询在 Service 里用 QueryWrapper 组装 */
@Mapper
public interface StudentCourseMapper extends BaseMapper<StudentCourse> {
}
