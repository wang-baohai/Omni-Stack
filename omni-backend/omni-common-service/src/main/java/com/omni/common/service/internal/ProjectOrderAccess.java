package com.omni.common.service.internal;

import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import com.omni.common.service.identity.ServiceRequestIdentity;
import feign.FeignException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.util.StringUtils;

import java.time.YearMonth;

/** 在保存新的单据行归属前核对项目法人、状态与用户范围。 */
public class ProjectOrderAccess {

    private final ProjectOrderClient client;
    private final String assertionSecret;

    /** 使用项目服务和既有内部委托信任域。 */
    public ProjectOrderAccess(ProjectOrderClient client,
                              @Value("${omni.gateway.assertion-secret:}") String assertionSecret) {
        this.client = client;
        this.assertionSecret = assertionSecret;
    }

    /** 校验非空项目选择，普通单据行无远程依赖。 */
    public void require(ServiceRequestIdentity actor, String legalEntityCode, Long projectId) {
        if (projectId == null) {
            return;
        }
        String period = YearMonth.now().toString();
        String delegation = ProjectProfitDelegation.issue(assertionSecret,
                ProjectProfitDelegation.Audience.PROJECT_ORDER, actor, projectId, period);
        R<ProjectOrderClient.Scope> response;
        try {
            response = client.orderAccess(actor.tenantId(), actor.tenantId(), projectId, period, delegation);
        } catch (FeignException exception) {
            throw accessFailure(exception.status());
        }
        if (response == null || response.getCode() != 200) {
            throw accessFailure(response == null ? 503 : response.getCode());
        }
        ProjectOrderClient.Scope scope = response.getData();
        if (scope == null || !actor.tenantId().equals(scope.tenantId()) || !projectId.equals(scope.projectId())
                || !StringUtils.hasText(scope.legalEntityCode()) || !StringUtils.hasText(scope.status())) {
            throw accessFailure(503);
        }
        if (!scope.legalEntityCode().equals(legalEntityCode)) {
            throw new BusinessException(403, "项目不属于单据法人");
        }
        if (!"ACTIVE".equals(scope.status())) {
            throw new BusinessException(409, "项目当前状态不允许关联新单据行");
        }
    }

    private BusinessException accessFailure(int code) {
        if (code == 403 || code == 404) {
            return new BusinessException(403, "当前用户无权为该项目关联单据行");
        }
        return new BusinessException(503, "项目归属暂时无法核实，请保留单据内容后重试");
    }
}
