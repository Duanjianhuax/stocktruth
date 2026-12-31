package com.stocktruth.erp.inventory;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface InventoryMapper extends BaseMapper<Inventory> {

    /** 仅更新数量/成本/version，带乐观锁 version 条件；用于盘点回写等受控变更。 */
    @Update("UPDATE inventory SET qty_on_hand=#{qtyOnHand}, version=version+1 " +
            "WHERE id=#{id} AND version=#{version}")
    int updateQtyOnHand(@Param("id") Long id,
                        @Param("qtyOnHand") java.math.BigDecimal qtyOnHand,
                        @Param("version") Integer version);
}
