package com.stocktruth.erp.purchase;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface AsnMapper extends BaseMapper<Asn> {

    @Update("UPDATE asn SET status='RECEIVED' WHERE id=#{id} AND status='CREATED'")
    int markReceived(@Param("id") Long id);

    @Update("UPDATE asn SET status='CANCELLED' WHERE id=#{id} AND status='CREATED'")
    int markCancelled(@Param("id") Long id);
}
