-- P4 验收自查 SQL（OMS 库 stocktruth_oms）。
-- 用法：docker exec -i -e MYSQL_PWD=... mysql mysql -uoms stocktruth_oms -t < ops/verify-p4-oms.sql
-- 核心不变量：零库存列（SQL-1）+ 五张业务表 + handoff 留痕格式 + 状态与 ERP 单号一致性。

-- B1: 零库存列（SQL-1，必须 0 行）——OMS 不许出现任何库存数字/快照
SELECT 'B1_oms_no_stock_columns' AS chk, table_name, column_name
FROM information_schema.columns
WHERE table_schema = 'stocktruth_oms'
  AND (column_name LIKE '%qty%on%hand%' OR column_name LIKE '%qty_lock%'
       OR column_name LIKE '%available%' OR column_name LIKE '%stock%'
       OR column_name LIKE '%inventory%' OR column_name LIKE '%on_hand%')
  AND table_name <> 'handoff_call';

-- E0: 五张业务表齐全（§10-3 定为 5 张；OMS 无 schema_migrations）
SELECT 'E0_oms_business_tables' AS chk,
       (SELECT COUNT(*) FROM information_schema.tables
         WHERE table_schema='stocktruth_oms'
           AND table_name IN ('shop','customer','sales_order','sales_order_line','handoff_call')) AS pass;

-- E1: handoff_call 无重复 (target, idem_key, attempt)（uk_hc 兜底）
SELECT 'E1_handoff_unique_attempts' AS chk,
       (SELECT COUNT(*) FROM (
          SELECT target, idem_key, attempt, COUNT(*) c FROM handoff_call
           GROUP BY target, idem_key, attempt HAVING c>1) d) AS bad_rows;

-- E2: response_code 不允许为 0（拿不到响应必须是 NULL）
SELECT 'E2_handoff_response_code_not_zero' AS chk,
       (SELECT COUNT(*) FROM handoff_call WHERE response_code = 0) AS bad_rows;

-- E3: 每个幂等键派生格式恒为 oms:{orderNo}:{step}（§4.7）
SELECT 'E3_idem_key_format' AS chk,
       (SELECT COUNT(*) FROM handoff_call WHERE idem_key NOT REGEXP '^oms:SO[0-9]+:(reserve|commit|ship|release)$') AS bad_rows;

-- E4: ALLOCATED 必须有预占号，SHIPPED 必须有出库单号（引用不缺）
SELECT 'E4_allocated_shipped_have_refs' AS chk,
       (SELECT COUNT(*) FROM sales_order
         WHERE (status='ALLOCATED' AND (erp_reservation_no IS NULL OR erp_reservation_no=''))
            OR (status='SHIPPED'   AND (erp_shipment_no   IS NULL OR erp_shipment_no=''))) AS bad_rows;

-- E5: 单步 attempt 不超过 3（§4.8 上限）
SELECT 'E5_no_step_over_3_attempts' AS chk,
       (SELECT COUNT(*) FROM (
          SELECT target, idem_key FROM handoff_call GROUP BY target, idem_key HAVING MAX(attempt)>3) d) AS bad_rows;

-- E6: response_snippet 截断到 512（§11）
SELECT 'E6_snippet_max_512' AS chk,
       (SELECT COUNT(*) FROM handoff_call WHERE response_snippet IS NOT NULL AND CHAR_LENGTH(response_snippet)>512) AS bad_rows;

-- E7: request_sha256 有值即 64 位（非空）
SELECT 'E7_sha256_len_64' AS chk,
       (SELECT COUNT(*) FROM handoff_call WHERE request_sha256 IS NOT NULL AND CHAR_LENGTH(request_sha256)<>64) AS bad_rows;
