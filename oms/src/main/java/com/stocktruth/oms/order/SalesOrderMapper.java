package com.stocktruth.oms.order;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface SalesOrderMapper extends BaseMapper<SalesOrder> {

    @Select("SELECT * FROM sales_order_line WHERE order_id=#{orderId} ORDER BY line_no ASC")
    List<SalesOrderLine> linesOf(Long orderId);

    /** 当日最大单号（用于 SO 序号自增：本库不设 doc_seq，靠 uk_so_no 兜底）。 */
    @Select("SELECT MAX(no) FROM sales_order WHERE no LIKE CONCAT('SO', #{day}, '%')")
    String maxNoOfDay(String day);
}
