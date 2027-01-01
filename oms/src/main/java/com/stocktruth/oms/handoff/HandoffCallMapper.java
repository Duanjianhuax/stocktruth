package com.stocktruth.oms.handoff;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface HandoffCallMapper extends BaseMapper<HandoffCall> {

    /** 同一步（target + idem_key）已用的最大 attempt，用于算下一次 attempt 并做上限判断。 */
    @Select("SELECT COALESCE(MAX(attempt),0) FROM handoff_call WHERE target=#{target} AND idem_key=#{idemKey}")
    int maxAttempt(@Param("target") String target, @Param("idemKey") String idemKey);

    @Select("SELECT * FROM handoff_call WHERE order_no=#{orderNo} ORDER BY id ASC")
    List<HandoffCall> byOrder(@Param("orderNo") String orderNo);
}
