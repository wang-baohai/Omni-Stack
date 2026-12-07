package com.omni.common.core.workflow;

import com.omni.common.core.result.BusinessException;

import java.io.Serial;
import java.io.Serializable;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Set;
import java.util.regex.Pattern;

/** Finance 提交给 Workflow 的不可变付款审批快照。 */
public record PaymentApprovalIntent(
        String documentType, Long documentId, String actionId, Integer documentVersion,
        Long legalEntityId, String legalEntityCode, Long ledgerId, String currencyCode,
        BigDecimal amount) implements Serializable {

    @Serial private static final long serialVersionUID = 1L;

    /** 付款审批使用的唯一模型标识。 */
    public static final String MODEL_KEY = "erp-payment-approval";
    /** 付款审批的固定模型分类。 */
    public static final String MODEL_CATEGORY = "ERP_PAYMENT";
    /** 付款审批的受控角色。 */
    public static final String APPROVER_ROLE = "ERP_PAYMENT_APPROVER";
    /** 供应商付款业务类型。 */
    public static final String SUPPLIER = "ERP_SUPPLIER_PAYMENT";
    /** 项目借支及报销付款业务类型。 */
    public static final String PROJECT = "ERP_PROJECT_PAYMENT";
    /** 薪资付款业务类型。 */
    public static final String PAYROLL = "ERP_PAYROLL_PAYMENT";

    private static final Set<String> TYPES = Set.of(SUPPLIER, PROJECT, PAYROLL);
    private static final Pattern ACTION = Pattern.compile("[A-Za-z0-9][A-Za-z0-9_.:-]{0,127}");
    private static final Pattern ENTITY = Pattern.compile("[A-Z0-9][A-Z0-9_-]{0,63}");
    private static final Pattern CURRENCY = Pattern.compile("[A-Z]{3}");

    /**
     * 确认发起请求使用快照定义的业务类型与主键，并返回规范化数据的 SHA-256。
     *
     * @param businessType 请求业务类型
     * @param businessKey 请求业务主键
     * @return 与付款文档版本及金额绑定的摘要
     */
    public String checkedHash(String businessType, String businessKey) {
        String sourceType = switch (documentType == null ? "" : documentType) {
            case "SUPPLIER_PAYMENT" -> SUPPLIER;
            case "PROJECT_ADVANCE", "PROJECT_REIMBURSEMENT" -> PROJECT;
            case "PAYROLL_BATCH" -> PAYROLL;
            default -> throw new BusinessException(400, "不支持的付款审批单据类型");
        };
        if (!sourceType.equals(businessType) || !businessKey().equals(businessKey)) {
            throw new BusinessException(409, "付款审批业务类型或业务键与申请快照不一致");
        }
        if (!positive(legalEntityId) || !positive(ledgerId) || documentVersion == null || documentVersion < 0
                || legalEntityCode == null || !ENTITY.matcher(legalEntityCode).matches()
                || currencyCode == null || !CURRENCY.matcher(currencyCode).matches()
                || amount == null || amount.signum() <= 0
                || (long) amount.precision() - amount.scale() > 17 || amount.stripTrailingZeros().scale() > 2) {
            throw new BusinessException(400, "付款审批需要明确的法人、账簿、单据版本和有效金额");
        }
        String canonical = String.join("\n", sourceType, businessKey, documentVersion.toString(),
                legalEntityId.toString(), legalEntityCode, ledgerId.toString(), currencyCode,
                amount.setScale(2, RoundingMode.UNNECESSARY).toPlainString());
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 不可用", exception);
        }
    }

    /**
     * 返回按付款种类、源单和申请动作定位的稳定业务键。
     *
     * @return 流程业务主键
     */
    public String businessKey() {
        if (!positive(documentId) || actionId == null || !ACTION.matcher(actionId).matches()) {
            throw new BusinessException(400, "付款审批的源单 ID 或申请动作无效");
        }
        return documentType + ":" + documentId + ":" + actionId;
    }

    /**
     * 判断工作流业务类型是否属于固定付款模型。
     *
     * @param businessType 工作流业务类型
     * @return 是否为付款审批
     */
    public static boolean isPayment(String businessType) {
        return businessType != null && TYPES.contains(businessType);
    }

    private static boolean positive(Long value) {
        return value != null && value > 0;
    }

    /** 完成事件中的付款审批身份与快照校验依据。 */
    public record Receipt(String requestId, Long modelVersionId, Long applicantUserId,
                          Long actorUserId, String snapshotHash) implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
    }
}
