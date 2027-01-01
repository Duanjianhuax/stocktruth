package com.stocktruth.oms.handoff;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.stocktruth.oms.integration.ErpResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.HexFormat;

/**
 * 交接留痕：每次跨系统调用落一行 handoff_call，绝不吞。
 * attempt 取同 (target, idem_key) 已用最大值 +1；response_code 拿不到响应时留 NULL（不填 0）。
 */
@Component
@RequiredArgsConstructor
public class HandoffRecorder {

    private static final int SNIPPET_MAX = 512;
    private final HandoffCallMapper mapper;
    private final ObjectMapper objectMapper;

    /**
     * @param result OK / REJECTED / UNREACHABLE
     */
    public HandoffCall record(String orderNo, String target, String method, String path, String idemKey,
                              Object requestBody, ErpResponse resp, String result, String errorCode) {
        int attempt = mapper.maxAttempt(target, idemKey) + 1;
        HandoffCall c = new HandoffCall();
        c.setOrderNo(orderNo);
        c.setDirection("OUT");
        c.setTarget(target);
        c.setMethod(method);
        c.setPath(path);
        c.setIdemKey(idemKey);
        c.setAttempt(attempt);
        c.setRequestSha256(sha256(requestBody));
        c.setResponseCode(resp == null ? null : resp.statusCode());
        String snippet = resp == null || resp.body() == null ? null : snippet(resp.body());
        c.setResponseSnippet(snippet);
        c.setResult(result);
        c.setErrorCode(errorCode);
        c.setCostMs(resp == null ? null : resp.costMs());
        c.setCreatedAt(LocalDateTime.now());
        mapper.insert(c);
        return c;
    }

    private String snippet(String body) {
        return body.length() <= SNIPPET_MAX ? body : body.substring(0, SNIPPET_MAX);
    }

    /** 同一步（target + idem_key）已用的最大 attempt；从未调用为 0。 */
    public int usedAttempt(String target, String idemKey) {
        return mapper.maxAttempt(target, idemKey);
    }

    /** 请求体摘要：Jackson 规范化序列化后取 SHA-256，重放内容漂移一眼可见。 */
    private String sha256(Object body) {
        try {
            byte[] bytes = objectMapper.writeValueAsBytes(body == null ? "null" : body);
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(bytes));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
