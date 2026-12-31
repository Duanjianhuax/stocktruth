#!/bin/sh
# 演示库重置：把演示库重置到 ops/demo-dump.sql 的干净基线。由 cron 每日调用。
# 幂等、失败不致命（保留旧数据比留下半个库更好）。日志追加到 {{APP_DIR}}/reset.log。
# 密钥不写死：DB 账号密码从环境变量读，cron 下由 /etc/stocktruth-erp.env（chmod 600）提供。
#   DB_HOST / DB_PORT / DB_NAME / DB_USER / DB_PASS / MYSQL_CONTAINER（可选，容器名）/ DUMP
set -eu
: "${DB_HOST:=127.0.0.1}"
: "${DB_PORT:=3306}"
: "${DB_NAME:=stocktruth_p3}"
: "${DB_USER:?需要 DB_USER}"
: "${DB_PASS:?需要 DB_PASS}"
: "${MYSQL_CONTAINER:=mysql}"
# 路径占位在部署时替换为实际目录；用单引号字面量，避免 {{…}} 与参数展开冲突
[ -n "${DUMP:-}" ] || DUMP='{{APP_DIR}}/demo-dump.sql'
[ -n "${LOG:-}" ]  || LOG='{{APP_DIR}}/reset.log'
ts() { date '+%Y-%m-%d %H:%M:%S'; }

if [ ! -f "$DUMP" ]; then
  echo "$(ts) dump missing: $DUMP" >> "$LOG"; exit 1
fi

# 注入到 mysql 容器内临时文件，避免 shell/编码问题；容器内用账号密码导入
docker cp "$DUMP" "$MYSQL_CONTAINER":/tmp/demo-dump.sql >/dev/null 2>&1
if docker exec "$MYSQL_CONTAINER" sh -c "mysql -u'$DB_USER' -p'$DB_PASS' '$DB_NAME' < /tmp/demo-dump.sql" 2>/tmp/demo-reset.err; then
  echo "$(ts) reset OK db=$DB_NAME from=$DUMP" >> "$LOG"
else
  echo "$(ts) reset FAIL: $(cat /tmp/demo-reset.err)" >> "$LOG"
  exit 1
fi
