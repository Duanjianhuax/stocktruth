package com.stocktruth.erp.reservation;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * TTL 清扫任务：每 60s 扫一批到期未提交（CREATED）的预占，就地置 EXPIRED 并解锁。
 * 只扫 CREATED（COMMITTED 永不因 TTL 过期）；单批 200 条，不调线程池、不做分布式调度。
 * 与 get/commit 的懒过期构成双保险：脏的「刚过期但还没被扫到」的单不会漏，commit 前也会被懒过期拦住。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ReservationCleaner {

    private static final int BATCH = 200;

    private final ReservationService reservationService;

    @Scheduled(fixedDelay = 60_000)
    public void sweep() {
        try {
            int n = reservationService.expireDue(LocalDateTime.now(), BATCH);
            if (n > 0) log.info("reservation TTL sweep expired {} reservation(s)", n);
        } catch (Exception e) {
            log.warn("reservation TTL sweep failed", e);
        }
    }
}
