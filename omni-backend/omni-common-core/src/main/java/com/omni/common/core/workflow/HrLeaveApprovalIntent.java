package com.omni.common.core.workflow;

import com.omni.common.core.result.BusinessException;

import java.io.Serial;
import java.io.Serializable;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Objects;

/** HR 固定休假流程的最小归属和审批候选快照。 */
public record HrLeaveApprovalIntent(Long organizationId, Long employeeUserId, Long managerUserId,
                                    String legalEntityCode) implements Serializable {

    @Serial private static final long serialVersionUID = 1L;

    public static final String BUSINESS_TYPE = "HR_LEAVE";
    public static final String MODEL_KEY = "erp-hr-leave-approval";
    public static final String MODEL_CATEGORY = "ERP_HR_LEAVE";
    public static final String MANAGER_ROLE = "ERP_LEAVE_MANAGER";
    public static final String HR_ROLE = "ERP_LEAVE_HR";

    /** 核对当前业务主键和 HR 提交的归属，产生稳定摘要。 */
    public String checkedHash(String businessType, String businessKey) {
        if (!BUSINESS_TYPE.equals(businessType) || businessKey == null || !businessKey.matches("[1-9][0-9]{0,18}")
                || organizationId == null || organizationId <= 0 || employeeUserId != null && employeeUserId <= 0
                || managerUserId != null && managerUserId <= 0 || legalEntityCode == null
                || legalEntityCode.isBlank() || legalEntityCode.length() > 64) {
            throw new BusinessException(400, "休假审批来源或归属不完整");
        }
        String canonical = String.join("\n", businessType, businessKey, organizationId.toString(),
                Objects.toString(employeeUserId, ""), Objects.toString(managerUserId, ""), legalEntityCode);
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("无法计算休假审批快照摘要", exception);
        }
    }

    /** 从已启动的流程记录及可信操作人生成的完成回执。 */
    public record Receipt(String requestId, Long modelVersionId, Long applicantUserId,
                          Long actorUserId, String snapshotHash) implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
    }
}
