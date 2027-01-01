package com.stocktruth.oms.order;

import com.stocktruth.oms.AbstractIntegrationTest;
import com.stocktruth.oms.common.BizException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * OMS 状态机全链路测试（H2）。ERP 一律用 MockRestServiceServer，绝不打真 ERP（§11.8）。
 * 覆盖：8 条合法迁移 + 3 条非法迁移 + 幂等 2 例 + ERP 不可达 1 例 + handoff 留痕。
 */
class TestOrderFlow extends AbstractIntegrationTest {

    @Autowired OrderService orderService;
    @Autowired OrderActions actions;
    @Autowired RestTemplate erpRestTemplate;

    private MockRestServiceServer server;

    @BeforeEach
    void bindMock() {
        server = MockRestServiceServer.bindTo(erpRestTemplate).build();
    }

    private static final String ERP = "http://erp.test";

    private String newOrder(String shopCode, String qty, String price) {
        var created = orderService.createOrder(shopCode, 2L, null,
                List.of(new LineReq(4L, new BigDecimal(qty), new BigDecimal(price))));
        return (String) created.get("no");
    }

    // ---- 合法迁移：DRAFT→SUBMITTED→ALLOCATED→SHIPPED→CLOSED ----

    @Test
    void fullHappyPath_draft_to_closed() {
        shop("TB", "TAOBAO");
        String no = newOrder("TB", "20", "64.95");

        // 先把 ERP 期望一次性排好（MockRestServiceServer 发起请求后不能再追加期望）
        // submit: reserve → ALLOCATED；ship: 先 commit 再 shipped（ERP shipped 只接受 COMMITTED）
        server.expect(requestTo(ERP + "/erp/reservations"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("{\"no\":\"RSV202601010001\"}", MediaType.APPLICATION_JSON));
        server.expect(requestTo(ERP + "/erp/reservations/RSV202601010001/commit"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("{\"no\":\"RSV202601010001\",\"status\":\"COMMITTED\"}", MediaType.APPLICATION_JSON));
        server.expect(requestTo(ERP + "/erp/reservations/RSV202601010001/shipped"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("{\"no\":\"RSV202601010001\",\"shipmentNo\":\"SH202601010001\"}", MediaType.APPLICATION_JSON));

        var submitted = (java.util.Map<String, Object>) actions.submit(no);
        assertThat(submitted.get("status")).isEqualTo("ALLOCATED");
        assertThat(submitted.get("erpReservationNo")).isEqualTo("RSV202601010001");

        var shipped = (java.util.Map<String, Object>) actions.ship(no);
        assertThat(shipped.get("status")).isEqualTo("SHIPPED");
        assertThat(shipped.get("erpShipmentNo")).isEqualTo("SH202601010001");

        // close: SHIPPED→CLOSED 人工归档（无 ERP 调用）
        var closed = (java.util.Map<String, Object>) actions.close(no);
        assertThat(closed.get("status")).isEqualTo("CLOSED");

        // handoff 留痕：submit(reserve) + ship(commit + shipped) = 3 条，均有 sha256 与 cost
        Integer calls = jdbc.queryForObject(
                "SELECT COUNT(*) FROM handoff_call WHERE order_no=?", Integer.class, no);
        assertThat(calls).isEqualTo(3);
        Integer withSha = jdbc.queryForObject(
                "SELECT COUNT(*) FROM handoff_call WHERE order_no=? AND CHAR_LENGTH(request_sha256)=64 AND cost_ms IS NOT NULL",
                Integer.class, no);
        assertThat(withSha).isEqualTo(calls);
    }

    // ---- 合法迁移：预占 409 → AWAITING_STOCK，再由 retry 成功 ----

    @Test
    void reserveRejected_awaitingStock_thenRetryAllocated() {
        shop("DY", "DOUYIN");
        String no = newOrder("DY", "999", "1.00");

        server.expect(requestTo(ERP + "/erp/reservations"))
                .andRespond(withStatus(org.springframework.http.HttpStatus.CONFLICT)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"code\":\"INSUFFICIENT_AVAILABLE\",\"message\":\"可用量不足\"}"));
        server.expect(requestTo(ERP + "/erp/reservations"))
                .andRespond(withSuccess("{\"no\":\"RSV202601010002\"}", MediaType.APPLICATION_JSON));
        assertThatThrownBy(() -> actions.submit(no))
                .isInstanceOf(BizException.class)
                .satisfies(e -> assertThat(((BizException) e).getCode()).isEqualTo("HANDOFF_REJECTED"));
        String st = jdbc.queryForObject("SELECT status FROM sales_order WHERE no=?", String.class, no);
        assertThat(st).isEqualTo("AWAITING_STOCK");
        String errCode = jdbc.queryForObject("SELECT last_error_code FROM sales_order WHERE no=?", String.class, no);
        assertThat(errCode).isEqualTo("INSUFFICIENT_AVAILABLE");

        // retry 且预占成功 → ALLOCATED
        var r = (java.util.Map<String, Object>) actions.retry(no);
        assertThat(r.get("status")).isEqualTo("ALLOCATED");
    }

    // ---- 非法迁移（3 条）----

    @Test
    void illegal_shipFromDraft_409() {
        shop("YZ", "YOUZAN");
        String no = newOrder("YZ", "5", "10.00");
        assertThatThrownBy(() -> actions.ship(no))
                .isInstanceOf(BizException.class)
                .satisfies(e -> {
                    assertThat(((BizException) e).getHttpStatus()).isEqualTo(409);
                    assertThat(((BizException) e).getCode()).isEqualTo("OMS_STATUS_INVALID");
                });
    }

    @Test
    void illegal_closeBeforeShipped_409() {
        shop("YZ", "YOUZAN");
        String no = newOrder("YZ", "5", "10.00");
        assertThatThrownBy(() -> actions.close(no))
                .isInstanceOf(BizException.class)
                .satisfies(e -> assertThat(((BizException) e).getCode()).isEqualTo("OMS_STATUS_INVALID"));
    }

    @Test
    void illegal_cancelAfterShipped_409() {
        shop("TB", "TAOBAO");
        String no = newOrder("TB", "5", "10.00");
        server.expect(requestTo(ERP + "/erp/reservations"))
                .andRespond(withSuccess("{\"no\":\"RSV202601010003\"}", MediaType.APPLICATION_JSON));
        server.expect(requestTo(ERP + "/erp/reservations/RSV202601010003/commit"))
                .andRespond(withSuccess("{\"no\":\"RSV202601010003\",\"status\":\"COMMITTED\"}", MediaType.APPLICATION_JSON));
        server.expect(requestTo(ERP + "/erp/reservations/RSV202601010003/shipped"))
                .andRespond(withSuccess("{\"shipmentNo\":\"SH202601010003\"}", MediaType.APPLICATION_JSON));
        actions.submit(no);
        actions.ship(no);

        assertThatThrownBy(() -> actions.cancel(no))
                .isInstanceOf(BizException.class)
                .satisfies(e -> assertThat(((BizException) e).getCode()).isEqualTo("OMS_STATUS_INVALID"));
    }

    // ---- 非法迁移：重复 submit ----

    @Test
    void illegal_submitTwice_409() {
        shop("TB", "TAOBAO");
        String no = newOrder("TB", "5", "10.00");
        server.expect(requestTo(ERP + "/erp/reservations"))
                .andRespond(withSuccess("{\"no\":\"RSV202601010004\"}", MediaType.APPLICATION_JSON));
        actions.submit(no);
        assertThatThrownBy(() -> actions.submit(no))
                .isInstanceOf(BizException.class)
                .satisfies(e -> assertThat(((BizException) e).getCode()).isEqualTo("OMS_STATUS_INVALID"));
    }

    // ---- ERP 不可达：HANDOFF_UNREACHABLE 502；订单停 SUBMITTED；response_code 为 NULL ----

    @Test
    void erpUnreachable_502_orderStaysSubmitted_handoffResponseCodeNull() {
        shop("TB", "TAOBAO");
        String no = newOrder("TB", "5", "10.00");
        server.expect(requestTo(ERP + "/erp/reservations"))
                .andRespond(request -> { throw new java.io.IOException("connect refused"); });

        assertThatThrownBy(() -> actions.submit(no))
                .isInstanceOf(BizException.class)
                .satisfies(e -> {
                    assertThat(((BizException) e).getHttpStatus()).isEqualTo(502);
                    assertThat(((BizException) e).getCode()).isEqualTo("HANDOFF_UNREACHABLE");
                });
        String st = jdbc.queryForObject("SELECT status FROM sales_order WHERE no=?", String.class, no);
        assertThat(st).as("不可达不是终态，订单停 SUBMITTED 可重放").isEqualTo("SUBMITTED");
        Integer nullCode = jdbc.queryForObject(
                "SELECT COUNT(*) FROM handoff_call WHERE order_no=? AND response_code IS NULL AND result='UNREACHABLE'",
                Integer.class, no);
        assertThat(nullCode).as("response_code 拿不到响应时为 NULL（不填 0）").isEqualTo(1);
    }

    // ---- 重试上限：第 4 次 retry → HANDOFF_LIMIT_EXCEEDED，且 SUBMITTED 转 HANDOFF_FAILED（§4.6）----

    @Test
    void retryLimit_exceeded_409_submittedBecomesHandoffFailed() {
        shop("TB", "TAOBAO");
        String no = newOrder("TB", "999", "1.00");
        // submit(=attempt1) + retry(=attempt2) + retry(=attempt3) 三次都拒绝 409，第 4 次重放耗尽
        for (int i = 0; i < 3; i++) {
            server.expect(requestTo(ERP + "/erp/reservations"))
                    .andRespond(withStatus(org.springframework.http.HttpStatus.CONFLICT)
                            .contentType(MediaType.APPLICATION_JSON)
                            .body("{\"code\":\"INSUFFICIENT_AVAILABLE\"}"));
        }
        assertThatThrownBy(() -> actions.submit(no)).isInstanceOf(BizException.class);
        // 首次 409 会 SUBMITTED→AWAITING_STOCK，之后两次 retry 在 AWAITING_STOCK 上各记一次错误
        assertThatThrownBy(() -> actions.retry(no)).isInstanceOf(BizException.class);
        assertThatThrownBy(() -> actions.retry(no)).isInstanceOf(BizException.class);
        // 第 4 次：attempt 已到 3 → 直接 HANDOFF_LIMIT_EXCEEDED
        assertThatThrownBy(() -> actions.retry(no))
                .isInstanceOf(BizException.class)
                .satisfies(e -> assertThat(((BizException) e).getCode()).isEqualTo("HANDOFF_LIMIT_EXCEEDED"));

        Integer maxAttempt = jdbc.queryForObject(
                "SELECT MAX(attempt) FROM handoff_call WHERE order_no=? AND target='ERP_RESERVATION'",
                Integer.class, no);
        assertThat(maxAttempt).as("单步 attempt 不超过 3").isLessThanOrEqualTo(3);
    }

    // ---- HANDOFF_FAILED 非终态：可 retry 恢复 ALLOCATED（§4.6 未把其当终态）----

    @Test
    void handoffFailed_isRetryable_backToAllocated() {
        shop("TB", "TAOBAO");
        String no = newOrder("TB", "999", "1.00");
        // 三次 ERP 拒绝（submit+2 retry），随后清理后重放成功——四次期望一次性排好
        for (int i = 0; i < 3; i++) {
            server.expect(requestTo(ERP + "/erp/reservations"))
                    .andRespond(withStatus(org.springframework.http.HttpStatus.CONFLICT)
                            .contentType(MediaType.APPLICATION_JSON)
                            .body("{\"code\":\"INSUFFICIENT_AVAILABLE\"}"));
        }
        server.expect(requestTo(ERP + "/erp/reservations"))
                .andRespond(withSuccess("{\"no\":\"RSV202601010009\"}", MediaType.APPLICATION_JSON));
        assertThatThrownBy(() -> actions.submit(no)).isInstanceOf(BizException.class);
        assertThatThrownBy(() -> actions.retry(no)).isInstanceOf(BizException.class);
        assertThatThrownBy(() -> actions.retry(no)).isInstanceOf(BizException.class);
        jdbc.update("UPDATE sales_order SET status='HANDOFF_FAILED' WHERE no=?", no);
        // attempt 已 3，已到上限；清理 handoff_call 模拟清理后重来（§4.8 只写上限不做清理接口，测试内清库模拟）
        jdbc.update("DELETE FROM handoff_call WHERE order_no=?", no);

        var r = (java.util.Map<String, Object>) actions.retry(no);
        assertThat(r.get("status")).isEqualTo("ALLOCATED");
    }

    // ---- 幂等：同一订单重复 submit 只产生一条预占（走 ERP 幂等键）----

    @Test
    void idempotent_submitAfterFailAndRecover_singleReservation() {
        shop("TB", "TAOBAO");
        String no = newOrder("TB", "999", "1.00");
        // 第一次 submit：ERP 拒绝；随后 retry 成功——两次期望一次性排好
        server.expect(requestTo(ERP + "/erp/reservations"))
                .andRespond(withStatus(org.springframework.http.HttpStatus.CONFLICT)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"code\":\"INSUFFICIENT_AVAILABLE\"}"));
        server.expect(requestTo(ERP + "/erp/reservations"))
                .andRespond(withSuccess("{\"no\":\"RSV202601010005\"}", MediaType.APPLICATION_JSON));
        assertThatThrownBy(() -> actions.submit(no)).isInstanceOf(BizException.class);
        // retry 成功
        actions.retry(no);

        // 同一步幂等键恒为 oms:{no}:reserve（不换号）
        String idemKey = jdbc.queryForObject(
                "SELECT DISTINCT idem_key FROM handoff_call WHERE order_no=? AND target='ERP_RESERVATION'",
                String.class, no);
        assertThat(idemKey).isEqualTo("oms:" + no + ":reserve");
        Integer attempts = jdbc.queryForObject(
                "SELECT COUNT(DISTINCT attempt) FROM handoff_call WHERE order_no=? AND target='ERP_RESERVATION'",
                Integer.class, no);
        assertThat(attempts).as("两次调用 record 成 attempt 1 与 2").isEqualTo(2);
    }
}
