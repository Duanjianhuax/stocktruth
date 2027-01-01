package com.stocktruth.erp.shipment;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface ShipmentLineMapper extends BaseMapper<ShipmentLine> {

    /** 按单取行，与预占行 seq 对齐。 */
    @Select("SELECT * FROM shipment_line WHERE shipment_id=#{shipmentId} ORDER BY seq ASC")
    List<ShipmentLine> byShipment(Long shipmentId);
}
