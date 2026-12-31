CREATE TABLE idempotency (
  id            BIGINT PRIMARY KEY AUTO_INCREMENT,
  scope         VARCHAR(32)  NOT NULL,
  idem_key      VARCHAR(64)  NOT NULL,
  request_hash  CHAR(64)     NOT NULL,
  response_json TEXT         NOT NULL,
  created_at    DATETIME(3)  NOT NULL,
  UNIQUE KEY uk_idem (scope, idem_key)
);

CREATE TABLE supplier (
  id        BIGINT PRIMARY KEY AUTO_INCREMENT,
  code      VARCHAR(32)  NOT NULL,
  name      VARCHAR(128) NOT NULL,
  contact   VARCHAR(64)  NULL,
  enabled   TINYINT      NOT NULL DEFAULT 1,
  UNIQUE KEY uk_supplier_code (code)
);

CREATE TABLE purchase_requisition (
  id          BIGINT PRIMARY KEY AUTO_INCREMENT,
  no          VARCHAR(32) NOT NULL,
  status      VARCHAR(16) NOT NULL,
  applicant   VARCHAR(64) NOT NULL,
  remark      VARCHAR(255) NULL,
  created_at  DATETIME(3) NOT NULL,
  UNIQUE KEY uk_pr_no (no)
);

CREATE TABLE purchase_requisition_line (
  id              BIGINT PRIMARY KEY AUTO_INCREMENT,
  requisition_id  BIGINT        NOT NULL,
  sku_id          BIGINT        NOT NULL,
  qty             DECIMAL(18,3) NOT NULL,
  KEY idx_prl (requisition_id)
);

CREATE TABLE purchase_order (
  id             BIGINT PRIMARY KEY AUTO_INCREMENT,
  no             VARCHAR(32)  NOT NULL,
  supplier_id    BIGINT       NOT NULL,
  warehouse_id   BIGINT       NOT NULL,
  requisition_no VARCHAR(32)  NULL,
  status         VARCHAR(16)  NOT NULL,
  total_amount   DECIMAL(18,6) NOT NULL DEFAULT 0,
  expected_date  DATE         NULL,
  created_at     DATETIME(3)  NOT NULL,
  confirmed_at   DATETIME(3)  NULL,
  version        INT          NOT NULL DEFAULT 0,
  UNIQUE KEY uk_po_no (no)
);

CREATE TABLE purchase_order_line (
  id            BIGINT PRIMARY KEY AUTO_INCREMENT,
  order_id      BIGINT        NOT NULL,
  sku_id        BIGINT        NOT NULL,
  qty           DECIMAL(18,3) NOT NULL,
  unit_price    DECIMAL(18,6) NOT NULL,
  amount        DECIMAL(18,6) NOT NULL,
  received_qty  DECIMAL(18,3) NOT NULL DEFAULT 0,
  KEY idx_pol (order_id),
  UNIQUE KEY uk_pol_sku (order_id, sku_id)
);

CREATE TABLE asn (
  id                BIGINT PRIMARY KEY AUTO_INCREMENT,
  no                VARCHAR(32) NOT NULL,
  order_id          BIGINT      NOT NULL,
  status            VARCHAR(16) NOT NULL,
  expected_arrival  DATE        NULL,
  created_at        DATETIME(3) NOT NULL,
  UNIQUE KEY uk_asn_no (no)
);

CREATE TABLE asn_line (
  id             BIGINT PRIMARY KEY AUTO_INCREMENT,
  asn_id         BIGINT        NOT NULL,
  order_line_id  BIGINT        NOT NULL,
  qty            DECIMAL(18,3) NOT NULL,
  KEY idx_asnl (asn_id)
);

CREATE TABLE receipt (
  id            BIGINT PRIMARY KEY AUTO_INCREMENT,
  no            VARCHAR(32) NOT NULL,
  order_id      BIGINT      NOT NULL,
  asn_id        BIGINT      NULL,
  warehouse_id  BIGINT      NOT NULL,
  status        VARCHAR(16) NOT NULL,
  received_by   VARCHAR(64) NOT NULL,
  created_at    DATETIME(3) NOT NULL,
  qc_at         DATETIME(3) NULL,
  version       INT         NOT NULL DEFAULT 0,
  UNIQUE KEY uk_rc_no (no)
);

CREATE TABLE receipt_line (
  id             BIGINT PRIMARY KEY AUTO_INCREMENT,
  receipt_id     BIGINT        NOT NULL,
  order_line_id  BIGINT        NOT NULL,
  sku_id         BIGINT        NOT NULL,
  batch_id       BIGINT        NOT NULL,
  qty            DECIMAL(18,3) NOT NULL,
  pass_qty       DECIMAL(18,3) NOT NULL DEFAULT 0,
  fail_qty       DECIMAL(18,3) NOT NULL DEFAULT 0,
  unit_price     DECIMAL(18,6) NOT NULL,
  KEY idx_rcl (receipt_id)
);
