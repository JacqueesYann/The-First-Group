package com.xuejitai.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.xuejitai.entity.Semester;
import org.apache.ibatis.annotations.Mapper;

/** 学期：单表操作走 BaseMapper，复杂查询在 Service 里用 QueryWrapper 组装 */
@Mapper
public interface SemesterMapper extends BaseMapper<Semester> {
}
