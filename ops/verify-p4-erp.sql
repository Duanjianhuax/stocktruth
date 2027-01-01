-- P4 验收自查 SQL（ERP 库 stocktruth_p3）。
-- 用法：docker exec -i -e MYSQL_PWD=... mysql mysql -ustocktruth stocktruth_p3 -t < ops/verify-p4-erp.sql
-- 不变量：出库单完整性 + 发货真扣对得上 + V004 已 applied。任何 bad_rows / 0 pass 都是问题。

-- C1: 迁移 V004 已 applied
SELECT 'C1_v004_applied' AS chk,
       (SELECT COUNT(*) FROM schema_migrations WHERE version='V004__p4_shipment.sql') AS pass;

-- C2: 每张出库单单头 qty_total == 其行量之和
SELECT 'C2_shipment_total_equals_lines' AS chk,
       (SELECT COUNT(*) FROM (
          SELECT s.id, s.qty_total, COALESCE(SUM(l.qty),0) lq
            FROM shipment s LEFT JOIN shipment_line l ON l.shipment_id=s.id
           GROUP BY s.id, s.qty_total) t WHERE t.qty_total <> t.lq) AS bad_rows;

-- C3: 出库行 expiry_date 必须等于其来源预占行的快照（不 join batch）
SELECT 'C3_shipment_line_expiry_from_snapshot' AS chk,
       (SELECT COUNT(*) FROM shipment_line sl
          JOIN reservation_line rl ON rl.id = sl.reservation_line_id
         WHERE sl.expiry_date <> rl.expiry_date) AS bad_rows;

-- C4: 一张预占只允许一张出库单（uk_ship_rsv 兜底后应恒为 0）
SELECT 'C4_one_shipment_per_reservation' AS chk,
       (SELECT COUNT(*) FROM (SELECT reservation_no, COUNT(*) c FROM shipment GROUP BY reservation_no HAVING c>1) d) AS bad_rows;

-- C5: 一条预占行只允许出一行货（uk_shipl_resline）
SELECT 'C5_one_line_per_reservation_line' AS chk,
       (SELECT COUNT(*) FROM (SELECT reservation_line_id, COUNT(*) c FROM shipment_line GROUP BY reservation_line_id HAVING c>1) d) AS bad_rows;

-- C6/C7: 唯一键真实存在（DB 兜底，而非应用层 if 判断）
SELECT 'C6_uk_ship_rsv_exists' AS chk,
       (SELECT COUNT(*) FROM information_schema.statistics
         WHERE table_schema='stocktruth_p3' AND table_name='shipment' AND index_name='uk_ship_rsv') AS pass;
SELECT 'C7_uk_shipl_resline_exists' AS chk,
       (SELECT COUNT(*) FROM information_schema.statistics
         WHERE table_schema='stocktruth_p3' AND table_name='shipment_line' AND index_name='uk_shipl_resline') AS pass;

-- D1: 每条 SHIP_OUT 流水的 |qty_delta| == 对应出库行量之和（发货真扣对账）。
-- 注：P3 时期遗留的 OMNICHANNEL 预占（channel<>'OMS' 或早于 V004）没有出库单，按设计排除在 P4 出货链外。
SELECT 'D1_ship_out_matches_shipment_lines' AS chk,
       (SELECT COUNT(*) FROM (
          SELECT l.biz_no,
                 ABS(SUM(l.qty_delta)) shipout,
                 (SELECT COALESCE(SUM(sl.qty),0) FROM shipment_line sl
                    JOIN shipment s ON s.id=sl.shipment_id
                   WHERE s.reservation_no=l.biz_no) shipload
            FROM inventory_ledger l
            JOIN shipment s2 ON s2.reservation_no = l.biz_no
           WHERE l.biz_type='SHIP_OUT'
           GROUP BY l.biz_no) t WHERE t.shipout <> t.shipload) AS bad_rows;
