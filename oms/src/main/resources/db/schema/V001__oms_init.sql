-- P4：OMS 独立库建库。铁律：本库不含任何库存数字，只存订单域数据与跨系统调用痕迹。

CREATE TABLE shop (
  id          BIGINT PRIMARY KEY AUTO_INCREMENT,
  code        VARCHAR(32)  NOT NULL,
  name        VARCHAR(128) NOT NULL,
  channel     VARCHAR(32)  NOT NULL,              -- TAOBAO / DOUYIN / YOUZAN / MANUAL
  enabled     TINYINT      NOT NULL DEFAULT 1,
  created_at  DATETIME(3)  NOT NULL,
  UNIQUE KEY uk_shop_code (code)
);

CREATE TABLE customer (
  id           BIGINT PRIMARY KEY AUTO_INCREMENT,
  code         VARCHAR(32)  NOT NULL,
  name         VARCHAR(128) NOT NULL,
  phone_masked VARCHAR(32)  NULL,                  -- 只存脱敏串，禁止存明文手机号
  created_at   DATETIME(3)  NOT NULL,
  UNIQUE KEY uk_cust_code (code)
);

CREATE TABLE sales_order (
  id                  BIGINT PRIMARY KEY AUTO_INCREMENT,
  no                  VARCHAR(32)   NOT NULL,      -- SO + yyyyMMdd + 4 位
  shop_id             BIGINT        NOT NULL,
  customer_id         BIGINT        NULL,
  status              VARCHAR(16)   NOT NULL,      -- DRAFT/SUBMITTED/AWAITING_STOCK/ALLOCATED/SHIPPED/CLOSED/CANCELLED/HANDOFF_FAILED
  warehouse_id        BIGINT        NOT NULL,      -- 一单一仓（见 §4.4）
  total_amount        DECIMAL(18,2) NOT NULL,
  currency            CHAR(3)       NOT NULL DEFAULT 'CNY',
  erp_reservation_no  VARCHAR(32)   NULL,          -- 唯一的"库存相关"字段：只是个单号引用
  erp_shipment_no     VARCHAR(32)   NULL,
  last_error_code     VARCHAR(64)   NULL,
  last_error_msg      VARCHAR(512)  NULL,
  created_at          DATETIME(3)   NOT NULL,
  updated_at          DATETIME(3)   NOT NULL,
  version             INT           NOT NULL DEFAULT 0,
  UNIQUE KEY uk_so_no (no),
  KEY idx_so_status (status, created_at)
);

CREATE TABLE sales_order_line (
  id          BIGINT PRIMARY KEY AUTO_INCREMENT,
  order_id    BIGINT        NOT NULL,
  line_no     INT           NOT NULL,
  sku_id      BIGINT        NOT NULL,
  qty         DECIMAL(18,3) NOT NULL,
  unit_price  DECIMAL(18,4) NOT NULL,
  amount      DECIMAL(18,2) NOT NULL,
  UNIQUE KEY uk_sol (order_id, line_no),
  KEY idx_sol_sku (sku_id)
);

CREATE TABLE handoff_call (
  id                 BIGINT PRIMARY KEY AUTO_INCREMENT,
  order_no           VARCHAR(32)  NOT NULL,        -- 发起方单据号，便于按单串起来
  direction          VARCHAR(8)   NOT NULL,        -- OUT（OMS→ERP）/ IN（ERP→OMS，P5 才用）
  target             VARCHAR(32)  NOT NULL,        -- ERP_RESERVATION / ERP_COMMIT / ERP_SHIPPED / ERP_RELEASE
  method             VARCHAR(8)   NOT NULL,
  path               VARCHAR(128) NOT NULL,
  idem_key           VARCHAR(128) NOT NULL,
  attempt            INT          NOT NULL,        -- 从 1 起，同一 idem_key 递增
  request_sha256     CHAR(64)     NOT NULL,        -- 请求体摘要，重放内容漂移一眼可见
  response_code      INT          NULL,            -- 拿不到响应时为 NULL，不许填 0
  response_snippet   VARCHAR(512) NULL,            -- 响应体前 512 字符，够定位问题
  result             VARCHAR(16)  NOT NULL,        -- OK / REJECTED / UNREACHABLE
  error_code         VARCHAR(64)  NULL,
  cost_ms            INT          NULL,
  created_at         DATETIME(3)  NOT NULL,
  UNIQUE KEY uk_hc (target, idem_key, attempt),
  KEY idx_hc_order (order_no, created_at)
);
