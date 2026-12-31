package com.stocktruth.erp.inventory;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import com.stocktruth.erp.common.DocNoGenerator;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class TestDocNoUniqueUnderConcurrency {

    @Autowired DocNoGenerator docNo;
    @Autowired JdbcTemplate jdbc;

    @Test
    void hundredThreadsNoDuplicate() throws Exception {
        jdbc.execute("DELETE FROM doc_seq");
        int n = 100;
        ExecutorService pool = Executors.newFixedThreadPool(32);
        ConcurrentLinkedQueue<String> nos = new ConcurrentLinkedQueue<>();
        ConcurrentLinkedQueue<Throwable> errors = new ConcurrentLinkedQueue<>();
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(n);
        for (int i = 0; i < n; i++) {
            pool.submit(() -> {
                try {
                    start.await();
                    nos.add(docNo.next("ST"));
                } catch (Throwable t) {
                    errors.add(t);
                } finally {
                    done.countDown();
                }
            });
        }
        start.countDown();
        done.await(30, TimeUnit.SECONDS);
        pool.shutdownNow();

        assertThat(errors).as("并发取号不应抛异常: " + errors).isEmpty();
        List<String> list = nos.stream().toList();
        assertThat(list).hasSize(n);
        assertThat(list.stream().distinct().count()).as("单号必须唯一").isEqualTo(n);
    }
}
