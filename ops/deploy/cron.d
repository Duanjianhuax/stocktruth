# /etc/cron.d/stocktruth-demo-reset
# 演示库每日低峰重置到 ops/demo-dump.sql 基线。时间避开整点。
# 账号密码由 /etc/stocktruth-erp.env（chmod 600）提供，不入本文件。
# 安装：cp 到 /etc/cron.d/stocktruth-demo-reset（属主 root、权限 644），无需重启 cron。
SHELL=/bin/sh
PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin
# 12 分非整点，避免与其它整点任务撞车
12 4 * * * root set -a; . /etc/stocktruth-erp.env; set +a; {{APP_DIR}}/demo-reset.sh
