package com.stocktruth.erp.common;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

/**
 * 单号生成：OP/ST + yyyyMMdd + 4 位序号。
 *
 * 原子性：upsert 增量与回读必须处于同一事务——doc_seq 的 (doc_type, day) 主键行锁
 * 把并发请求串行化，下一个请求只有在上一事务提交后才能拿到锁并读到递增后的值。
 * 因此 next() 标记 REQUIRED：被已有事务调用时并入该事务（行锁持至该事务提交）；
 * 独立调用时开启新事务。
 */
@Component
@RequiredArgsConstructor
public class DocNoGenerator {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyyMMdd");
    private final DocSeqMapper docSeqMapper;

    @Transactional(propagation = Propagation.REQUIRED)
    public String next(String docType) {
        String day = LocalDate.now().format(DAY);
        docSeqMapper.upsertIncrement(docType, day);
        Integer val = docSeqMapper.selectVal(docType, day);
        return docType + day + String.format("%04d", val);
    }
}
