package com.stocktruth.oms.integration;

import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestTemplate;

import java.time.Duration;

/**
 * ERP 调用用的 RestTemplate（带连接/读取超时）。
 * 做成 Bean 以便测试用 MockRestServiceServer 绑定——绝不打真 ERP（§11.8）。
 */
@Configuration
public class ErpConfig {

    @Bean
    public RestTemplate erpRestTemplate(RestTemplateBuilder builder,
                                        org.springframework.core.env.Environment env) {
        long timeoutMs = Long.parseLong(env.getProperty("app.erp.timeout-ms", "3000"));
        Duration d = Duration.ofMillis(timeoutMs);
        return builder.setConnectTimeout(d).setReadTimeout(d).build();
    }
}
