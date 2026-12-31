-- P2 验收自查 SQL：在真实 MySQL 8 上核对采购/收货/质检的数量与流水口径。
-- 用法： mysql -uroot -p stocktruth_erp < ops/verify-p2.sql
-- 每条查询输出一列 pass=1 表示满足，0 表示违反（验收必须全 1）。末尾汇总。

-- 1) 迁移两行：V001 + V002 各一次
SELECT 'migration_has_v1_and_v2' AS chk,
       (SELECT COUNT(*) FROM schema_migrations WHERE version IN ('V001__p1_init.sql','V002__p2_purchase.sql')) = 2 AS pass;

-- 2) 台账口径：每条 inventory.qty_on_hand == 该行最近一条流水 qty_after
SELECT 'inventory_matches_latest_ledger' AS chk,
       (SELECT COUNT(*) FROM (
          SELECT i.id FROM inventory i
          JOIN inventory_ledger l ON l.inventory_id=i.id
          JOIN (SELECT inventory_id, MAX(id) mid FROM inventory_ledger GROUP BY inventory_id) m ON m.mid=l.id
          WHERE i.qty_on_hand <> l.qty_after) b) = 0 AS pass;

-- 3) 每条流水 qty_after == 该行累计 qty_delta
SELECT 'ledger_qty_after_cumulative' AS chk,
       (SELECT COUNT(*) FROM (
          SELECT l.id FROM inventory_ledger l
          JOIN (SELECT a.id, (SELECT SUM(b.qty_delta) FROM inventory_ledger b
                    WHERE b.inventory_id=a.inventory_id AND b.id<=a.id) run FROM inventory_ledger a) r ON r.id=l.id
          WHERE l.qty_after <> r.run) b) = 0 AS pass;

-- 4) qty_locked 恒 0（P2 不动锁定量）
SELECT 'qty_locked_all_zero' AS chk,
       (SELECT COUNT(*) FROM inventory WHERE qty_locked <> 0) = 0 AS pass;

-- 5) 没有 IN_TRANSIT 台账行（在途是计算值，不落 inventory）
SELECT 'no_in_transit_inventory_rows' AS chk,
       (SELECT COUNT(*) FROM inventory WHERE status='IN_TRANSIT') = 0 AS pass;

-- 6) 每张已质检入库单：PASS_OUT/PASS_IN 与 FAIL_OUT/FAIL_IN 成对，且条数自洽
SELECT 'qc_ledgers_paired' AS chk,
       (SELECT COUNT(*) FROM (
          SELECT r.no,
                 SUM(CASE WHEN l.biz_type='QC_PASS_OUT' THEN 1 ELSE 0 END) po,
                 SUM(CASE WHEN l.biz_type='QC_PASS_IN'  THEN 1 ELSE 0 END) pi,
                 SUM(CASE WHEN l.biz_type='QC_FAIL_OUT' THEN 1 ELSE 0 END) fo,
                 SUM(CASE WHEN l.biz_type='QC_FAIL_IN'  THEN 1 ELSE 0 END) fi
          FROM receipt r LEFT JOIN inventory_ledger l ON l.biz_no = r.no AND l.biz_type LIKE 'QC_%'
          WHERE r.status='QC_DONE' GROUP BY r.no
       ) t WHERE t.po <> t.pi OR t.fo <> t.fi) = 0 AS pass;

-- 7) 已质检入库单的 receipt_line：pass+fail = qty
SELECT 'receipt_line_pass_fail_equals_qty' AS chk,
       (SELECT COUNT(*) FROM receipt_line rl JOIN receipt r ON r.id=rl.receipt_id
          WHERE r.status='QC_DONE' AND rl.pass_qty + rl.fail_qty <> rl.qty) = 0 AS pass;

-- 8) 待检区无负数、无 AVAILABLE 混入（PENDING_QC 行必须 qty_on_hand>=0）
SELECT 'pending_qc_nonneg' AS chk,
       (SELECT COUNT(*) FROM inventory WHERE status='PENDING_QC' AND qty_on_hand < 0) = 0 AS pass;

-- 9) 订单 received_qty 不超过订购 qty（不超收）
SELECT 'received_not_exceed_ordered' AS chk,
       (SELECT COUNT(*) FROM purchase_order_line WHERE received_qty > qty) = 0 AS pass;

-- 10) 幂等表 scope+idem_key 唯一
SELECT 'idempotency_unique' AS chk,
       (SELECT COUNT(*) FROM (SELECT scope, idem_key, COUNT(*) c FROM idempotency GROUP BY scope, idem_key HAVING c>1) d) = 0 AS pass;

-- 汇总：全 1 才算通过
SELECT SUM(pass) AS passed, COUNT(*) AS total,
       CASE WHEN SUM(pass)=COUNT(*) THEN 'ALL PASS' ELSE 'HAS FAIL' END AS result
FROM (
  SELECT (SELECT COUNT(*) FROM schema_migrations WHERE version IN ('V001__p1_init.sql','V002__p2_purchase.sql')) = 2 AS pass
  UNION ALL SELECT (SELECT COUNT(*) FROM (SELECT i.id FROM inventory i JOIN inventory_ledger l ON l.inventory_id=i.id JOIN (SELECT inventory_id,MAX(id) mid FROM inventory_ledger GROUP BY inventory_id) m ON m.mid=l.id WHERE i.qty_on_hand<>l.qty_after) b)=0
  UNION ALL SELECT (SELECT COUNT(*) FROM (SELECT l.id FROM inventory_ledger l JOIN (SELECT a.id,(SELECT SUM(b.qty_delta) FROM inventory_ledger b WHERE b.inventory_id=a.inventory_id AND b.id<=a.id) run FROM inventory_ledger a) r ON r.id=l.id WHERE l.qty_after<>r.run) b)=0
  UNION ALL SELECT (SELECT COUNT(*) FROM inventory WHERE qty_locked<>0)=0
  UNION ALL SELECT (SELECT COUNT(*) FROM inventory WHERE status='IN_TRANSIT')=0
  UNION ALL SELECT (SELECT COUNT(*) FROM (SELECT r.no, SUM(CASE WHEN l.biz_type='QC_PASS_OUT' THEN 1 ELSE 0 END) po, SUM(CASE WHEN l.biz_type='QC_PASS_IN' THEN 1 ELSE 0 END) pi, SUM(CASE WHEN l.biz_type='QC_FAIL_OUT' THEN 1 ELSE 0 END) fo, SUM(CASE WHEN l.biz_type='QC_FAIL_IN' THEN 1 ELSE 0 END) fi FROM receipt r LEFT JOIN inventory_ledger l ON l.biz_no=r.no AND l.biz_type LIKE 'QC_%' WHERE r.status='QC_DONE' GROUP BY r.no) t WHERE t.po<>t.pi OR t.fo<>t.fi)=0
  UNION ALL SELECT (SELECT COUNT(*) FROM receipt_line rl JOIN receipt r ON r.id=rl.receipt_id WHERE r.status='QC_DONE' AND rl.pass_qty+rl.fail_qty<>rl.qty)=0
  UNION ALL SELECT (SELECT COUNT(*) FROM inventory WHERE status='PENDING_QC' AND qty_on_hand<0)=0
  UNION ALL SELECT (SELECT COUNT(*) FROM purchase_order_line WHERE received_qty>qty)=0
  UNION ALL SELECT (SELECT COUNT(*) FROM (SELECT scope,idem_key,COUNT(*) c FROM idempotency GROUP BY scope,idem_key HAVING c>1) d)=0
) t;
