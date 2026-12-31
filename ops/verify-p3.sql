-- P3 验收自查 SQL：在真实 MySQL 8 上核对预占/FEFO/TTL 的数量与流水口径。
-- 用法： mysql -uroot -p stocktruth_p3 < ops/verify-p3.sql
-- 每条查询输出一列 pass=1 表示满足，0 表示违反（验收必须全 1）。末尾汇总。

-- 1) 迁移三行：V001 + V002 + V003 各一次，且 V003 只增不改历史
SELECT 'migration_has_v1_v2_v3' AS chk,
       (SELECT COUNT(*) FROM schema_migrations
          WHERE version IN ('V001__p1_init.sql','V002__p2_purchase.sql','V003__p3_reservation.sql')) = 3 AS pass;

-- 2) 账实恒等式：状态为 AVAILABLE 的台账行锁定总量 == 未结预占（CREATED/COMMITTED）的行量合计
SELECT 'lock_equals_open_reservation_lines' AS chk,
       ( (SELECT COALESCE(SUM(qty_locked),0) FROM inventory WHERE status='AVAILABLE')
       - (SELECT COALESCE(SUM(l.qty),0) FROM reservation_line l
            JOIN reservation r ON r.id=l.reservation_id
           WHERE r.status IN ('CREATED','COMMITTED')) ) = 0 AS pass;

-- 3) 绝不超卖：任何台账行 qty_locked <= qty_on_hand，且 qty_locked >= 0
SELECT 'never_oversell_lock_le_onhand' AS chk,
       (SELECT COUNT(*) FROM inventory WHERE qty_locked > qty_on_hand OR qty_locked < 0) = 0 AS pass;

-- 4) 台账口径：每条 inventory.qty_on_hand == 该行最近一条流水 qty_after
SELECT 'inventory_matches_latest_ledger' AS chk,
       (SELECT COUNT(*) FROM (
          SELECT i.id FROM inventory i
          JOIN inventory_ledger l ON l.inventory_id=i.id
          JOIN (SELECT inventory_id, MAX(id) mid FROM inventory_ledger GROUP BY inventory_id) m ON m.mid=l.id
          WHERE i.qty_on_hand <> l.qty_after) b) = 0 AS pass;

-- 5) 流水 qty_after 累积自洽（每行 qty_after == 该行迄今 qty_delta 之和）
SELECT 'ledger_qty_after_cumulative' AS chk,
       (SELECT COUNT(*) FROM (
          SELECT l.id FROM inventory_ledger l
          JOIN (SELECT a.id, (SELECT SUM(b.qty_delta) FROM inventory_ledger b
                    WHERE b.inventory_id=a.inventory_id AND b.id<=a.id) run FROM inventory_ledger a) r ON r.id=l.id
          WHERE l.qty_after <> r.run) b) = 0 AS pass;

-- 6) 锁定流水锁量累积自洽：每条 RSV_* 行 lock_delta 与台账 qty_locked 累加一致
--    （按行统计 S UM(lock_delta) 应等于该行当前 qty_locked）
SELECT 'lock_delta_cumulative_equals_qty_locked' AS chk,
       (SELECT COUNT(*) FROM (
          SELECT i.id, i.qty_locked,
                 (SELECT COALESCE(SUM(lock_delta),0) FROM inventory_ledger z WHERE z.inventory_id=i.id) ld
          FROM inventory i) t WHERE t.qty_locked <> t.ld) = 0 AS pass;

-- 7) FEFO：每张未结预占单，seq 从 1 连续递增（无跳号）
SELECT 'reservation_seq_contiguous' AS chk,
       (SELECT COUNT(*) FROM (
          SELECT reservation_id, MIN(seq) mn, MAX(seq) mx, COUNT(*) c
            FROM reservation_line GROUP BY reservation_id
         HAVING mn<>1 OR mx<>c) t) = 0 AS pass;

-- 8) FEFO 顺序：同一预占单按 seq 升序，行效期必须单调不降（先到期先锁）
SELECT 'fefo_seq_expiry_nondecreasing' AS chk,
       (SELECT COUNT(*) FROM (
          SELECT reservation_id, seq, expiry_date,
                 LAG(expiry_date) OVER (PARTITION BY reservation_id ORDER BY seq) prev
            FROM reservation_line) t
         WHERE t.prev IS NOT NULL AND t.expiry_date < t.prev) = 0 AS pass;

-- 9) 预占行 qty 与单头 qty 对平：SUM(line.qty) == reservation.qty（每张单）
SELECT 'reservation_lines_sum_to_header' AS chk,
       (SELECT COUNT(*) FROM (
          SELECT r.id, r.qty, COALESCE(SUM(l.qty),0) lq
            FROM reservation r LEFT JOIN reservation_line l ON l.reservation_id=r.id
           GROUP BY r.id, r.qty) t WHERE t.qty <> t.lq) = 0 AS pass;

-- 10) 状态与锁一致：EXPIRED/RELEASED/SHIPPED 的单不再挂锁（对应行 qty_locked 中该单份额已释放）
--     间接校验：这些单若含行，其行量不应出现在任何未结单里——此处用恒等式 + 非未结单不含行锁的证据：
--     非未结单（非 CREATED/COMMITTED）不得有仍被计入 qty_locked 的行（由 2 已保证），
--     额外断言：SHIPPED 单必有 shipped_at，EXPIRED 单 release_reason='TTL'
SELECT 'terminal_status_fields_consistent' AS chk,
       (SELECT COUNT(*) FROM reservation WHERE
           (status='SHIPPED' AND shipped_at IS NULL)
        OR (status='EXPIRED' AND (release_reason IS NULL OR release_reason<>'TTL'))
        OR (status='RELEASED' AND released_at IS NULL)) = 0 AS pass;

-- 11) 过期可用信号单列：过期批次（expiry_date < 今天）不得参与 FEFO 候选，其量若仍挂 AVAILABLE 应被报表显式计出
--     （此条只验「不变量」：过期批次绝不出现在任何 CREATED/COMMITTED 预占行里）
SELECT 'expired_batch_not_in_open_reservations' AS chk,
       (SELECT COUNT(*) FROM reservation_line l
          JOIN reservation r ON r.id=l.reservation_id
          JOIN batch b ON b.id=l.batch_id
         WHERE r.status IN ('CREATED','COMMITTED') AND b.expiry_date < CURDATE()) = 0 AS pass;

-- 12) 幂等表 scope+idem_key 唯一（预占写接口复用同一套幂等）
SELECT 'idempotency_unique' AS chk,
       (SELECT COUNT(*) FROM (SELECT scope, idem_key, COUNT(*) c FROM idempotency GROUP BY scope, idem_key HAVING c>1) d) = 0 AS pass;

-- 汇总：全 1 才算通过
SELECT SUM(pass) AS passed, COUNT(*) AS total,
       CASE WHEN SUM(pass)=COUNT(*) THEN 'ALL PASS' ELSE 'HAS FAIL' END AS result
FROM (
  SELECT (SELECT COUNT(*) FROM schema_migrations WHERE version IN ('V001__p1_init.sql','V002__p2_purchase.sql','V003__p3_reservation.sql'))=3 AS pass
  UNION ALL SELECT ( (SELECT COALESCE(SUM(qty_locked),0) FROM inventory WHERE status='AVAILABLE') - (SELECT COALESCE(SUM(l.qty),0) FROM reservation_line l JOIN reservation r ON r.id=l.reservation_id WHERE r.status IN ('CREATED','COMMITTED')) )=0
  UNION ALL SELECT (SELECT COUNT(*) FROM inventory WHERE qty_locked>qty_on_hand OR qty_locked<0)=0
  UNION ALL SELECT (SELECT COUNT(*) FROM (SELECT i.id FROM inventory i JOIN inventory_ledger l ON l.inventory_id=i.id JOIN (SELECT inventory_id,MAX(id) mid FROM inventory_ledger GROUP BY inventory_id) m ON m.mid=l.id WHERE i.qty_on_hand<>l.qty_after) b)=0
  UNION ALL SELECT (SELECT COUNT(*) FROM (SELECT l.id FROM inventory_ledger l JOIN (SELECT a.id,(SELECT SUM(b.qty_delta) FROM inventory_ledger b WHERE b.inventory_id=a.inventory_id AND b.id<=a.id) run FROM inventory_ledger a) r ON r.id=l.id WHERE l.qty_after<>r.run) b)=0
  UNION ALL SELECT (SELECT COUNT(*) FROM (SELECT i.id,i.qty_locked,(SELECT COALESCE(SUM(lock_delta),0) FROM inventory_ledger z WHERE z.inventory_id=i.id) ld FROM inventory i) t WHERE t.qty_locked<>t.ld)=0
  UNION ALL SELECT (SELECT COUNT(*) FROM (SELECT reservation_id,MIN(seq) mn,MAX(seq) mx,COUNT(*) c FROM reservation_line GROUP BY reservation_id HAVING mn<>1 OR mx<>c) t)=0
  UNION ALL SELECT (SELECT COUNT(*) FROM (SELECT reservation_id,seq,expiry_date,LAG(expiry_date) OVER (PARTITION BY reservation_id ORDER BY seq) prev FROM reservation_line) t WHERE t.prev IS NOT NULL AND t.expiry_date<t.prev)=0
  UNION ALL SELECT (SELECT COUNT(*) FROM (SELECT r.id,r.qty,COALESCE(SUM(l.qty),0) lq FROM reservation r LEFT JOIN reservation_line l ON l.reservation_id=r.id GROUP BY r.id,r.qty) t WHERE t.qty<>t.lq)=0
  UNION ALL SELECT (SELECT COUNT(*) FROM reservation WHERE (status='SHIPPED' AND shipped_at IS NULL) OR (status='EXPIRED' AND (release_reason IS NULL OR release_reason<>'TTL')) OR (status='RELEASED' AND released_at IS NULL))=0
  UNION ALL SELECT (SELECT COUNT(*) FROM reservation_line l JOIN reservation r ON r.id=l.reservation_id JOIN batch b ON b.id=l.batch_id WHERE r.status IN ('CREATED','COMMITTED') AND b.expiry_date<CURDATE())=0
  UNION ALL SELECT (SELECT COUNT(*) FROM (SELECT scope,idem_key,COUNT(*) c FROM idempotency GROUP BY scope,idem_key HAVING c>1) d)=0
) t;
