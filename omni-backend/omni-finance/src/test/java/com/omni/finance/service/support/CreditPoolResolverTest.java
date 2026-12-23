package com.omni.finance.service.support;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import com.omni.finance.client.MasterPartnerInternalClient;
import com.omni.finance.entity.FinCreditPool;
import com.omni.finance.mapper.FinCreditPoolMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/**
 * 信控资金池路由器测试：单法人、跨法人共享与集团共享池键映射。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class CreditPoolResolverTest {

    /** 初始化 Lambda 元数据。 */
    @BeforeAll
    static void initTableMetadata() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(
                new MybatisConfiguration(), "credit-pool-resolver-test");
        assistant.setCurrentNamespace("com.omni.finance.resolver.FinCreditPoolMapper");
        TableInfoHelper.initTableInfo(assistant, FinCreditPool.class);
    }

    @Mock private MasterPartnerInternalClient masterPartnerInternalClient;
    @Mock private FinCreditPoolMapper poolMapper;
    @InjectMocks private CreditPoolResolver resolver;

    /** 单法人模式映射到具体法人与伙伴。 */
    @Test
    void entitySingleShouldUseLegalEntityAndPartner() {
        MasterPartnerInternalClient.Binding binding = binding("ENTITY_SINGLE", null);

        CreditPoolResolver.PoolKey key = resolver.poolKey(binding, "LE-PILOT-01", 10L, "cny");

        assertThat(key.poolScope()).isEqualTo("ENTITY_SINGLE");
        assertThat(key.legalEntityCode()).isEqualTo("LE-PILOT-01");
        assertThat(key.partnerId()).isEqualTo(10L);
        assertThat(key.currencyCode()).isEqualTo("CNY");
    }

    /** 跨法人共享池映射为法人 *、伙伴维度。 */
    @Test
    void entitySharedShouldUseStarAndPartner() {
        MasterPartnerInternalClient.Binding binding = binding("ENTITY_SHARED", null);

        CreditPoolResolver.PoolKey key = resolver.poolKey(binding, "LE-PILOT-01", 10L, "CNY");

        assertThat(key.poolScope()).isEqualTo("ENTITY_SHARED");
        assertThat(key.legalEntityCode()).isEqualTo("*");
        assertThat(key.partnerId()).isEqualTo(10L);
        assertThat(key.partnerGroupId()).isZero();
    }

    /** 集团共享池缺少群组 ID 时必须拒绝。 */
    @Test
    void groupSharedShouldRequireGroupId() {
        MasterPartnerInternalClient.Binding binding = binding("GROUP_SHARED", null);

        assertThatThrownBy(() -> resolver.poolKey(binding, "LE-PILOT-01", 10L, "CNY"))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(409);
    }

    /** 集团共享池映射为 *、伙伴 0 与群组 ID。 */
    @Test
    void groupSharedShouldUseGroupId() {
        MasterPartnerInternalClient.Binding binding = binding("GROUP_SHARED", 77L);

        CreditPoolResolver.PoolKey key = resolver.poolKey(binding, "LE-PILOT-01", 10L, "CNY");

        assertThat(key.poolScope()).isEqualTo("GROUP_SHARED");
        assertThat(key.legalEntityCode()).isEqualTo("*");
        assertThat(key.partnerId()).isZero();
        assertThat(key.partnerGroupId()).isEqualTo(77L);
    }

    /** 命中的池直接返回；无池时返回 null 供存量跳过。 */
    @Test
    void findPoolShouldReturnNullWhenMissing() {
        when(masterPartnerInternalClient.partnerLegalEntityBinding(any(), any(), any(), anyString(), anyString()))
                .thenReturn(R.ok(binding("ENTITY_SINGLE", null)));
        when(poolMapper.selectOne(any())).thenReturn(null);

        assertThat(resolver.findPool(1L, "LE-PILOT-01", 10L, "CNY", "CUSTOMER")).isNull();
    }

    private MasterPartnerInternalClient.Binding binding(String mode, Long groupId) {
        MasterPartnerInternalClient.Binding binding = new MasterPartnerInternalClient.Binding();
        binding.setPartnerId(10L);
        binding.setBound(true);
        binding.setCreditPoolMode(mode);
        binding.setCreditGroupId(groupId);
        binding.setSettlementMode("CREDIT");
        return binding;
    }
}
