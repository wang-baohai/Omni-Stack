package com.omni.inventory.job;

import com.omni.common.job.SystemJobMeta;
import com.omni.common.job.XxlJobAdminClient;
import com.omni.common.job.XxlJobProperties;
import com.omni.common.service.observability.InboxMetrics;
import com.omni.inventory.mapper.InvInboxEventMapper;
import com.omni.inventory.service.InventoryReceiptService;
import com.omni.inventory.service.InventoryReceiptService.ReceiptResult;
import com.xxl.job.core.handler.annotation.XxlJob;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** 接续先于待检收货到达的质检事件。 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WarehouseReceiptRetryJob {

    private static final String HANDLER = "warehouseReceiptRetryHandler";
    private static final String NAME = "仓储质检接续";
    private static final String CRON = "0/10 * * * * ?";
    private final InvInboxEventMapper inboxMapper;
    private final InventoryReceiptService receiptService;
    private final XxlJobProperties jobProperties;

    /** 服务就绪后在已有执行器组中启用接续任务，保留已配置的调度参数。 */
    @EventListener(ApplicationReadyEvent.class)
    public void registerWhenReady() {
        if (jobProperties.getExecutor().isEnabled()) {
            Thread.ofVirtual().name("inventory-receipt-retry-registrar").start(this::registerWithRetry);
        }
    }

    private void registerWithRetry() {
        var admin = jobProperties.getAdmin();
        var client = new XxlJobAdminClient(admin.getAddresses(), admin.getUsername(), admin.getPassword());
        String executor = jobProperties.getExecutor().getAppname();
        Integer jobToStart = null;
        for (int attempt = 1; attempt <= 12; attempt++) {
            try {
                if (jobToStart == null) {
                    int groupId = client.getJobGroupId(executor);
                    if (groupId < 0) {
                        throw new IllegalStateException("等待 Inventory 执行器组注册");
                    }
                    var existing = client.pageList(groupId, HANDLER).stream()
                            .filter(row -> HANDLER.equals(row.get("executorHandler")))
                            .findFirst().orElse(null);
                    if (existing != null && "1".equals(String.valueOf(existing.get("triggerStatus")))) {
                        return;
                    }
                    String jobId = existing == null
                            ? client.addJob(groupId, NAME, CRON, "FIRST", HANDLER, null)
                            : String.valueOf(existing.get("id"));
                    jobToStart = Integer.parseInt(jobId);
                }
                client.startJob(jobToStart);
                log.info("仓储质检接续任务已启用，任务={}", jobToStart);
                return;
            } catch (RuntimeException exception) {
                log.warn("仓储质检接续任务注册暂未完成，次数={}，异常类型={}",
                        attempt, exception.getClass().getSimpleName());
                if (attempt < 12) {
                    try {
                        Thread.sleep(10_000);
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        return;
                    }
                }
            }
        }
        log.error("仓储质检接续任务注册失败，请核对 Inventory 执行器及 XXL-JOB 管理服务");
    }

    /** 批量接续到期收件，每一笔在自己的库存事务中处理。 */
    @XxlJob(HANDLER)
    @SystemJobMeta(name = NAME, description = "接续等待原收货的放行或拒收事件", defaultCron = CRON)
    public void retryReceipts() {
        for (var inbox : inboxMapper.dueQualityReceipts()) {
            try {
                ReceiptResult result = receiptService.retryQualityReceipt(inbox.getTenantId(), inbox.getId());
                if (result == ReceiptResult.PROCESSED) {
                    InboxMetrics.record("inventory-warehouse-receipt", "recovered");
                    log.info("仓储质检接续已完成，租户={}，收件={}", inbox.getTenantId(), inbox.getId());
                } else if (result == ReceiptResult.FAILED) {
                    InboxMetrics.record("inventory-warehouse-receipt", "failed");
                }
            } catch (RuntimeException exception) {
                inboxMapper.postponeQualityReceipt(inbox.getTenantId(), inbox.getId());
                InboxMetrics.record("inventory-warehouse-receipt", "retry");
                log.warn("仓储质检接续稍后重试，租户={}，收件={}，异常类型={}",
                        inbox.getTenantId(), inbox.getId(), exception.getClass().getSimpleName());
            }
        }
    }
}
