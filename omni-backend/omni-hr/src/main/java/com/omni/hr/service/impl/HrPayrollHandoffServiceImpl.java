package com.omni.hr.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.workflow.ApprovedPayrollNet;
import com.omni.common.core.result.R;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.hr.client.FinancePayrollClient;
import com.omni.hr.dto.HrDtos;
import com.omni.hr.entity.HrPayrollBatch;
import com.omni.hr.entity.HrPayrollHandoff;
import com.omni.hr.mapper.HrPayrollBatchMapper;
import com.omni.hr.mapper.HrPayrollHandoffMapper;
import com.omni.hr.service.HrPayrollHandoffService;
import feign.FeignException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;

/** 短事务持久化交接意图及结果，使用原动作核实不确定的财务回执。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class HrPayrollHandoffServiceImpl implements HrPayrollHandoffService {

    private static final String APPROVED = "APPROVED";
    private static final String HANDED_OFF = "HANDED_OFF";
    private static final String PENDING = "PENDING";
    private static final String POSTED = "POSTED";

    private final HrPayrollBatchMapper batchMapper;
    private final HrPayrollHandoffMapper handoffMapper;
    private final FinancePayrollClient financeClient;
    private final PlatformTransactionManager transactionManager;
    private final ObjectMapper objectMapper;

    /** {@inheritDoc} */
    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public HrDtos.PayrollHandoffView handoff(ServiceRequestIdentity identity, Long batchId, String actionId) {
        Attempt attempt = transact(() -> prepare(identity, batchId, actionId));
        if (POSTED.equals(attempt.handoff().getStatus())) {
            return view(attempt.handoff());
        }
        R<FinancePayrollClient.VoucherResult> response;
        try {
            response = financeClient.handoff(identity.tenantId(), identity.tenantId(), attempt.body());
        } catch (FeignException failure) {
            return recordFailure(identity, attempt, Failure.fromCode(failure.status()));
        }
        if (response == null) {
            return recordFailure(identity, attempt, Failure.UNKNOWN);
        }
        if (response.getCode() != 200) {
            return recordFailure(identity, attempt, Failure.fromCode(response.getCode()));
        }
        var result = response.getData();
        if (result == null || result.getId() == null || result.getId() <= 0 || !POSTED.equals(result.getStatus())) {
            return recordFailure(identity, attempt, Failure.UNKNOWN);
        }
        return view(transact(() -> saveOutcome(identity, attempt.handoff(), result.getId(), null)));
    }

    /** {@inheritDoc} */
    @Override
    public HrDtos.PayrollPaymentStatus paymentStatus(ServiceRequestIdentity identity, Long batchId) {
        HrPayrollBatch batch = batchMapper.selectOne(new LambdaQueryWrapper<HrPayrollBatch>()
                .eq(HrPayrollBatch::getTenantId, identity.tenantId()).eq(HrPayrollBatch::getId, batchId));
        if (batch == null) {
            throw new BusinessException(404, "工资批次不存在");
        }
        if (!HANDED_OFF.equals(batch.getStatus()) || batch.getHandoffActionId() == null) {
            throw new BusinessException(409, "工资批次尚在交接");
        }
        try {
            R<HrDtos.PayrollPaymentStatus> response = financeClient.paymentStatus(identity.tenantId(), identity.tenantId(),
                    batch.getBatchKey(), batch.getHandoffActionId());
            HrDtos.PayrollPaymentStatus status = response == null ? null : response.getData();
            if (response == null || response.getCode() != 200 || status == null || !batch.getBatchKey().equals(status.batchKey())
                    || !Objects.equals(batch.getVoucherId(), status.accrualVoucherId())) {
                throw new BusinessException(503, "暂不能核实原工资批次的财务付款状态");
            }
            return status;
        } catch (FeignException exception) {
            throw new BusinessException(503, "暂不能核实原工资批次的财务付款状态");
        }
    }

    private Attempt prepare(ServiceRequestIdentity identity, Long batchId, String actionId) {
        HrPayrollBatch batch = lockBatch(identity.tenantId(), batchId);
        HrPayrollHandoff handoff = findHandoff(batch);
        if (handoff != null) {
            verifyHandoff(batch, handoff, actionId);
            return new Attempt(handoff, body(batch, actionId));
        }
        if (!APPROVED.equals(batch.getStatus()) || batch.getHandoffActionId() != null || batch.getVoucherId() != null) {
            throw new BusinessException(409, "工资批次未批准或已有交接引用，请核对状态");
        }
        handoff = new HrPayrollHandoff();
        handoff.setTenantId(batch.getTenantId());
        handoff.setBatchId(batch.getId());
        handoff.setHandoffActionId(actionId);
        handoff.setRequestSha256(fingerprint(batch, actionId));
        handoff.setTotalAmount(batch.getTotalAmount());
        handoff.setStatus(PENDING);
        handoff.setVersion(0);
        handoff.setDeleted(0);
        handoff.setCreateBy(identity.username());
        handoff.setUpdateBy(identity.username());
        try {
            handoffMapper.insert(handoff);
        } catch (DuplicateKeyException conflict) {
            throw new BusinessException(409, "交接动作已绑定其他工资批次");
        }
        batch.setHandoffActionId(actionId);
        batch.setUpdateBy(identity.username());
        if (batchMapper.updateById(batch) != 1) {
            throw new BusinessException(409, "工资批次已变化，请核对原交接");
        }
        return new Attempt(handoff, body(batch, actionId));
    }

    private HrPayrollBatch lockBatch(Long tenantId, Long batchId) {
        HrPayrollBatch batch = batchMapper.lock(tenantId, batchId);
        if (batch == null) {
            throw new BusinessException(404, "工资批次不存在");
        }
        return batch;
    }

    private HrPayrollHandoff findHandoff(HrPayrollBatch batch) {
        return handoffMapper.selectOne(new LambdaQueryWrapper<HrPayrollHandoff>()
                .eq(HrPayrollHandoff::getTenantId, batch.getTenantId())
                .eq(HrPayrollHandoff::getBatchId, batch.getId()));
    }

    private void verifyHandoff(HrPayrollBatch batch, HrPayrollHandoff handoff, String actionId) {
        if (handoff == null || !actionId.equals(handoff.getHandoffActionId())
                || !actionId.equals(batch.getHandoffActionId())
                || batch.getTotalAmount().compareTo(handoff.getTotalAmount()) != 0) {
            throw new BusinessException(409, "交接动作或批次与原记录不一致");
        }
        boolean posted = POSTED.equals(handoff.getStatus()) && HANDED_OFF.equals(batch.getStatus())
                && handoff.getVoucherId() != null && handoff.getVoucherId().equals(batch.getVoucherId());
        boolean pending = PENDING.equals(handoff.getStatus()) && APPROVED.equals(batch.getStatus())
                && handoff.getVoucherId() == null && batch.getVoucherId() == null;
        String savedHash = handoff.getRequestSha256();
        if ((!posted && !pending)
                || (savedHash == null ? !posted : !savedHash.equals(fingerprint(batch, actionId)))) {
            throw new BusinessException(409, "工资交接快照或财务回执不一致，请核对原记录");
        }
    }

    private String fingerprint(HrPayrollBatch batch, String actionId) {
        try {
            List<String> fields = new ArrayList<>(List.of(batch.getTenantId().toString(),
                    batch.getId().toString(), batch.getBatchKey(), actionId, batch.getLegalEntityCode(),
                    batch.getPeriod(), batch.getCurrencyCode(), batch.getTotalAmount().toPlainString(),
                    batch.getContentSha256()));
            if (batch.getApprovedNetAmount() != null) {
                fields.add(batch.getApprovedNetAmount().toPlainString());
                fields.add(batch.getApprovalRef());
            }
            String original = objectMapper.writeValueAsString(fields);
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(original.getBytes(StandardCharsets.UTF_8)));
        } catch (JsonProcessingException | NoSuchAlgorithmException exception) {
            throw new IllegalStateException("无法保留工资交接快照", exception);
        }
    }

    private HrDtos.PayrollHandoffView recordFailure(ServiceRequestIdentity identity, Attempt attempt, Failure failure) {
        HrPayrollHandoff saved = transact(() -> saveOutcome(identity, attempt.handoff(), null, failure.message));
        if (POSTED.equals(saved.getStatus())) {
            return view(saved);
        }
        log.warn("工资交接仍待财务确认: tenantId={}, batchId={}, handoffId={}, reason={}",
                identity.tenantId(), saved.getBatchId(), saved.getId(), failure.name());
        throw new BusinessException(503, failure.message);
    }

    private HrPayrollHandoff saveOutcome(ServiceRequestIdentity identity, HrPayrollHandoff expected,
                                          Long voucherId, String failureMessage) {
        Long tenantId = identity.tenantId();
        HrPayrollBatch batch = lockBatch(tenantId, expected.getBatchId());
        HrPayrollHandoff handoff = findHandoff(batch);
        verifyHandoff(batch, handoff, expected.getHandoffActionId());
        if (!expected.getId().equals(handoff.getId())
                || !Objects.equals(expected.getRequestSha256(), handoff.getRequestSha256())) {
            throw new BusinessException(409, "原交接引用已变化，请核对财务凭证");
        }
        if (POSTED.equals(handoff.getStatus())) {
            if (voucherId != null && !voucherId.equals(handoff.getVoucherId())) {
                throw new BusinessException(409, "同一交接动作返回了不同凭证，请核对");
            }
            return handoff;
        }
        String status = voucherId == null ? PENDING : POSTED;
        LocalDateTime now = LocalDateTime.now();
        int saved = handoffMapper.update(null, new LambdaUpdateWrapper<HrPayrollHandoff>()
                .eq(HrPayrollHandoff::getTenantId, tenantId).eq(HrPayrollHandoff::getId, handoff.getId())
                .eq(HrPayrollHandoff::getStatus, PENDING).isNull(HrPayrollHandoff::getVoucherId)
                .set(HrPayrollHandoff::getStatus, status).set(HrPayrollHandoff::getVoucherId, voucherId)
                .set(HrPayrollHandoff::getFailureMessage, failureMessage)
                .set(HrPayrollHandoff::getUpdateBy, identity.username()).set(HrPayrollHandoff::getUpdateTime, now)
                .setSql("version = version + 1"));
        int batchSaved = batchMapper.update(null, new LambdaUpdateWrapper<HrPayrollBatch>()
                .eq(HrPayrollBatch::getTenantId, tenantId).eq(HrPayrollBatch::getId, batch.getId())
                .eq(HrPayrollBatch::getStatus, APPROVED)
                .eq(HrPayrollBatch::getHandoffActionId, handoff.getHandoffActionId())
                .set(HrPayrollBatch::getStatus, voucherId == null ? APPROVED : HANDED_OFF)
                .set(HrPayrollBatch::getVoucherId, voucherId).set(HrPayrollBatch::getFailureMessage, failureMessage)
                .set(HrPayrollBatch::getUpdateBy, identity.username()).set(HrPayrollBatch::getUpdateTime, now)
                .setSql("version = version + 1"));
        if (saved != 1 || batchSaved != 1) {
            throw new BusinessException(409, "本地交接状态已变化，请按原动作核对财务回执");
        }
        handoff.setStatus(status);
        handoff.setVoucherId(voucherId);
        handoff.setFailureMessage(failureMessage);
        return handoff;
    }

    private FinancePayrollClient.PayrollHandoffBody body(HrPayrollBatch batch, String actionId) {
        var body = new FinancePayrollClient.PayrollHandoffBody();
        body.setTenantId(batch.getTenantId());
        body.setLegalEntityCode(batch.getLegalEntityCode());
        body.setBatchKey(batch.getBatchKey());
        body.setHandoffActionId(actionId);
        body.setPeriod(batch.getPeriod());
        body.setCurrencyCode(batch.getCurrencyCode());
        body.setTotalAmount(batch.getTotalAmount());
        if (batch.getApprovedNetAmount() != null) {
            body.setApprovedNet(new ApprovedPayrollNet(batch.getApprovedNetAmount().toPlainString(),
                    batch.getApprovalRef(), batch.getContentSha256()));
        }
        return body;
    }

    private HrDtos.PayrollHandoffView view(HrPayrollHandoff row) {
        var view = new HrDtos.PayrollHandoffView();
        view.setId(row.getId());
        view.setBatchId(row.getBatchId());
        view.setHandoffActionId(row.getHandoffActionId());
        view.setTotalAmount(row.getTotalAmount().toPlainString());
        view.setStatus(row.getStatus());
        view.setVoucherId(row.getVoucherId());
        view.setFailureMessage(row.getFailureMessage());
        return view;
    }

    private <T> T transact(Supplier<T> operation) {
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return transaction.execute(status -> operation.get());
    }

    private record Attempt(HrPayrollHandoff handoff, FinancePayrollClient.PayrollHandoffBody body) { }

    private enum Failure {
        LOCKED("财务期间已锁定，待核对后使用原动作恢复"),
        REJECTED("财务校验未通过，核对权限、批次或科目后使用原动作恢复"),
        UNKNOWN("财务结果待确认，可使用原动作安全重试");

        private final String message;

        Failure(String message) {
            this.message = message;
        }

        private static Failure fromCode(int code) {
            return switch (code) {
                case 423 -> LOCKED;
                case 400, 401, 403, 404, 409 -> REJECTED;
                default -> UNKNOWN;
            };
        }
    }
}
