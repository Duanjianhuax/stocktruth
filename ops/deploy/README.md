# stocktruth 演示站部署（归档）

公网只读演示站的部署配置。**这是运维归档，不是 P3 代码的一部分**；带占位符，不含任何密钥/域名/IP 实值。

## 拓扑

```
浏览器 ──HTTPS──> openresty(容器, stack-net) ──/erp/*──> 宿主网桥网关 {{APP_BIND}}:28080 (erp.jar, systemd)
                        │
                        └─ 静态 SPA：{{WEB_ROOT}}/index.html（Vite dist，history 模式）
后端 ──JDBC──> 本机 MySQL 3306 库 {{DB_NAME}}
cron(每日) ──> demo-reset.sh ──> 用 ops/demo-dump.sql 重置演示库
```

- 后端只绑 `{{APP_BIND}}`（docker 网桥网关），**不对 0.0.0.0/公网裸开**，只有 openresty 能进。
- 前端静态产物由 Vite `npm run build` 生成后拷到 `{{WEB_ROOT}}`。

## OMS 服务（P4）
OMS 与 ERP 是同宿主上的**第二个独立服务、第二个库**（`stocktruth_oms`，不含任何库存数字）。部署要点：
- systemd 单元 `stocktruth-oms.service`：绑 `{{OMS_BIND}}:28082`（**不绑 0.0.0.0、不发布公网端口**），库账号走 `/etc/stocktruth-oms.env`（chmod 600，不进仓库）。
  - **取址**：openresty 是容器、OMS 是宿主进程，容器连不到宿主回环 `127.0.0.1`，故本次实绑 docker 网桥网关 `172.19.0.1:28082`（同 ERP 的 `172.19.0.1:28080` 思路）。若你的 openresty 直接跑宿主，可绑 `127.0.0.1`。
- 与 ERP 互调走本机 HTTP：OMS 用 `--app.erp.base-url=http://{{APP_BIND}}:28080` 调 ERP；ERP 不主动调 OMS（P4 单向）。
- 公网访问 `/oms` 经 openresty 反代（`nginx-stocktruth-oms.conf` 片段，追加到主 vhost 的 HTTPS server 里）。
- **端口规避**：本机部署时 `127.0.0.1:28081` 被一临时进程（relaymeter）占用，故本次 OMS 实际绑 **28082**（契约/配置均按 28082）。若你的机器 28081 空闲，可按 §11 原定改回 28081，三处同改（application.yml / service / nginx 片段 / vite proxy）。
- 演示仍只读：主 vhost 的 `if ($request_method !~ ^(GET|HEAD)$) { return 405; }` 同样覆盖 `/oms/` 的写操作，无需为 OMS 单开口子。

## 三件必须理解的事

**1. `/erp/*` 为什么按 `Accept` 分流？**
页面路由（如 `/erp/reservations`）和后端接口（`/erp/reservations`）**同前缀同路径**。浏览器地址栏导航带 `Accept: text/html`，交 SPA（`try_files … /index.html`）；axios/fetch 带 `application/json, */*`，反代到后端。用 `map $http_accept $is_spa_nav` 预判，**不能**用 `location ~ text/html` 正向正则——axios 的 Accept 含 `*/*` 会误伤。等价于前端 dev 的 `vite.config` proxy bypass。

**2. HTML 为什么必须 `Cache-Control: no-store`？**
同一个 URL 既是页面又是接口。若导航响应被浏览器/中间层缓存成 HTML，随后对同 URL 的 XHR 会命中这份 HTML 缓存，得到 `text/html` 而非 JSON，前端崩（典型报错 `n.reduce is not a function`）。故全网段 `add_header Cache-Control "no-store" always`；仅 `/assets/`（带 hash 的静态资源）7 天长缓存。

**3. 只读收口。**
公网演示站不让任何人写：vhost 里 `if ($request_method !~ ^(GET|HEAD)$) { return 405; }`，建单/确认/释放/发货一律 `405`，**挡在网关、不落后端**。后端本身仍可本地写（运维演示），但不经公网入口暴露。核对**看响应 body**：405 时 body 是 openresty 的错误页，页脚 `<hr><center>openresty/1.31.1.1</center>`；或直接看返回码是否为 `405`（**不要看响应头 `Server`**——前置网关会把它改写成 `envoy`，只有 GET 才保留 openresty，拿响应头判断会误判）。判据：`curl -X POST …/erp/reservations` 回 `405` 且 body 页脚是 openresty，即收口有效；若回 `400/409`（带业务 JSON）说明漏到后端了。

## 每日重置
- 基线：`ops/demo-dump.sql`（演示数据基线，勿作生产迁移用）。
- 脚本：`demo-reset.sh`（幂等，失败只记日志不炸）。
- 调度：`cron.d` 一条（每日低峰，非整点）。
- 手动重置：`set -a; . /etc/stocktruth-erp.env; set +a; {{APP_DIR}}/demo-reset.sh`。

## 安装步骤（占位符替换后）
1. vhost：替换 `nginx-stocktruth.conf` 里的 `{{DOMAIN}}/{{APP_BIND}}/{{SSL_CERT}}/{{SSL_KEY}}/{{WEB_ROOT}}`，拷到 `${OPENRESTY}/conf/vhost/<域名>.conf`，`nginx -t && nginx -s reload`。
2. 后端：替换 `stocktruth-erp.service` 占位符，拷到 `/etc/systemd/system/`；写 `/etc/stocktruth-erp.env`（`SPRING_DATASOURCE_USERNAME/PASSWORD`，chmod 600，**不进仓库**）；`systemctl daemon-reload && systemctl enable --now stocktruth-erp`。
   - **`/etc/stocktruth-erp.env` 只放 `KEY=value` 简单行**（USERNAME/PASSWORD）。该文件被两方读：systemd `EnvironmentFile`，以及 `demo-reset.sh` 里的 `sh . /etc/...env`。若放含特殊符号的值（如 URL 里的 `&`），`sh` source 时 `&` 会当后台执行、脚本散架，而 systemd 解析不受影响 —— 两边行为不一致极难排查。**URL 一律留空**，写在 unit 的 `ExecStart` 里（如本仓库模板做法）。
3. 重置：拷 `demo-reset.sh` 到 `{{APP_DIR}}/`、`demo-dump.sql` 到 `{{APP_DIR}}/`；`cron.d` 替换占位符后拷到 `/etc/cron.d/stocktruth-demo-reset`（root:root 644）。
   - **DB 账号需对演示库有 DDL 权限**：重置会 `DROP/CREATE TABLE`，故 `GRANT ... CREATE, DROP, ALTER, INDEX, REFERENCES ON {{DB_NAME}}.*`（演示库可给宽松些，但限定在单库）。只有 DML 权限会导致重置静默失败（仅 `reset.log` 记 FAIL）。
   - 装好后手动跑一次 `{{APP_DIR}}/demo-reset.sh` 并 `tail reset.log` 应见 `reset OK`，再以该账号跑 `ops/verify-p3.sql` 应 `12/12 ALL PASS`。

## 密钥纪律（本目录刻意不含）
`.env`、`X-Admin-Token`、DB 密码、任何 `*.key`/证书私钥一律不入仓；运行时由部署机 `/etc/stocktruth-erp.env`（chmod 600）与 ssl 目录私有持有。
