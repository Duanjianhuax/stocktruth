package com.stocktruth.oms.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.stocktruth.oms.common.BizException;
import com.stocktruth.oms.handoff.HandoffRecorder;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 交接编排：每次调用都（1）派生幂等键、（2）判重试上限、（3）调 ERP、（4）落 handoff_call、（5）按码分流。
 *
 * 幂等键派生（§4.7 逐字）：同一订单同一步永不换号，重放才打到 ERP 同一幂等作用域：
 *   建预占 oms:{orderNo}:reserve / 确认 oms:{orderNo}:commit / 发货 oms:{orderNo}:ship / 释放 oms:{orderNo}:release
 *
 * 重试（§4.8）：自动重试 0 次；只有人工 retry 会再次进入。单步 attempt 累计 > 3 → 409 HANDOFF_LIMIT_EXCEEDED。
 */
@Component
@RequiredArgsConstructor
public class ErpHandoff {

    private static final int MAX_ATTEMPT = 3;
    private final ErpClient client;
    private final HandoffRecorder recorder;
    private final ObjectMapper objectMapper;

    public static String idemKey(String orderNo, String step) {
        return "oms:" + orderNo + ":" + step;
    }

    /** 建预占。target=ERP_RESERVATION。 */
    public HandoffOutcome reserve(String orderNo, Map<String, Object> body) {
        return execute(orderNo, "ERP_RESERVATION", "POST", "/erp/reservations",
                idemKey(orderNo, "reserve"), body, () -> client.reserve(idemKey(orderNo, "reserve"), body));
    }

    public HandoffOutcome commit(String orderNo, String reservationNo) {
        String path = "/erp/reservations/" + reservationNo + "/commit";
        return execute(orderNo, "ERP_COMMIT", "POST", path,
                idemKey(orderNo, "commit"), Map.of("no", reservationNo),
                () -> client.commit(idemKey(orderNo, "commit"), reservationNo));
    }

    public HandoffOutcome ship(String orderNo, String reservationNo) {
        String path = "/erp/reservations/" + reservationNo + "/shipped";
        return execute(orderNo, "ERP_SHIPPED", "POST", path,
                idemKey(orderNo, "ship"), Map.of("no", reservationNo),
                () -> client.ship(idemKey(orderNo, "ship"), reservationNo));
    }

    public HandoffOutcome release(String orderNo, String reservationNo) {
        String path = "/erp/reservations/" + reservationNo;
        return execute(orderNo, "ERP_RELEASE", "DELETE", path,
                idemKey(orderNo, "release"), Map.of("no", reservationNo),
                () -> client.release(idemKey(orderNo, "release"), reservationNo));
    }

    /** 该步已用掉的 attempt（用于重试上限判断，在真正发起前算）。 */
    public int usedAttempt(String target, String idemKey) {
        return recorder.usedAttempt(target, idemKey);
    }

    private HandoffOutcome execute(String orderNo, String target, String method, String path,
                                   String idemKey, Object requestBody, java.util.function.Supplier<ErpResponse> call) {
        if (recorder.usedAttempt(target, idemKey) >= MAX_ATTEMPT) {
            throw new BizException("HANDOFF_LIMIT_EXCEEDED", 409,
                    "重试已达上限（单步 attempt > " + MAX_ATTEMPT + "）: " + target);
        }
        ErpResponse resp = call.get();
        HandoffOutcome outcome = classify(resp);
        recorder.record(orderNo, target, method, path, idemKey, requestBody, resp, outcome.result, outcome.erpErrorCode());
        return outcome;
    }

    /** OK / REJECTED / UNREACHABLE；REJECTED 带 ERP 原码（从 body.code 提取）。 */
    private HandoffOutcome classify(ErpResponse resp) {
        if (resp.unreachable()) {
            return new HandoffOutcome("UNREACHABLE", null, null);
        }
        if (resp.ok()) {
            return new HandoffOutcome("OK", resp.statusCode(), parseBody(resp.body()));
        }
        return new HandoffOutcome("REJECTED", resp.statusCode(), parseBody(resp.body()));
    }

    private JsonNode parseBody(String body) {
        if (body == null || body.isBlank()) return null;
        try {
            return objectMapper.readTree(body);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * @param result OK / REJECTED / UNREACHABLE
     * @param statusCode HTTP 码；UNREACHABLE 为 null
     * @param body 解析后的响应体（可能为 null）
     */
    public record HandoffOutcome(String result, Integer statusCode, JsonNode body) {
        public boolean ok() { return "OK".equals(result); }
        public boolean unreachable() { return "UNREACHABLE".equals(result); }
        public boolean rejected() { return "REJECTED".equals(result); }

        /** ERP 业务错码（body.code），无则 null。 */
        public String erpErrorCode() {
            return body != null && body.hasNonNull("code") ? body.get("code").asText() : null;
        }

        /** 便捷：取 ERP 返回的某个字段字符串。 */
        public String field(String name) {
            return body != null && body.hasNonNull(name) ? body.get(name).asText() : null;
        }

        public Map<String, Object> asMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("result", result);
            m.put("statusCode", statusCode);
            m.put("erpErrorCode", erpErrorCode());
            return m;
        }
    }
}
