package com.xuejitai.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.xuejitai.entity.StatusChange;
import org.apache.ibatis.annotations.Mapper;

/** 学籍异动：只插入与查询，不提供更新/删除 */
@Mapper
public interface StatusChangeMapper extends BaseMapper<StatusChange> {
}
