-- P4：出库单据化。只新增，不改 V001/V002/V003 任何既有列语义。
-- 目的：让 shipped 之后 ERP 侧"有单可查"，P5 三方对账才有"ERP 出库"这一方。

CREATE TABLE shipment (
  id              BIGINT PRIMARY KEY AUTO_INCREMENT,
  no              VARCHAR(32)   NOT NULL,          -- SH + yyyyMMdd + 4 位
  reservation_no  VARCHAR(32)   NOT NULL,          -- 来源预占单，一预占只允许一张出库单
  warehouse_id    BIGINT        NOT NULL,
  channel         VARCHAR(32)   NOT NULL,          -- OMS / MANUAL / STRESS
  external_no     VARCHAR(64)   NULL,              -- 外部平台单号（P5 填，本期留空）
  qty_total       DECIMAL(18,3) NOT NULL,
  shipped_at      DATETIME(3)   NOT NULL,
  created_at      DATETIME(3)   NOT NULL,
  UNIQUE KEY uk_ship_no (no),
  UNIQUE KEY uk_ship_rsv (reservation_no),
  KEY idx_ship_wh_time (warehouse_id, shipped_at)
);

CREATE TABLE shipment_line (
  id                   BIGINT PRIMARY KEY AUTO_INCREMENT,
  shipment_id          BIGINT        NOT NULL,
  reservation_line_id  BIGINT        NOT NULL,     -- 一预占行只允许出一行货
  sku_id               BIGINT        NOT NULL,
  batch_id             BIGINT        NOT NULL,
  inventory_id         BIGINT        NOT NULL,
  expiry_date          DATE          NOT NULL,     -- 从 reservation_line 快照带过来，不 join batch
  qty                  DECIMAL(18,3) NOT NULL,
  seq                  INT           NOT NULL,     -- 与 reservation_line.seq 对齐
  UNIQUE KEY uk_shipl_resline (reservation_line_id),
  KEY idx_shipl_ship (shipment_id)
);
