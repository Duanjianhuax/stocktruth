CREATE TABLE schema_migrations (
  version     VARCHAR(32) PRIMARY KEY,
  applied_at  DATETIME(3) NOT NULL
);

CREATE TABLE warehouse (
  id          BIGINT PRIMARY KEY AUTO_INCREMENT,
  code        VARCHAR(32)  NOT NULL,
  name        VARCHAR(64)  NOT NULL,
  enabled     TINYINT      NOT NULL DEFAULT 1,
  UNIQUE KEY uk_wh_code (code)
);

CREATE TABLE sku (
  id               BIGINT PRIMARY KEY AUTO_INCREMENT,
  code             VARCHAR(64) NOT NULL,
  name             VARCHAR(128) NOT NULL,
  spec             VARCHAR(64)  NULL,
  unit             VARCHAR(16)  NOT NULL DEFAULT '箱',
  shelf_life_days  INT          NOT NULL,
  enabled          TINYINT      NOT NULL DEFAULT 1,
  UNIQUE KEY uk_sku_code (code)
);

CREATE TABLE batch (
  id               BIGINT PRIMARY KEY AUTO_INCREMENT,
  sku_id           BIGINT      NOT NULL,
  batch_no         VARCHAR(64) NOT NULL,
  production_date  DATE        NOT NULL,
  expiry_date      DATE        NOT NULL,
  UNIQUE KEY uk_batch (sku_id, batch_no),
  KEY idx_batch_expiry (sku_id, expiry_date)
);

CREATE TABLE inventory (
  id            BIGINT PRIMARY KEY AUTO_INCREMENT,
  sku_id        BIGINT        NOT NULL,
  warehouse_id  BIGINT        NOT NULL,
  batch_id      BIGINT        NOT NULL,
  status        VARCHAR(16)   NOT NULL,
  qty_on_hand   DECIMAL(18,3) NOT NULL DEFAULT 0,
  qty_locked    DECIMAL(18,3) NOT NULL DEFAULT 0,
  unit_cost     DECIMAL(18,6) NOT NULL DEFAULT 0,
  version       INT           NOT NULL DEFAULT 0,
  UNIQUE KEY uk_inv (sku_id, warehouse_id, batch_id, status)
);

CREATE TABLE inventory_ledger (
  id            BIGINT PRIMARY KEY AUTO_INCREMENT,
  inventory_id  BIGINT        NOT NULL,
  sku_id        BIGINT        NOT NULL,
  warehouse_id  BIGINT        NOT NULL,
  batch_id      BIGINT        NOT NULL,
  status        VARCHAR(16)   NOT NULL,
  biz_type      VARCHAR(24)   NOT NULL,
  biz_no        VARCHAR(32)   NOT NULL,
  qty_delta     DECIMAL(18,3) NOT NULL,
  cost_delta    DECIMAL(18,6) NOT NULL DEFAULT 0,
  qty_after     DECIMAL(18,3) NOT NULL,
  operator      VARCHAR(64)   NOT NULL,
  remark        VARCHAR(255)  NULL,
  occurred_at   DATETIME(3)   NOT NULL,
  UNIQUE KEY uk_ledger_biz (biz_type, biz_no, inventory_id),
  KEY idx_ledger_query (sku_id, batch_id, occurred_at)
);

CREATE TABLE doc_seq (
  doc_type  VARCHAR(16) NOT NULL,
  day       CHAR(8)     NOT NULL,
  next_val  INT         NOT NULL,
  PRIMARY KEY (doc_type, day)
);

CREATE TABLE stocktake (
  id            BIGINT PRIMARY KEY AUTO_INCREMENT,
  no            VARCHAR(32) NOT NULL,
  warehouse_id  BIGINT      NOT NULL,
  status        VARCHAR(16) NOT NULL,
  remark        VARCHAR(255) NULL,
  created_by    VARCHAR(64) NOT NULL,
  created_at    DATETIME(3) NOT NULL,
  confirmed_at  DATETIME(3) NULL,
  version       INT         NOT NULL DEFAULT 0,
  UNIQUE KEY uk_st_no (no)
);

CREATE TABLE stocktake_line (
  id             BIGINT PRIMARY KEY AUTO_INCREMENT,
  stocktake_id   BIGINT        NOT NULL,
  sku_id         BIGINT        NOT NULL,
  batch_id       BIGINT        NOT NULL,
  status         VARCHAR(16)   NOT NULL,
  book_qty       DECIMAL(18,3) NOT NULL,
  actual_qty     DECIMAL(18,3) NOT NULL,
  diff_qty       DECIMAL(18,3) NOT NULL,
  reason_code    VARCHAR(24)   NULL,
  ledger_id      BIGINT        NULL,
  KEY idx_stl (stocktake_id)
);
