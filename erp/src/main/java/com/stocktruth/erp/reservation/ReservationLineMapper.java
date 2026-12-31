package com.stocktruth.erp.reservation;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface ReservationLineMapper extends BaseMapper<ReservationLine> {

    /** 按单取行，FEFO 落锁顺序（seq 升序）。 */
    @Select("SELECT * FROM reservation_line WHERE reservation_id=#{reservationId} ORDER BY seq ASC")
    List<ReservationLine> byReservation(Long reservationId);
}
