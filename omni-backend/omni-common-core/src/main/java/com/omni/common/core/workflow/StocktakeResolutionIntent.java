package com.omni.common.core.workflow;

import com.omni.common.core.result.BusinessException;

import java.io.Serial;
import java.io.Serializable;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.List;
import java.util.regex.Pattern;

/** Finance 提交给 Workflow 的盘点差异处置快照。 */
public record StocktakeResolutionIntent(
        Long pendingId, Long firstVoucherId, String actionId, Integer pendingVersion,
        Long legalEntityId, String legalEntityCode, Long ledgerId, String currencyCode, BigDecimal amount,
        String direction, String sourceDocumentId, Long confirmerUserId, String reasonCode, String reason,
        String responsibility, String evidenceRef, LocalDate postingDate, String pendingAccountCode,
        String offsetAccountCode, String ruleVersion, String approvalRef) implements Serializable {

    @Serial private static final long serialVersionUID = 1L;

    public static final String BUSINESS_TYPE = "ERP_STOCKTAKE_RESOLUTION";
    public static final String MODEL_KEY = "erp-stocktake-resolution";
    public static final String MODEL_CATEGORY = BUSINESS_TYPE;
    public static final String APPROVER_ROLE = "ERP_STOCKTAKE_APPROVER";

    private static final Pattern ACTION = Pattern.compile("[A-Za-z0-9][A-Za-z0-9_.:-]{0,63}");
    private static final Pattern ENTITY = Pattern.compile("[A-Z0-9][A-Z0-9_-]{0,63}");
    private static final Pattern REASON = Pattern.compile("[A-Z][A-Z0-9_]{0,31}");
    private static final Pattern CURRENCY = Pattern.compile("[A-Z]{3}");

    /** 生成由待处理记录和申请动作限定的流程业务键。 */
    public String businessKey() {
        if (!positive(pendingId) || actionId == null || !ACTION.matcher(actionId).matches()) {
            throw new BusinessException(400, "盘点处置需要有效的待处理记录和申请动作");
        }
        return "STOCKTAKE:" + pendingId + ":" + actionId;
    }

    /** 核对冻结范围并生成包含原因、责任、证据及过账要素的摘要。 */
    public String checkedHash(String businessType, String businessKey) {
        if (!BUSINESS_TYPE.equals(businessType) || !businessKey().equals(businessKey)) {
            throw new BusinessException(409, "盘点处置的业务类型或业务键与申请不一致");
        }
        if (!positive(firstVoucherId) || !positive(legalEntityId) || !positive(ledgerId)
                || pendingVersion == null || pendingVersion < 0
                || legalEntityCode == null || !ENTITY.matcher(legalEntityCode).matches()
                || currencyCode == null || !CURRENCY.matcher(currencyCode).matches()
                || !validAmount(amount) || !"GAIN".equals(direction) && !"LOSS".equals(direction)
                || confirmerUserId != null && !positive(confirmerUserId)
                || reasonCode == null || !REASON.matcher(reasonCode).matches() || postingDate == null
                || !validText(sourceDocumentId, 64) || !validText(reason, 200)
                || !validText(responsibility, 200) || !validText(evidenceRef, 128)
                || !validText(pendingAccountCode, 64) || !validText(offsetAccountCode, 64)
                || pendingAccountCode.equals(offsetAccountCode)
                || !validText(ruleVersion, 64) || !validText(approvalRef, 128)) {
            throw new BusinessException(400, "盘点处置缺少有效的首证、账簿、原因责任或过账规则");
        }
        List<String> fields = List.of(businessType, businessKey, firstVoucherId.toString(), pendingVersion.toString(),
                legalEntityId.toString(), legalEntityCode, ledgerId.toString(), currencyCode,
                amount.setScale(2, RoundingMode.UNNECESSARY).toPlainString(), direction, sourceDocumentId,
                confirmerUserId == null ? "" : confirmerUserId.toString(), reasonCode, reason, responsibility,
                evidenceRef, postingDate.toString(), pendingAccountCode, offsetAccountCode, ruleVersion, approvalRef);
        StringBuilder canonical = new StringBuilder();
        fields.forEach(field -> canonical.append(field.length()).append(':').append(field));
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(canonical.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 不可用", exception);
        }
    }

    private static boolean positive(Long value) {
        return value != null && value > 0;
    }

    private static boolean validAmount(BigDecimal value) {
        return value != null && value.signum() > 0 && value.stripTrailingZeros().scale() <= 2
                && (long) value.precision() - value.scale() <= 17;
    }

    private static boolean validText(String value, int max) {
        return value != null && !value.isBlank() && value.length() <= max;
    }

    /** Workflow 从已启动的审批提取的真实处理人及快照校验依据。 */
    public record Receipt(String requestId, Long modelVersionId, Long applicantUserId,
                          Long actorUserId, String snapshotHash) implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
    }
}
