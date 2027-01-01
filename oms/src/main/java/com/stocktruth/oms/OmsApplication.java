package com.stocktruth.oms;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * OMS 独立服务：订单池 + 交接区。独立库 stocktruth_oms，独立端口 28081。
 * 铁律：本服务/本库不含任何库存数字，库存一律实时问 ERP（HTTP）。
 */
@SpringBootApplication
public class OmsApplication {
    public static void main(String[] args) {
        SpringApplication.run(OmsApplication.class, args);
    }
}
