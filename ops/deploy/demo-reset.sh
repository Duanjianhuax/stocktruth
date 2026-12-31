#!/bin/sh
# 演示库重置：把演示库重置到 ops/demo-dump.sql 的干净基线。由 cron 每日调用。
# 幂等、失败不致命（保留旧数据比留下半个库更好）。日志追加到 {{APP_DIR}}/reset.log。
# 密钥不写死：建库账号走 EnvironmentFile（chmod 600），与后端 systemd 同一个文件 /etc/stocktruth-erp.env，
# 提供 SPRING_DATASOURCE_USERNAME / SPRING_DATASOURCE_PASSWORD。DB_NAME / MYSQL_CONTAINER 可按需覆盖。
set -eu
[ -f /etc/stocktruth-erp.env ] && . /etc/stocktruth-erp.env
: "${SPRING_DATASOURCE_USERNAME:?需要 SPRING_DATASOURCE_USERNAME}"
: "${SPRING_DATASOURCE_PASSWORD:?需要 SPRING_DATASOURCE_PASSWORD}"
: "${DB_NAME:=stocktruth_p3}"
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
if docker exec "$MYSQL_CONTAINER" sh -c "mysql -u'$SPRING_DATASOURCE_USERNAME' -p'$SPRING_DATASOURCE_PASSWORD' '$DB_NAME' < /tmp/demo-dump.sql" 2>/tmp/demo-reset.err; then
  echo "$(ts) reset OK db=$DB_NAME from=$DUMP" >> "$LOG"
else
  echo "$(ts) reset FAIL: $(cat /tmp/demo-reset.err)" >> "$LOG"
  exit 1
fi
