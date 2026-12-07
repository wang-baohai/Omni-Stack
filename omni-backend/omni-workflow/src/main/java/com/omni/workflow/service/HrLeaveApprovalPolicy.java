package com.omni.workflow.service;

import com.omni.common.core.internal.InternalCandidateRequest;
import com.omni.common.core.internal.InternalIdentityUserDTO;
import com.omni.common.core.internal.InternalOrgDTO;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import com.omni.common.core.workflow.HrLeaveApprovalIntent;
import com.omni.workflow.client.AuthInternalClient;
import feign.FeignException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

/** 按 HR 确认的雇佣范围和当前 Auth 岗位确定专用休假候选。 */
@Component
@RequiredArgsConstructor
public class HrLeaveApprovalPolicy {

    /** 以下流程变量只从内部休假快照写入。 */
    public static final String ORGANIZATION_VARIABLE = "hrLeaveOrganizationId";
    public static final String EMPLOYEE_VARIABLE = "hrLeaveEmployeeUserId";
    public static final String MANAGER_VARIABLE = "hrLeaveManagerUserId";

    private final AuthInternalClient auth;

    /** 主管合格时由其办理。主管缺位、回避或已失去授权时查本组织 HR。 */
    public List<Long> eligibleApprovers(Long tenantId, Long applicantId, Long organizationId,
                                        Long employeeUserId, Long managerUserId) {
        if (tenantId == null || tenantId <= 0 || applicantId == null || applicantId <= 0
                || organizationId == null || organizationId <= 0) {
            throw new BusinessException(409, "休假审批缺少可信申请人或雇佣组织");
        }
        if (independent(managerUserId, applicantId, employeeUserId)
                && scopedUsers(tenantId, organizationId, HrLeaveApprovalIntent.MANAGER_ROLE).stream()
                .anyMatch(user -> managerUserId.equals(user.getUserId()))
                && activeInRole(tenantId, organizationId, managerUserId, HrLeaveApprovalIntent.MANAGER_ROLE)) {
            return List.of(managerUserId);
        }
        return scopedUsers(tenantId, organizationId, HrLeaveApprovalIntent.HR_ROLE).stream()
                .map(InternalIdentityUserDTO::getUserId)
                .filter(userId -> independent(userId, applicantId, employeeUserId))
                .distinct()
                .filter(userId -> activeInRole(tenantId, organizationId, userId, HrLeaveApprovalIntent.HR_ROLE))
                .toList();
    }

    private boolean independent(Long userId, Long applicantId, Long employeeUserId) {
        return userId != null && userId > 0 && !userId.equals(applicantId) && !userId.equals(employeeUserId);
    }

    private List<InternalIdentityUserDTO> scopedUsers(Long tenantId, Long organizationId, String role) {
        InternalCandidateRequest request = new InternalCandidateRequest();
        request.setTenantId(tenantId);
        request.setUnitId(organizationId);
        request.setScopeMode("SAME_UNIT");
        request.setRoleCode(role);
        try {
            R<List<InternalIdentityUserDTO>> result = auth.candidates(request);
            if (result == null || result.getCode() != 200 || result.getData() == null) {
                throw unavailable();
            }
            return result.getData().stream().filter(user -> organizationId.equals(user.getUnitId())).toList();
        } catch (FeignException exception) {
            throw unavailable();
        }
    }

    private boolean activeInRole(Long tenantId, Long organizationId, Long userId, String role) {
        try {
            R<InternalOrgDTO> primary = auth.primaryOrg(userId, tenantId);
            if (primary == null || primary.getCode() != 200) {
                throw unavailable();
            }
            InternalOrgDTO unit = primary.getData();
            if (unit == null || !organizationId.equals(unit.getId()) || !tenantId.equals(unit.getTenantId())
                    || !Integer.valueOf(1).equals(unit.getStatus())) {
                return false;
            }
            R<List<String>> roles = auth.userRoles(userId, tenantId);
            if (roles == null || roles.getCode() != 200 || roles.getData() == null) {
                throw unavailable();
            }
            return roles.getData().contains(role);
        } catch (FeignException exception) {
            throw unavailable();
        }
    }

    private BusinessException unavailable() {
        return new BusinessException(503, "休假审批岗位或组织暂时无法核实");
    }
}
