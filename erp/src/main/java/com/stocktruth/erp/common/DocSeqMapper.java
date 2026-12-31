package com.stocktruth.erp.common;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface DocSeqMapper {

    @Select("SELECT next_val FROM doc_seq WHERE doc_type=#{docType} AND day=#{day}")
    Integer selectVal(@Param("docType") String docType, @Param("day") String day);

    /** 原子 +1：存在则 next_val+1，不存在则插入 1。随后回读即本次占用值。 */
    @Insert("INSERT INTO doc_seq(doc_type, day, next_val) VALUES(#{docType}, #{day}, 1) " +
            "ON DUPLICATE KEY UPDATE next_val = next_val + 1")
    int upsertIncrement(@Param("docType") String docType, @Param("day") String day);
}
