package com.xuejitai.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.xuejitai.entity.ChangeLog;
import org.apache.ibatis.annotations.Mapper;

/** 变更记录：单表操作走 BaseMapper，复杂查询在 Service 里用 QueryWrapper 组装 */
@Mapper
public interface ChangeLogMapper extends BaseMapper<ChangeLog> {
}
