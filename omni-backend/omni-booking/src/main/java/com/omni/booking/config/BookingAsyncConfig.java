package com.omni.booking.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.Executor;
import java.util.concurrent.ThreadPoolExecutor;

/**
 * 订舱批复聚合查询有界线程池配置。
 *
 * @author Omni-Stack Team
 */
@Configuration
public class BookingAsyncConfig {

    /** 批舱并发装填专属线程池 Bean 名称。 */
    public static final String BOOKING_APPROVE_EXECUTOR = "bookingApproveExecutor";

    /**
     * 创建有界线程池，避免无界队列风险并支持优雅关闭。
     *
     * @return 批舱专用执行器
     */
    @Bean(name = BOOKING_APPROVE_EXECUTOR)
    public Executor bookingApproveExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(8);
        executor.setMaxPoolSize(16);
        executor.setQueueCapacity(200);
        executor.setKeepAliveSeconds(60);
        executor.setThreadNamePrefix("booking-approve-");
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(15);
        executor.initialize();
        return executor;
    }
}
