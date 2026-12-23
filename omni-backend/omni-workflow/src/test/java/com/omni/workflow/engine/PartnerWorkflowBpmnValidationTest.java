package com.omni.workflow.engine;

import com.omni.workflow.dto.ValidateResult;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 客商两阶段准入与敏感变更 BPMN 种子校验测试。
 */
class PartnerWorkflowBpmnValidationTest {

    private final BpmnXmlValidator validator = new BpmnXmlValidator();
    private final String seedSql = readSql("workflow-partner-credit-v2.sql");
    private final String legacySeedSql = readSql("workflow-partner-approval.sql");

    /** 客商准入两阶段 v2 模型合法、含驳回网关与 completionCondition 且使用专职角色。 */
    @Test
    void partnerOnboardingTwoStageShouldPassBpmnValidation() {
        String xml = extractXml(seedSql, "partner_onboarding_two_stage");

        ValidateResult result = validator.validate(xml, "partner_onboarding_two_stage");

        assertThat(result.isValid())
                .as("校验错误: %s", result.getErrors())
                .isTrue();
        assertThat(xml)
                .contains("qualification-result")
                .contains("finance-result")
                .contains("id=\"rejected\"")
                .contains("completionCondition")
                .contains("PARTNER_QUALIFICATION_APPROVER")
                .contains("PARTNER_FINANCE_APPROVER")
                .contains("partnerApprovalMode")
                .doesNotContain("PROCUREMENT_MANAGER");
    }

    /** 客商敏感变更审批 v2 模型合法且使用专职角色。 */
    @Test
    void partnerChangeApprovalShouldPassBpmnValidation() {
        String xml = extractXml(seedSql, "partner_change_approval");

        ValidateResult result = validator.validate(xml, "partner_change_approval");

        assertThat(result.isValid())
                .as("校验错误: %s", result.getErrors())
                .isTrue();
        assertThat(xml)
                .contains("completionCondition")
                .contains("PARTNER_QUALIFICATION_APPROVER")
                .doesNotContain("PROCUREMENT_MANAGER");
    }

    /** 信控临时额度审批 v2 模型合法且使用专职角色。 */
    @Test
    void creditTempLimitApprovalShouldPassBpmnValidation() {
        String xml = extractXml(seedSql, "credit_temp_limit_approval");

        ValidateResult result = validator.validate(xml, "credit_temp_limit_approval");

        assertThat(result.isValid())
                .as("校验错误: %s", result.getErrors())
                .isTrue();
        assertThat(xml)
                .contains("completionCondition")
                .contains("CREDIT_LIMIT_APPROVER")
                .doesNotContain("PROCUREMENT_MANAGER");
    }

    /** 两套初始模型均在种子 SQL 中声明 model_key 与 category。 */
    @Test
    void seedSqlDeclaresBothPartnerModelsAndCategories() {
        assertThat(legacySeedSql).contains("'partner_onboarding_two_stage'");
        assertThat(legacySeedSql).contains("'partner_onboarding'");
        assertThat(legacySeedSql).contains("'partner_change_approval'");
        assertThat(legacySeedSql).contains("'partner_change'");
    }

    private static String readSql(String fileName) {
        Path path = Path.of("..", "..", "scripts", "sql", "seed", fileName);
        try {
            return Files.readString(path, StandardCharsets.UTF_8);
        } catch (Exception exception) {
            throw new IllegalStateException("读取客商审批模型种子 SQL 失败: " + path.toAbsolutePath(), exception);
        }
    }

    private String extractXml(String sql, String modelKey) {
        int from = 0;
        String marker = "<?xml";
        while ((from = sql.indexOf(marker, from)) >= 0) {
            int to = sql.indexOf("</definitions>", from);
            if (to < 0) {
                throw new IllegalStateException("种子 SQL 中 BPMN XML 缺少结束标签");
            }
            String xml = sql.substring(from, to + "</definitions>".length());
            if (xml.contains("process id=\"" + modelKey + "\"")) {
                return xml;
            }
            from = to + 1;
        }
        throw new IllegalStateException("种子 SQL 中未找到模型 XML: " + modelKey);
    }
}
