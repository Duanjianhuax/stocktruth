package com.stocktruth.erp.purchase;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface PurchaseRequisitionMapper extends BaseMapper<PurchaseRequisition> {

    /** CAS：仅 DRAFT → SUBMITTED。 */
    @Update("UPDATE purchase_requisition SET status='SUBMITTED' WHERE no=#{no} AND status='DRAFT'")
    int submitCas(@Param("no") String no);

    /** CAS：仅 SUBMITTED → CONVERTED（同一申请单只能转一次）。 */
    @Update("UPDATE purchase_requisition SET status='CONVERTED' WHERE no=#{no} AND status='SUBMITTED'")
    int convertCas(@Param("no") String no);
}
