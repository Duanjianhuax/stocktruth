package com.stocktruth.erp.inventory;

import com.stocktruth.erp.common.BizException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * 写接口幂等：同一 X-Idem-Key 串行执行，首次结果缓存，重复提交直接回放首次结果。
 *
 * 约束说明：DDL 定死、未提供幂等键表，故此处用进程内缓存 + 按 key 串行化实现。
 * 同一进程内的重复提交 / 并发同 key 提交均只执行一次业务。
 * 跨进程重启后缓存失效——此时靠 inventory 唯一键（INVENTORY_ALREADY_EXISTS）与
 * inventory_ledger 的 uk_ledger_biz 兜底，保证绝不重复记账（会返回 409，不会二次入账）。
 */
@Slf4j
@Component
public class IdempotencyService {

    private final Map<String, Object> locks = new ConcurrentHashMap<>();
    private final Map<String, Object> cache = new ConcurrentHashMap<>();

    @SuppressWarnings("unchecked")
    public <T> T once(String key, Supplier<T> work) {
        if (key == null || key.isBlank()) {
            throw new BizException("IDEM_KEY_REQUIRED", 400, "缺少 X-Idem-Key 头");
        }
        Object lock = locks.computeIfAbsent(key, k -> new Object());
        synchronized (lock) {
            Object hit = cache.get(key);
            if (hit != null) {
                log.info("idem replay key={}", key);
                return (T) hit;
            }
            T result = work.get();
            cache.put(key, result);
            return result;
        }
    }
}
