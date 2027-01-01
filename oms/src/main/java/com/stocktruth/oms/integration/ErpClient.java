package com.stocktruth.oms.integration;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

import java.util.Map;

/**
 * ERP 唯一出口。OMS 不碰 ERP 库，只经此走 HTTP。
 * 连不上/超时 → ErpResponse(statusCode=null, unreachable=true)，绝不抛到上层把订单流程炸掉；
 * HTTP 4xx/5xx 有响应 → 保留真实 statusCode + body，由调用方按码分流（尤其 409 = 业务拒绝而非不可达）。
 */
@Slf4j
@Component
public class ErpClient {

    private final RestTemplate rest;
    private final String baseUrl;

    public ErpClient(RestTemplate erpRestTemplate,
                     @Value("${app.erp.base-url:http://127.0.0.1:28080}") String baseUrl) {
        this.rest = erpRestTemplate;
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
    }

    public ErpResponse reserve(String idemKey, Map<String, Object> body) {
        return call(HttpMethod.POST, "/erp/reservations", idemKey, body);
    }

    public ErpResponse commit(String idemKey, String reservationNo) {
        return call(HttpMethod.POST, "/erp/reservations/" + reservationNo + "/commit", idemKey, Map.of());
    }

    public ErpResponse ship(String idemKey, String reservationNo) {
        return call(HttpMethod.POST, "/erp/reservations/" + reservationNo + "/shipped", idemKey, Map.of());
    }

    public ErpResponse release(String idemKey, String reservationNo) {
        return call(HttpMethod.DELETE, "/erp/reservations/" + reservationNo, idemKey, null);
    }

    private ErpResponse call(HttpMethod method, String path, String idemKey, Map<String, Object> body) {
        long start = System.currentTimeMillis();
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (idemKey != null) headers.set("X-Idem-Key", idemKey);
        headers.set("X-Operator", "oms");
        HttpEntity<Object> entity = new HttpEntity<>(body, headers);
        try {
            var resp = rest.exchange(baseUrl + path, method, entity, String.class);
            return new ErpResponse(resp.getStatusCode().value(), resp.getBody(),
                    (int) (System.currentTimeMillis() - start), false);
        } catch (HttpStatusCodeException e) {
            // 有响应的错误（4xx/5xx）：保留真实状态码与 body
            return new ErpResponse(e.getStatusCode().value(), e.getResponseBodyAsString(),
                    (int) (System.currentTimeMillis() - start), false);
        } catch (RestClientException e) {
            log.warn("ERP unreachable {} {}: {}", method, path, e.getMessage());
            return new ErpResponse(null, null, (int) (System.currentTimeMillis() - start), true);
        }
    }
}
