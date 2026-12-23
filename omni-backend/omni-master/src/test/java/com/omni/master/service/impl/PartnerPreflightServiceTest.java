package com.omni.master.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.omni.common.core.partner.EnterpriseProfile;
import com.omni.common.core.partner.EnterpriseVerifyProvider;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.master.dto.MasterRequests;
import com.omni.master.dto.MasterViews;
import com.omni.master.entity.MdPartner;
import com.omni.master.entity.MdSourceMapping;
import com.omni.master.mapper.MdPartnerMapper;
import com.omni.master.mapper.MdSourceMappingMapper;
import com.omni.master.service.support.MockEnterpriseVerifyProvider;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * 客商建档预判重与工商核验单元测试。
 */
@ExtendWith(MockitoExtension.class)
class PartnerPreflightServiceTest {

    /** 初始化 Lambda 查询元数据。 */
    @BeforeAll
    static void initTableMetadata() {
        init(MdPartner.class);
        init(MdSourceMapping.class);
    }

    @Mock private MdPartnerMapper partnerMapper;
    @Mock private MdSourceMappingMapper sourceMappingMapper;
    @Mock private EnterpriseVerifyProvider enterpriseVerifyProvider;
    @InjectMocks private PartnerPreflightServiceImpl service;

    /** 初始化租户上下文。 */
    @BeforeEach
    void setUp() {
        ServiceIdentityContext.set(new ServiceRequestIdentity(1L, 1L, "admin"));
    }

    /** 清理上下文。 */
    @AfterEach
    void clear() {
        ServiceIdentityContext.clear();
    }

    /** 信用代码精确命中必须强阻断（BLOCK）并返回脱敏命中。 */
    @Test
    void shouldBlockDuplicateCreditCode() {
        MdPartner existing = partner(10L, "北京星晨科技有限公司", "91110000MA01ABCX");
        when(partnerMapper.selectList(any())).thenReturn(List.of(existing));
        when(enterpriseVerifyProvider.verifyByCreditCode("91110000MA01ABCX"))
                .thenReturn(new EnterpriseProfile("北京星晨科技有限公司", "91110000MA01ABCX",
                        "张三", "ACTIVE", "北京市朝阳区", "DOMESTIC", java.time.LocalDateTime.now()));
        MasterRequests.PartnerPreflightRequest request = new MasterRequests.PartnerPreflightRequest();
        request.setCreditCode(" 91110000ma01abcx ");

        MasterViews.PartnerPreflightResultVO result = service.preflightDuplicate(request);

        assertThat(result.getConflictLevel()).isEqualTo("BLOCK");
        assertThat(result.isAllowSubmit()).isFalse();
        assertThat(result.getHits()).hasSize(1);
        assertThat(result.getHits().get(0).getHitType()).isEqualTo("CREDIT_CODE");
        assertThat(result.getHits().get(0).getMaskedCreditCode()).isEqualTo("9111****ABCX");
        assertThat(result.getHits().get(0).getMaskedName()).contains("****");
        assertThat(result.getVerifiedProfile()).isNotNull();
    }

    /** 仅同名命中时给出 WARN，允许继续提交。 */
    @Test
    void shouldWarnOnSameNameOnly() {
        MdPartner existing = partner(11L, "上海云帆网络有限公司", "91310000MA02DEFY");
        when(partnerMapper.selectList(any())).thenReturn(List.of(existing));
        when(enterpriseVerifyProvider.searchSuggestions("云帆"))
                .thenReturn(List.of(new EnterpriseProfile("云帆科技有限公司", "91330100MA2H0MOCK",
                        "李四", "ACTIVE", "上海市浦东新区", "DOMESTIC", java.time.LocalDateTime.now())));
        MasterRequests.PartnerPreflightRequest request = new MasterRequests.PartnerPreflightRequest();
        request.setName("云帆");

        MasterViews.PartnerPreflightResultVO result = service.preflightDuplicate(request);

        assertThat(result.getConflictLevel()).isEqualTo("WARN");
        assertThat(result.isAllowSubmit()).isTrue();
        assertThat(result.getHits()).hasSize(1);
        assertThat(result.getHits().get(0).getConflictLevel()).isEqualTo("WARN");
        assertThat(result.getHits().get(0).getSourceMappings()).isEmpty();
        assertThat(result.getSuggestions()).hasSize(1);
    }

    /** Mock 提供方必须零外网稳定返回联想与核验结果。 */
    @Test
    void mockProviderShouldReturnStableSuggestionsAndVerification() {
        MockEnterpriseVerifyProvider provider = new MockEnterpriseVerifyProvider();

        List<EnterpriseProfile> suggestions = provider.searchSuggestions("北辰");

        assertThat(suggestions).hasSize(3);
        assertThat(suggestions).allMatch(profile -> profile.name().contains("北辰"));
        EnterpriseProfile verified = provider.verifyByCreditCode(" 91330100ma2h0abc9x ");
        assertThat(verified).isNotNull();
        assertThat(verified.creditCode()).isEqualTo("91330100MA2H0ABC9X");
        assertThat(verified.enterpriseStatus()).isEqualTo("ACTIVE");
        assertThat(verified.domicileType()).isEqualTo("DOMESTIC");
        assertThat(provider.verifyByCreditCode("abc")).isNull();
        assertThat(provider.searchSuggestions(" ")).isEmpty();
    }

    private MdPartner partner(Long id, String name, String creditCode) {
        MdPartner partner = new MdPartner();
        partner.setId(id);
        partner.setTenantId(1L);
        partner.setPartnerCode("P-" + id);
        partner.setPartnerName(name);
        partner.setNormalizedName(name.toLowerCase());
        partner.setCreditCode(creditCode);
        partner.setPartnerType("COMPANY");
        partner.setStatus(1);
        partner.setDeleted(0);
        return partner;
    }

    private static void init(Class<?> entityClass) {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(
                new MybatisConfiguration(), "partner-preflight-test");
        assistant.setCurrentNamespace("com.omni.master.preflight." + entityClass.getSimpleName());
        TableInfoHelper.initTableInfo(assistant, entityClass);
    }
}
