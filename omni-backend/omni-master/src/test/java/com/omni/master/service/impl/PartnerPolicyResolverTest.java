package com.omni.master.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.master.entity.MdPartnerPolicy;
import com.omni.master.mapper.MdPartnerPolicyMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * 客商治理策略最精确匹配单元测试。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PartnerPolicyResolverTest {

    /** 初始化 Lambda 查询元数据。 */
    @BeforeAll
    static void initTableMetadata() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(
                new MybatisConfiguration(), "partner-policy-test");
        assistant.setCurrentNamespace("com.omni.master.policy.MdPartnerPolicyMapper");
        TableInfoHelper.initTableInfo(assistant, MdPartnerPolicy.class);
    }

    @Mock private MdPartnerPolicyMapper policyMapper;
    @Spy private ObjectMapper objectMapper = new ObjectMapper();
    @InjectMocks private PartnerPolicyServiceImpl service;

    /** 精确板块/分类优先于通配策略。 */
    @Test
    void shouldPreferExactMatchOverWildcard() {
        when(policyMapper.selectList(any())).thenReturn(List.of(
                policy(1L, "DEFAULT", "ALL", "ALL", "SINGLE_STAGE"),
                policy(2L, "DEFAULT", "ALL", "AGENT", "TWO_STAGE"),
                policy(3L, "DEFAULT", "ALL", "DIRECT", "SINGLE_STAGE")));

        MdPartnerPolicy resolved = service.resolve(1L, "DEFAULT", "CUSTOMER", "AGENT");

        assertThat(resolved.getId()).isEqualTo(2L);
        assertThat(resolved.getApprovalMode()).isEqualTo("TWO_STAGE");
    }

    /** 指定业务板块无精确策略时回退 DEFAULT 兜底。 */
    @Test
    void shouldFallbackToDefaultSegment() {
        when(policyMapper.selectList(any())).thenReturn(List.of(
                policy(1L, "DEFAULT", "ALL", "ALL", "SINGLE_STAGE"),
                policy(4L, "COLD_CHAIN", "ALL", "ALL", "EXEMPT")));

        MdPartnerPolicy coldChain = service.resolve(1L, "COLD_CHAIN", "CUSTOMER", "DIRECT");
        MdPartnerPolicy unknown = service.resolve(1L, "OTHER", "CUSTOMER", "DIRECT");

        assertThat(coldChain.getId()).isEqualTo(4L);
        assertThat(unknown.getId()).isEqualTo(1L);
    }

    /** 没有任何策略命中时返回 null。 */
    @Test
    void shouldReturnNullWhenNoPolicyMatches() {
        when(policyMapper.selectList(any())).thenReturn(List.of(
                policy(2L, "DEFAULT", "ALL", "AGENT", "TWO_STAGE")));

        assertThat(service.resolve(1L, "DEFAULT", "CUSTOMER", "DIRECT")).isNull();
    }

    private MdPartnerPolicy policy(Long id, String segment, String role, String category, String mode) {
        MdPartnerPolicy policy = new MdPartnerPolicy();
        policy.setId(id);
        policy.setTenantId(1L);
        policy.setBusinessSegment(segment);
        policy.setRoleCode(role);
        policy.setPartnerCategory(category);
        policy.setApprovalMode(mode);
        policy.setWorkflowCategory("partner_onboarding");
        policy.setStatus(1);
        return policy;
    }
}
