-- P3：预占 + FEFO + TTL。只新增，不改 V001/V002 任何既有列语义。

-- 1) 流水补锁定列：锁的加减从此可查、可对账。历史行由 DEFAULT 0 补齐。
ALTER TABLE inventory_ledger ADD COLUMN lock_delta DECIMAL(18,3) NOT NULL DEFAULT 0;

-- 2) /reports/ledger-trace?bizNo= 目前全表扫，补索引（跨 MySQL/H2 通用的独立 CREATE INDEX）
CREATE INDEX idx_ledger_bizno ON inventory_ledger (biz_no);

-- 3) 预占单头。一张单 = 一个 SKU × 一个仓（理由见 §4.4）
CREATE TABLE reservation (
  id              BIGINT PRIMARY KEY AUTO_INCREMENT,
  no              VARCHAR(32)   NOT NULL,
  sku_id          BIGINT        NOT NULL,
  warehouse_id    BIGINT        NOT NULL,
  qty             DECIMAL(18,3) NOT NULL,
  status          VARCHAR(16)   NOT NULL,          -- CREATED/COMMITTED/RELEASED/EXPIRED/SHIPPED
  channel         VARCHAR(32)   NULL,              -- 发起方标识（OMS/手工/压测），可空
  expires_at      DATETIME(3)   NOT NULL,          -- 建单时算死；COMMITTED 后不再生效
  release_reason  VARCHAR(16)   NULL,              -- MANUAL / TTL
  created_by      VARCHAR(64)   NOT NULL,
  created_at      DATETIME(3)   NOT NULL,
  committed_at    DATETIME(3)   NULL,
  released_at     DATETIME(3)   NULL,
  shipped_at      DATETIME(3)   NULL,
  version         INT           NOT NULL DEFAULT 0,
  UNIQUE KEY uk_rsv_no (no),
  KEY idx_rsv_expire (status, expires_at)
);

-- 4) 预占行。一行 = 一个台账行（一个批次）的锁定量
CREATE TABLE reservation_line (
  id              BIGINT PRIMARY KEY AUTO_INCREMENT,
  reservation_id  BIGINT        NOT NULL,
  inventory_id    BIGINT        NOT NULL,
  batch_id        BIGINT        NOT NULL,
  expiry_date     DATE          NOT NULL,          -- 建单时快照的效期，FEFO 的证据不依赖 join
  qty             DECIMAL(18,3) NOT NULL,
  seq             INT           NOT NULL,          -- FEFO 落锁顺序，从 1 递增
  lock_ledger_id  BIGINT        NULL,              -- 对应 RSV_LOCK 流水 id
  UNIQUE KEY uk_rsl (reservation_id, inventory_id),
  KEY idx_rsl_rsv (reservation_id)
);
