package com.stocktruth.erp.reservation;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface ReservationMapper extends BaseMapper<Reservation> {

    /** CAS CREATED → COMMITTED：置 committed_at，锁不动。 */
    @Update("UPDATE reservation SET status='COMMITTED', committed_at=#{committedAt}, version=version+1 " +
            "WHERE id=#{id} AND status='CREATED'")
    int commitCas(@Param("id") Long id, @Param("committedAt") LocalDateTime committedAt);

    /** CAS CREATED|COMMITTED → RELEASED：置 release_reason/ released_at。 */
    @Update("UPDATE reservation SET status='RELEASED', release_reason=#{reason}, released_at=#{releasedAt}, " +
            "version=version+1 WHERE id=#{id} AND status IN ('CREATED','COMMITTED')")
    int releaseCas(@Param("id") Long id, @Param("reason") String reason,
                   @Param("releasedAt") LocalDateTime releasedAt);

    /** CAS CREATED → EXPIRED（TTL 到期）。 */
    @Update("UPDATE reservation SET status='EXPIRED', release_reason='TTL', released_at=#{releasedAt}, " +
            "version=version+1 WHERE id=#{id} AND status='CREATED'")
    int expireCas(@Param("id") Long id, @Param("releasedAt") LocalDateTime releasedAt);

    /** CAS COMMITTED → SHIPPED：置 shipped_at。 */
    @Update("UPDATE reservation SET status='SHIPPED', shipped_at=#{shippedAt}, version=version+1 " +
            "WHERE id=#{id} AND status='COMMITTED'")
    int shipCas(@Param("id") Long id, @Param("shippedAt") LocalDateTime shippedAt);

    /** 清扫候选：仅 CREATED 且 expires_at <= now，按 id 升序，最多 limit 条。 */
    @Select("SELECT * FROM reservation WHERE status='CREATED' AND expires_at <= #{now} ORDER BY id ASC LIMIT #{limit}")
    List<Reservation> dueForExpiry(@Param("now") LocalDateTime now, @Param("limit") int limit);
}
