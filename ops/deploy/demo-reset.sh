#!/bin/sh
# 演示库重置：把演示库重置到 ops/demo-dump.sql 的干净基线，再做时间相对化与一条 CREATED 预占。
# 幂等、失败不致命（保留旧数据比留下半个库更好）。日志追加到 {{APP_DIR}}/reset.log。
# 密钥不写死：建库账号走 EnvironmentFile（chmod 600），与后端 systemd 同一个文件 /etc/stocktruth-erp.env，
# 提供 SPRING_DATASOURCE_USERNAME / SPRING_DATASOURCE_PASSWORD。DB_NAME / MYSQL_CONTAINER 可按需覆盖。
# 四步：
#   1) 导入静态基线 demo-dump.sql（DROP+CREATE 重置）
#   2) 批次效期相对化（否则 2027 年一到 FEFO 就没候选；D-EXPIRED 故意留过期）
#   3) 造一条 CREATED 预占（走真实 API，锁量与流水对得上；否则倒计时卖点演示不出来）
#   4) 打印批次效期 + 种子预占单号，供人工核对
set -eu
[ -f /etc/stocktruth-erp.env ] && . /etc/stocktruth-erp.env
: "${SPRING_DATASOURCE_USERNAME:?需要 SPRING_DATASOURCE_USERNAME}"
: "${SPRING_DATASOURCE_PASSWORD:?需要 SPRING_DATASOURCE_PASSWORD}"
: "${DB_NAME:=stocktruth_p3}"
: "${MYSQL_CONTAINER:=mysql}"
: "${ERP_URL:=http://172.19.0.1:28080}"
# 路径占位在部署时替换为实际目录；用单引号字面量，避免 {{…}} 与参数展开冲突
[ -n "${DUMP:-}" ] || DUMP='{{APP_DIR}}/demo-dump.sql'
[ -n "${LOG:-}" ]  || LOG='{{APP_DIR}}/reset.log'
ts() { date '+%Y-%m-%d %H:%M:%S'; }

if [ ! -f "$DUMP" ]; then
  echo "$(ts) dump missing: $DUMP" >> "$LOG"; exit 1
fi

# 在容器内执行一段 SQL（用 env 传密码）。-i 让 stdin(heredoc / 文件) 能进 mysql。
# 注意：docker exec 不加 -i 时 stdin 不接入，heredoc 会被吞掉、mysql 读到空输入却仍退出 0 —— 必须带 -i。
mysql_exec() {
  docker exec -i -e MYSQL_PWD="$SPRING_DATASOURCE_PASSWORD" "$MYSQL_CONTAINER" \
    mysql -u"$SPRING_DATASOURCE_USERNAME" "$DB_NAME" "$@"
}

# ---- 1) 导入静态基线 ----
docker cp "$DUMP" "$MYSQL_CONTAINER":/tmp/demo-dump.sql >/dev/null 2>&1
if docker exec -i -e MYSQL_PWD="$SPRING_DATASOURCE_PASSWORD" "$MYSQL_CONTAINER" \
     sh -c 'mysql -u"$0" "$1" < /tmp/demo-dump.sql' "$SPRING_DATASOURCE_USERNAME" "$DB_NAME" 2>/tmp/demo-reset.err; then
  echo "$(ts) step1 reset OK db=$DB_NAME from=$DUMP" >> "$LOG"
else
  echo "$(ts) step1 reset FAIL: $(cat /tmp/demo-reset.err)" >> "$LOG"
  exit 1
fi

# ---- 2) 批次效期相对化（沿用 dump 里的 batch_no，不另造列名）----
if mysql_exec >/tmp/demo-rel.out 2>/tmp/demo-rel.err <<'SQL'
UPDATE batch SET expiry_date = DATE_ADD(CURDATE(), INTERVAL 45 DAY)  WHERE batch_no = 'A-EARLY';
UPDATE batch SET expiry_date = DATE_ADD(CURDATE(), INTERVAL 120 DAY) WHERE batch_no = 'B-LATE';
UPDATE batch SET expiry_date = DATE_ADD(CURDATE(), INTERVAL 75 DAY)  WHERE batch_no = 'C-ONLY';
UPDATE batch SET expiry_date = DATE_ADD(CURDATE(), INTERVAL -3 DAY)  WHERE batch_no = 'D-EXPIRED';
SQL
then
  echo "$(ts) step2 expiry relativized OK" >> "$LOG"
else
  echo "$(ts) step2 expiry FAIL: $(cat /tmp/demo-rel.err)" >> "$LOG"; exit 1
fi

# ---- 3) 造一条 CREATED 预占（走真实 API，锁量与流水对齐）----
if curl -s -o /tmp/demo-seed.json -w '%{http_code}' -X POST "$ERP_URL/erp/reservations" \
     -H 'Content-Type: application/json' -H 'X-Idem-Key: demo-seed-rsv-01' \
     -d '{"skuId":4,"warehouseId":2,"qty":5,"ttlSeconds":1800,"channel":"DEMO"}' | grep -q '^200$'; then
  SEED_NO=$(sed -n 's/.*"no":"\(RSV[0-9]*\)".*/\1/p' /tmp/demo-seed.json)
  echo "$(ts) step3 seed reservation OK no=$SEED_NO" >> "$LOG"
else
  # 后端起不来时可选降级：仅告警不炸整轮（dump 已重置，业务仍可用）
  echo "$(ts) step3 seed reservation WARN: $(cat /tmp/demo-seed.json 2>/dev/null)" >> "$LOG"
fi

# ---- 4) 打印核对：四条批次效期 ----
{
  echo "$(ts) step4 batch expiry (batch_no | expiry_date | days_from_today):"
  mysql_exec -N -e "SELECT batch_no, expiry_date, DATEDIFF(expiry_date, CURDATE()) FROM batch ORDER BY batch_no;" 2>/tmp/demo-check.err
} >> "$LOG" || echo "$(ts) step4 check FAIL: $(cat /tmp/demo-check.err)" >> "$LOG"

echo "$(ts) reset cycle done" >> "$LOG"
