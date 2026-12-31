package com.stocktruth.erp.purchase;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface ReceiptMapper extends BaseMapper<Receipt> {

    /** CAS：仅 PENDING_QC（且 version 匹配）→ QC_DONE；一次入库单只允许判定一次。 */
    @Update("UPDATE receipt SET status='QC_DONE', qc_at=#{qcAt}, version=version+1 " +
            "WHERE no=#{no} AND status='PENDING_QC' AND version=#{version}")
    int qcCas(@Param("no") String no,
              @Param("version") Integer version,
              @Param("qcAt") java.time.LocalDateTime qcAt);
}
