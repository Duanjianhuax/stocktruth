
-- 演示数据基线：stocktruth 演示站的干净初始数据，供每日 cron 重置 stocktruth_p3 使用。
-- 勿作生产迁移用（无 CREATE DATABASE/USE，直接导入到目标库）。
-- 含演示业务数据，不含密钥；生成方式见 ops/deploy/README.md。

/*!40101 SET @OLD_CHARACTER_SET_CLIENT=@@CHARACTER_SET_CLIENT */;
/*!40101 SET @OLD_CHARACTER_SET_RESULTS=@@CHARACTER_SET_RESULTS */;
/*!40101 SET @OLD_COLLATION_CONNECTION=@@COLLATION_CONNECTION */;
/*!50503 SET NAMES utf8mb4 */;
/*!40103 SET @OLD_TIME_ZONE=@@TIME_ZONE */;
/*!40103 SET TIME_ZONE='+00:00' */;
/*!40014 SET @OLD_UNIQUE_CHECKS=@@UNIQUE_CHECKS, UNIQUE_CHECKS=0 */;
/*!40014 SET @OLD_FOREIGN_KEY_CHECKS=@@FOREIGN_KEY_CHECKS, FOREIGN_KEY_CHECKS=0 */;
/*!40101 SET @OLD_SQL_MODE=@@SQL_MODE, SQL_MODE='NO_AUTO_VALUE_ON_ZERO' */;
/*!40111 SET @OLD_SQL_NOTES=@@SQL_NOTES, SQL_NOTES=0 */;
DROP TABLE IF EXISTS `asn`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `asn` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `no` varchar(32) NOT NULL,
  `order_id` bigint NOT NULL,
  `status` varchar(16) NOT NULL,
  `expected_arrival` date DEFAULT NULL,
  `created_at` datetime(3) NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_asn_no` (`no`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

/*!40000 ALTER TABLE `asn` DISABLE KEYS */;
/*!40000 ALTER TABLE `asn` ENABLE KEYS */;
DROP TABLE IF EXISTS `asn_line`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `asn_line` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `asn_id` bigint NOT NULL,
  `order_line_id` bigint NOT NULL,
  `qty` decimal(18,3) NOT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_asnl` (`asn_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

/*!40000 ALTER TABLE `asn_line` DISABLE KEYS */;
/*!40000 ALTER TABLE `asn_line` ENABLE KEYS */;
DROP TABLE IF EXISTS `batch`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `batch` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `sku_id` bigint NOT NULL,
  `batch_no` varchar(64) NOT NULL,
  `production_date` date NOT NULL,
  `expiry_date` date NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_batch` (`sku_id`,`batch_no`),
  KEY `idx_batch_expiry` (`sku_id`,`expiry_date`)
) ENGINE=InnoDB AUTO_INCREMENT=9 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

/*!40000 ALTER TABLE `batch` DISABLE KEYS */;
INSERT INTO `batch` VALUES (5,3,'A-EARLY','2026-03-31','2027-03-31'),(6,3,'B-LATE','2026-09-30','2027-09-30'),(7,4,'C-ONLY','2026-06-30','2027-06-30'),(8,4,'D-EXPIRED','2025-12-20','2026-12-20');
/*!40000 ALTER TABLE `batch` ENABLE KEYS */;
DROP TABLE IF EXISTS `doc_seq`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `doc_seq` (
  `doc_type` varchar(16) NOT NULL,
  `day` char(8) NOT NULL,
  `next_val` int NOT NULL,
  PRIMARY KEY (`doc_type`,`day`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

/*!40000 ALTER TABLE `doc_seq` DISABLE KEYS */;
INSERT INTO `doc_seq` VALUES ('OP','20261231',1),('RSV','20261231',5);
/*!40000 ALTER TABLE `doc_seq` ENABLE KEYS */;
DROP TABLE IF EXISTS `idempotency`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `idempotency` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `scope` varchar(32) NOT NULL,
  `idem_key` varchar(64) NOT NULL,
  `request_hash` char(64) NOT NULL,
  `response_json` text NOT NULL,
  `created_at` datetime(3) NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_idem` (`scope`,`idem_key`)
) ENGINE=InnoDB AUTO_INCREMENT=10 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

/*!40000 ALTER TABLE `idempotency` DISABLE KEYS */;
INSERT INTO `idempotency` VALUES (1,'OPENING','open-p3-1','21fa4012ad7342f86fb373d2fdc0c3a4ff1ab12a59791f57aa9f8e31362855e2','{\"bizNo\":\"OP202612310001\",\"lines\":[{\"inventoryId\":1,\"ledgerId\":1,\"status\":\"AVAILABLE\",\"qtyOnHand\":50},{\"inventoryId\":2,\"ledgerId\":2,\"status\":\"AVAILABLE\",\"qtyOnHand\":50},{\"inventoryId\":3,\"ledgerId\":3,\"status\":\"AVAILABLE\",\"qtyOnHand\":30},{\"inventoryId\":4,\"ledgerId\":4,\"status\":\"PENDING_QC\",\"qtyOnHand\":12}]}','2026-12-31 16:40:15.319'),(2,'RESERVATION_CREATE','rs-1','ad3325d4bd6bc7c92d4c6d2758bf90a66d5c22cf4862e5b0b704e455c4e6cda1','{\"id\":1,\"no\":\"RSV202612310001\",\"skuId\":3,\"warehouseId\":2,\"qty\":70.000,\"status\":\"CREATED\",\"channel\":\"MANUAL\",\"expiresAt\":\"2026-12-31T16:55:54.52\",\"createdAt\":\"2026-12-31T16:40:54.52\",\"lines\":[{\"seq\":1,\"batchId\":5,\"expiryDate\":\"2027-03-31\",\"qty\":50.000,\"inventoryId\":1,\"lockLedgerId\":5},{\"seq\":2,\"batchId\":6,\"expiryDate\":\"2027-09-30\",\"qty\":20.000,\"inventoryId\":2,\"lockLedgerId\":6}],\"lockLedgerIds\":[5,6]}','2026-12-31 16:40:54.560'),(3,'RESERVATION_CREATE','rs-2','01f402570351a21058b327011ec9d8f28748fa33cc47c2f6964cdcb58a35eb51','{\"id\":2,\"no\":\"RSV202612310002\",\"skuId\":4,\"warehouseId\":2,\"qty\":20.000,\"status\":\"CREATED\",\"channel\":\"OMNICHANNEL\",\"expiresAt\":\"2026-12-31T16:56:19.715\",\"createdAt\":\"2026-12-31T16:41:19.715\",\"lines\":[{\"seq\":1,\"batchId\":7,\"expiryDate\":\"2027-06-30\",\"qty\":20.000,\"inventoryId\":3,\"lockLedgerId\":7}],\"lockLedgerIds\":[7]}','2026-12-31 16:41:19.782'),(4,'RESERVATION_CREATE','rs-3','379efabfdf534c06a709968f6cf981e4662c274de0fa4d9e251f168fbde3493d','{\"id\":3,\"no\":\"RSV202612310003\",\"skuId\":4,\"warehouseId\":2,\"qty\":5.000,\"status\":\"CREATED\",\"channel\":\"MANUAL\",\"expiresAt\":\"2026-12-31T16:56:19.906\",\"createdAt\":\"2026-12-31T16:41:19.906\",\"lines\":[{\"seq\":1,\"batchId\":7,\"expiryDate\":\"2027-06-30\",\"qty\":5.000,\"inventoryId\":3,\"lockLedgerId\":8}],\"lockLedgerIds\":[8]}','2026-12-31 16:41:19.938'),(5,'RESERVATION_COMMIT','c-2','b16670b92d7c484f4efc53fd2bc8e501327727e0135e247d7c511c9d5386253a','{\"id\":2,\"no\":\"RSV202612310002\",\"skuId\":4,\"warehouseId\":2,\"qty\":20.000,\"status\":\"COMMITTED\",\"channel\":\"OMNICHANNEL\",\"expiresAt\":\"2026-12-31T16:56:19.715\",\"createdAt\":\"2026-12-31T16:41:19.715\",\"committedAt\":\"2026-12-31T16:41:23.603\",\"lines\":[{\"seq\":1,\"batchId\":7,\"expiryDate\":\"2027-06-30\",\"qty\":20.000,\"inventoryId\":3,\"lockLedgerId\":7}],\"lockLedgerIds\":[7]}','2026-12-31 16:41:23.614'),(6,'RESERVATION_SHIP','s-2','b16670b92d7c484f4efc53fd2bc8e501327727e0135e247d7c511c9d5386253a','{\"id\":2,\"no\":\"RSV202612310002\",\"skuId\":4,\"warehouseId\":2,\"qty\":20.000,\"status\":\"SHIPPED\",\"channel\":\"OMNICHANNEL\",\"expiresAt\":\"2026-12-31T16:56:19.715\",\"createdAt\":\"2026-12-31T16:41:19.715\",\"committedAt\":\"2026-12-31T16:41:23.603\",\"shippedAt\":\"2026-12-31T16:41:23.661\",\"lines\":[{\"seq\":1,\"batchId\":7,\"expiryDate\":\"2027-06-30\",\"qty\":20.000,\"inventoryId\":3,\"lockLedgerId\":7}],\"lockLedgerIds\":[7]}','2026-12-31 16:41:23.684'),(7,'RESERVATION_RELEASE','r-3','a35afbcddffa7ff0a4f71e9926548317bd97a7e5b4675697ea81192a223c1947','{\"id\":3,\"no\":\"RSV202612310003\",\"skuId\":4,\"warehouseId\":2,\"qty\":5.000,\"status\":\"RELEASED\",\"channel\":\"MANUAL\",\"expiresAt\":\"2026-12-31T16:56:19.906\",\"releaseReason\":\"MANUAL\",\"createdAt\":\"2026-12-31T16:41:19.906\",\"releasedAt\":\"2026-12-31T16:41:23.722\",\"lines\":[{\"seq\":1,\"batchId\":7,\"expiryDate\":\"2027-06-30\",\"qty\":5.000,\"inventoryId\":3,\"lockLedgerId\":8}],\"lockLedgerIds\":[8]}','2026-12-31 16:41:23.736'),(8,'RESERVATION_CREATE','rs-5','f6d07382f17ec1cdeb43de700a7411fad69e2731c564d3acf77c1588036899e3','{\"id\":4,\"no\":\"RSV202612310004\",\"skuId\":4,\"warehouseId\":2,\"qty\":3.000,\"status\":\"CREATED\",\"channel\":\"MANUAL\",\"expiresAt\":\"2026-12-31T16:41:29.321\",\"createdAt\":\"2026-12-31T16:41:27.321\",\"lines\":[{\"seq\":1,\"batchId\":7,\"expiryDate\":\"2027-06-30\",\"qty\":3.000,\"inventoryId\":3,\"lockLedgerId\":11}],\"lockLedgerIds\":[11]}','2026-12-31 16:41:27.344'),(9,'RESERVATION_CREATE','rs-6','3e57204512820b5e6f9d284c9c2e8deaf5163abd913634dcda2f13412b4b70c2','{\"id\":5,\"no\":\"RSV202612310005\",\"skuId\":4,\"warehouseId\":2,\"qty\":2.000,\"status\":\"CREATED\",\"channel\":\"MANUAL\",\"expiresAt\":\"2026-12-31T16:41:44.999\",\"createdAt\":\"2026-12-31T16:41:42.999\",\"lines\":[{\"seq\":1,\"batchId\":7,\"expiryDate\":\"2027-06-30\",\"qty\":2.000,\"inventoryId\":3,\"lockLedgerId\":13}],\"lockLedgerIds\":[13]}','2026-12-31 16:41:43.010');
/*!40000 ALTER TABLE `idempotency` ENABLE KEYS */;
DROP TABLE IF EXISTS `inventory`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `inventory` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `sku_id` bigint NOT NULL,
  `warehouse_id` bigint NOT NULL,
  `batch_id` bigint NOT NULL,
  `status` varchar(16) NOT NULL,
  `qty_on_hand` decimal(18,3) NOT NULL DEFAULT '0.000',
  `qty_locked` decimal(18,3) NOT NULL DEFAULT '0.000',
  `unit_cost` decimal(18,6) NOT NULL DEFAULT '0.000000',
  `version` int NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_inv` (`sku_id`,`warehouse_id`,`batch_id`,`status`)
) ENGINE=InnoDB AUTO_INCREMENT=5 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

/*!40000 ALTER TABLE `inventory` DISABLE KEYS */;
INSERT INTO `inventory` VALUES (1,3,2,5,'AVAILABLE',50.000,0.000,2.000000,2),(2,3,2,6,'AVAILABLE',50.000,0.000,2.100000,2),(3,4,2,7,'AVAILABLE',10.000,0.000,5.000000,9),(4,4,2,8,'AVAILABLE',12.000,0.000,1.000000,0);
/*!40000 ALTER TABLE `inventory` ENABLE KEYS */;
DROP TABLE IF EXISTS `inventory_ledger`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `inventory_ledger` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `inventory_id` bigint NOT NULL,
  `sku_id` bigint NOT NULL,
  `warehouse_id` bigint NOT NULL,
  `batch_id` bigint NOT NULL,
  `status` varchar(16) NOT NULL,
  `biz_type` varchar(24) NOT NULL,
  `biz_no` varchar(32) NOT NULL,
  `qty_delta` decimal(18,3) NOT NULL,
  `cost_delta` decimal(18,6) NOT NULL DEFAULT '0.000000',
  `qty_after` decimal(18,3) NOT NULL,
  `operator` varchar(64) NOT NULL,
  `remark` varchar(255) DEFAULT NULL,
  `occurred_at` datetime(3) NOT NULL,
  `lock_delta` decimal(18,3) NOT NULL DEFAULT '0.000',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_ledger_biz` (`biz_type`,`biz_no`,`inventory_id`),
  KEY `idx_ledger_query` (`sku_id`,`batch_id`,`occurred_at`),
  KEY `idx_ledger_bizno` (`biz_no`)
) ENGINE=InnoDB AUTO_INCREMENT=17 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

/*!40000 ALTER TABLE `inventory_ledger` DISABLE KEYS */;
INSERT INTO `inventory_ledger` VALUES (1,1,3,2,5,'AVAILABLE','OPENING','OP202612310001',50.000,2.000000,50.000,'system',NULL,'2026-12-31 16:40:15.297',0.000),(2,2,3,2,6,'AVAILABLE','OPENING','OP202612310001',50.000,2.100000,50.000,'system',NULL,'2026-12-31 16:40:15.297',0.000),(3,3,4,2,7,'AVAILABLE','OPENING','OP202612310001',30.000,5.000000,30.000,'system',NULL,'2026-12-31 16:40:15.297',0.000),(4,4,4,2,8,'PENDING_QC','OPENING','OP202612310001',12.000,1.000000,12.000,'system',NULL,'2026-12-31 16:40:15.297',0.000),(5,1,3,2,5,'AVAILABLE','RSV_LOCK','RSV202612310001',0.000,0.000000,50.000,'system','CREATED','2026-12-31 16:40:54.520',50.000),(6,2,3,2,6,'AVAILABLE','RSV_LOCK','RSV202612310001',0.000,0.000000,50.000,'system','CREATED','2026-12-31 16:40:54.520',20.000),(7,3,4,2,7,'AVAILABLE','RSV_LOCK','RSV202612310002',0.000,0.000000,30.000,'system','CREATED','2026-12-31 16:41:19.715',20.000),(8,3,4,2,7,'AVAILABLE','RSV_LOCK','RSV202612310003',0.000,0.000000,30.000,'system','CREATED','2026-12-31 16:41:19.906',5.000),(9,3,4,2,7,'AVAILABLE','SHIP_OUT','RSV202612310002',-20.000,0.000000,10.000,'system','COMMITTED→SHIPPED','2026-12-31 16:41:23.661',-20.000),(10,3,4,2,7,'AVAILABLE','RSV_RELEASE','RSV202612310003',0.000,0.000000,10.000,'system','CREATED/COMMITTED→RELEASED','2026-12-31 16:41:23.722',-5.000),(11,3,4,2,7,'AVAILABLE','RSV_LOCK','RSV202612310004',0.000,0.000000,10.000,'system','CREATED','2026-12-31 16:41:27.321',3.000),(12,3,4,2,7,'AVAILABLE','RSV_EXPIRE','RSV202612310004',0.000,0.000000,10.000,'system','CREATED→EXPIRED(TTL)','2026-12-31 16:41:30.459',-3.000),(13,3,4,2,7,'AVAILABLE','RSV_LOCK','RSV202612310005',0.000,0.000000,10.000,'system','CREATED','2026-12-31 16:41:42.999',2.000),(14,3,4,2,7,'AVAILABLE','RSV_EXPIRE','RSV202612310005',0.000,0.000000,10.000,'system','CREATED→EXPIRED(TTL)','2026-12-31 16:41:50.376',-2.000),(15,1,3,2,5,'AVAILABLE','RSV_EXPIRE','RSV202612310001',0.000,0.000000,50.000,'system','CREATED→EXPIRED(TTL)','2026-12-31 16:56:50.536',-50.000),(16,2,3,2,6,'AVAILABLE','RSV_EXPIRE','RSV202612310001',0.000,0.000000,50.000,'system','CREATED→EXPIRED(TTL)','2026-12-31 16:56:50.536',-20.000);
/*!40000 ALTER TABLE `inventory_ledger` ENABLE KEYS */;
DROP TABLE IF EXISTS `purchase_order`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `purchase_order` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `no` varchar(32) NOT NULL,
  `supplier_id` bigint NOT NULL,
  `warehouse_id` bigint NOT NULL,
  `requisition_no` varchar(32) DEFAULT NULL,
  `status` varchar(16) NOT NULL,
  `total_amount` decimal(18,6) NOT NULL DEFAULT '0.000000',
  `expected_date` date DEFAULT NULL,
  `created_at` datetime(3) NOT NULL,
  `confirmed_at` datetime(3) DEFAULT NULL,
  `version` int NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_po_no` (`no`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

/*!40000 ALTER TABLE `purchase_order` DISABLE KEYS */;
/*!40000 ALTER TABLE `purchase_order` ENABLE KEYS */;
DROP TABLE IF EXISTS `purchase_order_line`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `purchase_order_line` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `order_id` bigint NOT NULL,
  `sku_id` bigint NOT NULL,
  `qty` decimal(18,3) NOT NULL,
  `unit_price` decimal(18,6) NOT NULL,
  `amount` decimal(18,6) NOT NULL,
  `received_qty` decimal(18,3) NOT NULL DEFAULT '0.000',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_pol_sku` (`order_id`,`sku_id`),
  KEY `idx_pol` (`order_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

/*!40000 ALTER TABLE `purchase_order_line` DISABLE KEYS */;
/*!40000 ALTER TABLE `purchase_order_line` ENABLE KEYS */;
DROP TABLE IF EXISTS `purchase_requisition`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `purchase_requisition` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `no` varchar(32) NOT NULL,
  `status` varchar(16) NOT NULL,
  `applicant` varchar(64) NOT NULL,
  `remark` varchar(255) DEFAULT NULL,
  `created_at` datetime(3) NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_pr_no` (`no`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

/*!40000 ALTER TABLE `purchase_requisition` DISABLE KEYS */;
/*!40000 ALTER TABLE `purchase_requisition` ENABLE KEYS */;
DROP TABLE IF EXISTS `purchase_requisition_line`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `purchase_requisition_line` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `requisition_id` bigint NOT NULL,
  `sku_id` bigint NOT NULL,
  `qty` decimal(18,3) NOT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_prl` (`requisition_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

/*!40000 ALTER TABLE `purchase_requisition_line` DISABLE KEYS */;
/*!40000 ALTER TABLE `purchase_requisition_line` ENABLE KEYS */;
DROP TABLE IF EXISTS `receipt`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `receipt` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `no` varchar(32) NOT NULL,
  `order_id` bigint NOT NULL,
  `asn_id` bigint DEFAULT NULL,
  `warehouse_id` bigint NOT NULL,
  `status` varchar(16) NOT NULL,
  `received_by` varchar(64) NOT NULL,
  `created_at` datetime(3) NOT NULL,
  `qc_at` datetime(3) DEFAULT NULL,
  `version` int NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_rc_no` (`no`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

/*!40000 ALTER TABLE `receipt` DISABLE KEYS */;
/*!40000 ALTER TABLE `receipt` ENABLE KEYS */;
DROP TABLE IF EXISTS `receipt_line`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `receipt_line` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `receipt_id` bigint NOT NULL,
  `order_line_id` bigint NOT NULL,
  `sku_id` bigint NOT NULL,
  `batch_id` bigint NOT NULL,
  `qty` decimal(18,3) NOT NULL,
  `pass_qty` decimal(18,3) NOT NULL DEFAULT '0.000',
  `fail_qty` decimal(18,3) NOT NULL DEFAULT '0.000',
  `unit_price` decimal(18,6) NOT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_rcl` (`receipt_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

/*!40000 ALTER TABLE `receipt_line` DISABLE KEYS */;
/*!40000 ALTER TABLE `receipt_line` ENABLE KEYS */;
DROP TABLE IF EXISTS `reservation`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `reservation` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `no` varchar(32) NOT NULL,
  `sku_id` bigint NOT NULL,
  `warehouse_id` bigint NOT NULL,
  `qty` decimal(18,3) NOT NULL,
  `status` varchar(16) NOT NULL,
  `channel` varchar(32) DEFAULT NULL,
  `expires_at` datetime(3) NOT NULL,
  `release_reason` varchar(16) DEFAULT NULL,
  `created_by` varchar(64) NOT NULL,
  `created_at` datetime(3) NOT NULL,
  `committed_at` datetime(3) DEFAULT NULL,
  `released_at` datetime(3) DEFAULT NULL,
  `shipped_at` datetime(3) DEFAULT NULL,
  `version` int NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_rsv_no` (`no`),
  KEY `idx_rsv_expire` (`status`,`expires_at`)
) ENGINE=InnoDB AUTO_INCREMENT=6 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

/*!40000 ALTER TABLE `reservation` DISABLE KEYS */;
INSERT INTO `reservation` VALUES (1,'RSV202612310001',3,2,70.000,'EXPIRED','MANUAL','2026-12-31 16:55:54.520','TTL','system','2026-12-31 16:40:54.520',NULL,'2026-12-31 16:56:50.536',NULL,1),(2,'RSV202612310002',4,2,20.000,'SHIPPED','OMNICHANNEL','2026-12-31 16:56:19.715',NULL,'system','2026-12-31 16:41:19.715','2026-12-31 16:41:23.603',NULL,'2026-12-31 16:41:23.661',2),(3,'RSV202612310003',4,2,5.000,'RELEASED','MANUAL','2026-12-31 16:56:19.906','MANUAL','system','2026-12-31 16:41:19.906',NULL,'2026-12-31 16:41:23.722',NULL,1),(4,'RSV202612310004',4,2,3.000,'EXPIRED','MANUAL','2026-12-31 16:41:29.321','TTL','system','2026-12-31 16:41:27.321',NULL,'2026-12-31 16:41:30.459',NULL,1),(5,'RSV202612310005',4,2,2.000,'EXPIRED','MANUAL','2026-12-31 16:41:44.999','TTL','system','2026-12-31 16:41:42.999',NULL,'2026-12-31 16:41:50.376',NULL,1);
/*!40000 ALTER TABLE `reservation` ENABLE KEYS */;
DROP TABLE IF EXISTS `reservation_line`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `reservation_line` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `reservation_id` bigint NOT NULL,
  `inventory_id` bigint NOT NULL,
  `batch_id` bigint NOT NULL,
  `expiry_date` date NOT NULL,
  `qty` decimal(18,3) NOT NULL,
  `seq` int NOT NULL,
  `lock_ledger_id` bigint DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_rsl` (`reservation_id`,`inventory_id`),
  KEY `idx_rsl_rsv` (`reservation_id`)
) ENGINE=InnoDB AUTO_INCREMENT=7 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

/*!40000 ALTER TABLE `reservation_line` DISABLE KEYS */;
INSERT INTO `reservation_line` VALUES (1,1,1,5,'2027-03-31',50.000,1,5),(2,1,2,6,'2027-09-30',20.000,2,6),(3,2,3,7,'2027-06-30',20.000,1,7),(4,3,3,7,'2027-06-30',5.000,1,8),(5,4,3,7,'2027-06-30',3.000,1,11),(6,5,3,7,'2027-06-30',2.000,1,13);
/*!40000 ALTER TABLE `reservation_line` ENABLE KEYS */;
DROP TABLE IF EXISTS `schema_migrations`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `schema_migrations` (
  `version` varchar(32) NOT NULL,
  `applied_at` datetime(3) NOT NULL,
  PRIMARY KEY (`version`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

/*!40000 ALTER TABLE `schema_migrations` DISABLE KEYS */;
INSERT INTO `schema_migrations` VALUES ('V001__p1_init.sql','2026-12-31 16:38:48.494'),('V002__p2_purchase.sql','2026-12-31 16:38:48.698'),('V003__p3_reservation.sql','2026-12-31 16:38:48.797'),('V004__p4_shipment.sql','2026-12-31 22:39:24.000');
/*!40000 ALTER TABLE `schema_migrations` ENABLE KEYS */;
DROP TABLE IF EXISTS `shipment`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `shipment` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `no` varchar(32) NOT NULL,
  `reservation_no` varchar(32) NOT NULL,
  `warehouse_id` bigint NOT NULL,
  `channel` varchar(32) NOT NULL,
  `external_no` varchar(64) DEFAULT NULL,
  `qty_total` decimal(18,3) NOT NULL,
  `shipped_at` datetime(3) NOT NULL,
  `created_at` datetime(3) NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_ship_no` (`no`),
  UNIQUE KEY `uk_ship_rsv` (`reservation_no`),
  KEY `idx_ship_wh_time` (`warehouse_id`,`shipped_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

/*!40000 ALTER TABLE `shipment` DISABLE KEYS */;
/*!40000 ALTER TABLE `shipment` ENABLE KEYS */;
DROP TABLE IF EXISTS `shipment_line`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `shipment_line` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `shipment_id` bigint NOT NULL,
  `reservation_line_id` bigint NOT NULL,
  `sku_id` bigint NOT NULL,
  `batch_id` bigint NOT NULL,
  `inventory_id` bigint NOT NULL,
  `expiry_date` date NOT NULL,
  `qty` decimal(18,3) NOT NULL,
  `seq` int NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_shipl_resline` (`reservation_line_id`),
  KEY `idx_shipl_ship` (`shipment_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

/*!40000 ALTER TABLE `shipment_line` DISABLE KEYS */;
/*!40000 ALTER TABLE `shipment_line` ENABLE KEYS */;
DROP TABLE IF EXISTS `sku`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `sku` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `code` varchar(64) NOT NULL,
  `name` varchar(128) NOT NULL,
  `spec` varchar(64) DEFAULT NULL,
  `unit` varchar(16) NOT NULL DEFAULT '箱',
  `shelf_life_days` int NOT NULL,
  `enabled` tinyint NOT NULL DEFAULT '1',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_sku_code` (`code`)
) ENGINE=InnoDB AUTO_INCREMENT=5 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

/*!40000 ALTER TABLE `sku` DISABLE KEYS */;
INSERT INTO `sku` VALUES (3,'P3-SKU-1','冻干草莓','500g/袋','袋',365,1),(4,'P3-SKU-2','原味曲奇','200g/盒','盒',180,1);
/*!40000 ALTER TABLE `sku` ENABLE KEYS */;
DROP TABLE IF EXISTS `stocktake`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `stocktake` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `no` varchar(32) NOT NULL,
  `warehouse_id` bigint NOT NULL,
  `status` varchar(16) NOT NULL,
  `remark` varchar(255) DEFAULT NULL,
  `created_by` varchar(64) NOT NULL,
  `created_at` datetime(3) NOT NULL,
  `confirmed_at` datetime(3) DEFAULT NULL,
  `version` int NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_st_no` (`no`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

/*!40000 ALTER TABLE `stocktake` DISABLE KEYS */;
/*!40000 ALTER TABLE `stocktake` ENABLE KEYS */;
DROP TABLE IF EXISTS `stocktake_line`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `stocktake_line` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `stocktake_id` bigint NOT NULL,
  `sku_id` bigint NOT NULL,
  `batch_id` bigint NOT NULL,
  `status` varchar(16) NOT NULL,
  `book_qty` decimal(18,3) NOT NULL,
  `actual_qty` decimal(18,3) NOT NULL,
  `diff_qty` decimal(18,3) NOT NULL,
  `reason_code` varchar(24) DEFAULT NULL,
  `ledger_id` bigint DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_stl` (`stocktake_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

/*!40000 ALTER TABLE `stocktake_line` DISABLE KEYS */;
/*!40000 ALTER TABLE `stocktake_line` ENABLE KEYS */;
DROP TABLE IF EXISTS `supplier`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `supplier` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `code` varchar(32) NOT NULL,
  `name` varchar(128) NOT NULL,
  `contact` varchar(64) DEFAULT NULL,
  `enabled` tinyint NOT NULL DEFAULT '1',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_supplier_code` (`code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

/*!40000 ALTER TABLE `supplier` DISABLE KEYS */;
INSERT INTO `supplier` VALUES (1,'S-HZ-01','杭州鲜果供应链','李经理 138****0001',1),(2,'S-SH-02','上海烘焙原料','王经理 139****0002',1),(3,'S-DISABLED','已停用供应商（演示停用过滤）','—',0);
/*!40000 ALTER TABLE `supplier` ENABLE KEYS */;
DROP TABLE IF EXISTS `warehouse`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `warehouse` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `code` varchar(32) NOT NULL,
  `name` varchar(64) NOT NULL,
  `enabled` tinyint NOT NULL DEFAULT '1',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_wh_code` (`code`)
) ENGINE=InnoDB AUTO_INCREMENT=3 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

/*!40000 ALTER TABLE `warehouse` DISABLE KEYS */;
INSERT INTO `warehouse` VALUES (2,'P3-WH','杭州主仓',1);
/*!40000 ALTER TABLE `warehouse` ENABLE KEYS */;
/*!40103 SET TIME_ZONE=@OLD_TIME_ZONE */;

/*!40101 SET SQL_MODE=@OLD_SQL_MODE */;
/*!40014 SET FOREIGN_KEY_CHECKS=@OLD_FOREIGN_KEY_CHECKS */;
/*!40014 SET UNIQUE_CHECKS=@OLD_UNIQUE_CHECKS */;
/*!40101 SET CHARACTER_SET_CLIENT=@OLD_CHARACTER_SET_CLIENT */;
/*!40101 SET CHARACTER_SET_RESULTS=@OLD_CHARACTER_SET_RESULTS */;
/*!40101 SET COLLATION_CONNECTION=@OLD_COLLATION_CONNECTION */;
/*!40111 SET SQL_NOTES=@OLD_SQL_NOTES */;

