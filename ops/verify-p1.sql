-- P1 验收自查 SQL：核对 8 张表的数量口径一致性。
-- 用法： mysql -uroot -p stocktruth_erp < ops/verify-p1.sql
-- 每条查询输出一列 pass=1 表示满足，0 表示违反（验收必须全 1）。

-- 1) 迁移只记录一次 V001
SELECT 'migration_single_V001' AS chk,
       (SELECT COUNT(*) FROM schema_migrations WHERE version='V001__p1_init.sql') = 1 AS pass;

-- 2) 台账口径：每条 inventory.qty_on_hand 必须等于该行最近一条流水的 qty_after
SELECT 'inventory_matches_latest_ledger' AS chk,
       (SELECT COUNT(*) FROM (
          SELECT i.id
          FROM inventory i
          JOIN inventory_ledger l ON l.inventory_id = i.id
          JOIN (SELECT inventory_id, MAX(id) mid FROM inventory_ledger GROUP BY inventory_id) m
               ON m.mid = l.id
          WHERE i.qty_on_hand <> l.qty_after
       ) bad) = 0 AS pass;

-- 3) 每条流水 qty_after = 该 inventory 该流水之前累计 qty_delta（期初从 0 起）
SELECT 'ledger_qty_after_is_cumulative' AS chk,
       (SELECT COUNT(*) FROM (
          SELECT l.id
          FROM inventory_ledger l
          JOIN (SELECT a.id, a.inventory_id,
                       (SELECT SUM(b.qty_delta) FROM inventory_ledger b
                         WHERE b.inventory_id=a.inventory_id AND b.id<=a.id) AS running
                FROM inventory_ledger a) r ON r.id = l.id
          WHERE l.qty_after <> r.running
       ) bad) = 0 AS pass;

-- 4) 期初流水条数 = 期初台账行数（每行一条 OPENING）
SELECT 'opening_one_ledger_per_row' AS chk,
       (SELECT COUNT(*) FROM inventory_ledger WHERE biz_type='OPENING')
       = (SELECT COUNT(*) FROM inventory) AS pass;

-- 5) 盘点差异非 0 的行必须回填 ledger_id 且该流水存在
SELECT 'stocktake_diff_has_ledger' AS chk,
       (SELECT COUNT(*) FROM stocktake_line
          WHERE diff_qty <> 0 AND (ledger_id IS NULL OR ledger_id NOT IN (SELECT id FROM inventory_ledger))) = 0 AS pass;

-- 6) 盘点无差异的行 ledger_id 必须为 NULL
SELECT 'stocktake_no_diff_has_null_ledger' AS chk,
       (SELECT COUNT(*) FROM stocktake_line WHERE diff_qty = 0 AND ledger_id IS NOT NULL) = 0 AS pass;

-- 7) 盘点流水条数 = 已确认盘点单中差异非 0 的行数
SELECT 'stocktake_adjust_ledger_count' AS chk,
       (SELECT COUNT(*) FROM inventory_ledger WHERE biz_type='STOCKTAKE_ADJUST')
       = (SELECT COUNT(*) FROM stocktake_line sl JOIN stocktake s ON s.id=sl.stocktake_id
            WHERE s.status='CONFIRMED' AND sl.diff_qty <> 0) AS pass;

-- 8) qty_locked 恒为 0（P1 不动锁定量）
SELECT 'qty_locked_all_zero' AS chk,
       (SELECT COUNT(*) FROM inventory WHERE qty_locked <> 0) = 0 AS pass;

-- 9) 单号唯一：doc_seq 每个 (doc_type, day) 只有一行
SELECT 'doc_seq_unique' AS chk,
       (SELECT COUNT(*) FROM (SELECT doc_type,day,COUNT(*) c FROM doc_seq GROUP BY doc_type,day HAVING c>1) d) = 0 AS pass;

-- 10) 数量非负：台账 qty_after 不应出现负数（P1 允许 0）
SELECT 'ledger_qty_after_nonneg' AS chk,
       (SELECT COUNT(*) FROM inventory_ledger WHERE qty_after < 0) = 0 AS pass;

-- 汇总：全 1 才算通过
SELECT SUM(pass) AS passed, COUNT(*) AS total,
       CASE WHEN SUM(pass)=COUNT(*) THEN 'ALL PASS' ELSE 'HAS FAIL' END AS result
FROM (
  SELECT (SELECT COUNT(*) FROM schema_migrations WHERE version='V001__p1_init.sql') = 1 AS pass
  UNION ALL SELECT (SELECT COUNT(*) FROM (SELECT i.id FROM inventory i JOIN inventory_ledger l ON l.inventory_id=i.id JOIN (SELECT inventory_id,MAX(id) mid FROM inventory_ledger GROUP BY inventory_id) m ON m.mid=l.id WHERE i.qty_on_hand<>l.qty_after) b)=0
  UNION ALL SELECT (SELECT COUNT(*) FROM (SELECT l.id FROM inventory_ledger l JOIN (SELECT a.id,a.inventory_id,(SELECT SUM(b.qty_delta) FROM inventory_ledger b WHERE b.inventory_id=a.inventory_id AND b.id<=a.id) running FROM inventory_ledger a) r ON r.id=l.id WHERE l.qty_after<>r.running) b)=0
  UNION ALL SELECT (SELECT COUNT(*) FROM inventory_ledger WHERE biz_type='OPENING')=(SELECT COUNT(*) FROM inventory)
  UNION ALL SELECT (SELECT COUNT(*) FROM stocktake_line WHERE diff_qty<>0 AND (ledger_id IS NULL OR ledger_id NOT IN (SELECT id FROM inventory_ledger)))=0
  UNION ALL SELECT (SELECT COUNT(*) FROM stocktake_line WHERE diff_qty=0 AND ledger_id IS NOT NULL)=0
  UNION ALL SELECT (SELECT COUNT(*) FROM inventory_ledger WHERE biz_type='STOCKTAKE_ADJUST')=(SELECT COUNT(*) FROM stocktake_line sl JOIN stocktake s ON s.id=sl.stocktake_id WHERE s.status='CONFIRMED' AND sl.diff_qty<>0)
  UNION ALL SELECT (SELECT COUNT(*) FROM inventory WHERE qty_locked<>0)=0
  UNION ALL SELECT (SELECT COUNT(*) FROM (SELECT doc_type,day,COUNT(*) c FROM doc_seq GROUP BY doc_type,day HAVING c>1) d)=0
  UNION ALL SELECT (SELECT COUNT(*) FROM inventory_ledger WHERE qty_after<0)=0
) t;
