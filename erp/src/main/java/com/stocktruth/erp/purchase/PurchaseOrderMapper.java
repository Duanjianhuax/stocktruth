package com.stocktruth.erp.purchase;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface PurchaseOrderMapper extends BaseMapper<PurchaseOrder> {

    /** CAS：仅 DRAFT（且 version 匹配）→ CONFIRMED，并落定 total_amount。 */
    @Update("UPDATE purchase_order SET status='CONFIRMED', total_amount=#{totalAmount}, " +
            "confirmed_at=#{confirmedAt}, version=version+1 " +
            "WHERE no=#{no} AND status='DRAFT' AND version=#{version}")
    int confirmCas(@Param("no") String no,
                   @Param("version") Integer version,
                   @Param("totalAmount") java.math.BigDecimal totalAmount,
                   @Param("confirmedAt") java.time.LocalDateTime confirmedAt);

    /** 收货后推进订单状态（CONFIRMED / PARTIAL_RECEIVED → RECEIVED 或 PARTIAL_RECEIVED）。 */
    @Update("UPDATE purchase_order SET status=#{status}, version=version+1 WHERE id=#{id}")
    int setStatus(@Param("id") Long id, @Param("status") String status);

    /** 仅 DRAFT → CANCELLED。 */
    @Update("UPDATE purchase_order SET status='CANCELLED', version=version+1 " +
            "WHERE no=#{no} AND status='DRAFT'")
    int cancelCas(@Param("no") String no);
}
