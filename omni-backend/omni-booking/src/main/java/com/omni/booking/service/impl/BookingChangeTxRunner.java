package com.omni.booking.service.impl;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.function.Supplier;

/**
 * 订舱变更事务边界执行器，确保变更申请单落库事务提交后再触发外部工作流启动。
 *
 * @author Omni-Stack Team
 */
@Component
public class BookingChangeTxRunner {

    /** 在独立事务边界内执行持久化逻辑并提交 */
    @Transactional(rollbackFor = Exception.class)
    public <T> T runInTx(Supplier<T> action) {
        return action.get();
    }
}
