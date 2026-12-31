package com.stocktruth.erp.stocktake;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface StocktakeMapper extends BaseMapper<Stocktake> {

    /** CAS：仅当 status=DRAFT 且 version 匹配时置 CONFIRMED 并 version+1。 */
    @Update("UPDATE stocktake SET status='CONFIRMED', confirmed_at=#{confirmedAt}, version=version+1 " +
            "WHERE no=#{no} AND status='DRAFT' AND version=#{version}")
    int confirmCas(@Param("no") String no,
                   @Param("version") Integer version,
                   @Param("confirmedAt") java.time.LocalDateTime confirmedAt);
}
