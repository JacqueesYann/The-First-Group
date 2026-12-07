package com.xuejitai.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.xuejitai.entity.Clazz;
import org.apache.ibatis.annotations.Mapper;

/** 班级：单表操作走 BaseMapper，复杂查询在 Service 里用 QueryWrapper 组装 */
@Mapper
public interface ClazzMapper extends BaseMapper<Clazz> {
}
