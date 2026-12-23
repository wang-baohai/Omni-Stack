package com.omni.master.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.omni.common.core.result.BusinessException;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.master.dto.MasterRequests;
import com.omni.master.entity.MdPartner;
import com.omni.master.entity.MdPartnerAddress;
import com.omni.master.entity.MdPartnerBankAccount;
import com.omni.master.entity.MdPartnerExtCode;
import com.omni.master.mapper.MdPartnerAddressMapper;
import com.omni.master.mapper.MdPartnerBankAccountMapper;
import com.omni.master.mapper.MdPartnerExtCodeMapper;
import com.omni.master.mapper.MdPartnerMapper;
import com.omni.master.mapper.MdPartnerQualificationMapper;
import com.omni.master.mapper.MdPartnerTaxProfileMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 客商公共子资源服务单元测试。
 */
@ExtendWith(MockitoExtension.class)
class PartnerProfileServiceTest {

    /** 初始化 Lambda 查询所需的 MyBatis-Plus 元数据。 */
    @BeforeAll
    static void initTableMetadata() {
        init(MdPartner.class);
        init(MdPartnerAddress.class);
        init(MdPartnerBankAccount.class);
        init(MdPartnerExtCode.class);
    }

    @Mock private MdPartnerMapper partnerMapper;
    @Mock private MdPartnerAddressMapper addressMapper;
    @Mock private MdPartnerTaxProfileMapper taxProfileMapper;
    @Mock private MdPartnerBankAccountMapper bankAccountMapper;
    @Mock private MdPartnerQualificationMapper qualificationMapper;
    @Mock private MdPartnerExtCodeMapper extCodeMapper;
    @InjectMocks private PartnerProfileServiceImpl service;

    /** 清理租户与安全上下文。 */
    @AfterEach
    void clear() {
        ServiceIdentityContext.clear();
        SecurityContextHolder.clearContext();
    }

    /** 新增默认地址前先清除同用途其他默认地址，避免唯一守卫冲突。 */
    @Test
    void shouldClearOtherDefaultAddressBeforeCreatingDefault() {
        identity();
        when(partnerMapper.selectCount(any())).thenReturn(1L);
        MasterRequests.PartnerAddressRequest request = new MasterRequests.PartnerAddressRequest();
        request.setAddressType("BILLING");
        request.setDetailAddress("杭州市滨江区测试路 1 号");
        request.setDefaultFlag(1);

        var result = service.createAddress(10L, request);

        verify(addressMapper).update(any(), any());
        ArgumentCaptor<MdPartnerAddress> captor = ArgumentCaptor.forClass(MdPartnerAddress.class);
        verify(addressMapper).insert(captor.capture());
        assertThat(captor.getValue().getCountryCode()).isEqualTo("CN");
        assertThat(captor.getValue().getDefaultFlag()).isEqualTo(1);
        assertThat(captor.getValue().getStatus()).isEqualTo(1);
        assertThat(result.getAddressType()).isEqualTo("BILLING");
    }

    /** 新增默认银行账户前必须清除同用途其他默认账户。 */
    @Test
    void shouldClearOtherPrimaryBankAccountBeforeCreatingPrimary() {
        identity();
        when(partnerMapper.selectCount(any())).thenReturn(1L);
        MasterRequests.PartnerBankAccountRequest request = new MasterRequests.PartnerBankAccountRequest();
        request.setAccountName("杭州北辰供应链有限公司");
        request.setAccountNo("6222020200001234");
        request.setBankName("中国工商银行");
        request.setPrimaryFlag(1);

        var result = service.createBankAccount(10L, request);

        verify(bankAccountMapper).update(any(), any());
        ArgumentCaptor<MdPartnerBankAccount> captor = ArgumentCaptor.forClass(MdPartnerBankAccount.class);
        verify(bankAccountMapper).insert(captor.capture());
        assertThat(captor.getValue().getAccountUsage()).isEqualTo("BOTH");
        assertThat(captor.getValue().getCurrencyCode()).isEqualTo("CNY");
        assertThat(captor.getValue().getPrimaryFlag()).isEqualTo(1);
        assertThat(captor.getValue().getAccountNo()).isEqualTo("6222020200001234");
        assertThat(result.getAccountNo()).isEqualTo("6222****1234");
    }

    /** 具备 master:pii:view 权限时返回明文银行账号。 */
    @Test
    void shouldReturnPlainBankAccountWhenPiiAuthorityGranted() {
        identity();
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                "admin", "n/a", List.of(new SimpleGrantedAuthority("master:pii:view"))));
        when(partnerMapper.selectCount(any())).thenReturn(1L);
        MasterRequests.PartnerBankAccountRequest request = new MasterRequests.PartnerBankAccountRequest();
        request.setAccountName("杭州北辰供应链有限公司");
        request.setAccountNo("6222020200001234");
        request.setBankName("中国工商银行");
        request.setPrimaryFlag(0);

        var result = service.createBankAccount(10L, request);

        assertThat(result.getAccountNo()).isEqualTo("6222020200001234");
    }

    /** 外部系统编码重复必须返回 409。 */
    @Test
    void shouldRejectDuplicateExtCode() {
        identity();
        when(partnerMapper.selectCount(any())).thenReturn(1L);
        when(extCodeMapper.selectCount(any())).thenReturn(1L);
        MasterRequests.PartnerExtCodeRequest request = new MasterRequests.PartnerExtCodeRequest();
        request.setExtSystem("SAP");
        request.setExtCode("SAP-0001");

        assertThatThrownBy(() -> service.createExtCode(10L, request))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(409);

        verify(extCodeMapper, never()).insert(any(MdPartnerExtCode.class));
    }

    /** 更新地址时版本不一致必须返回 409。 */
    @Test
    void shouldRejectAddressUpdateWithStaleVersion() {
        identity();
        when(partnerMapper.selectCount(any())).thenReturn(1L);
        MdPartnerAddress existing = new MdPartnerAddress();
        existing.setId(3L);
        existing.setVersion(2);
        existing.setAddressType("REGISTERED");
        existing.setCountryCode("CN");
        when(addressMapper.selectOne(any())).thenReturn(existing);
        MasterRequests.PartnerAddressRequest request = new MasterRequests.PartnerAddressRequest();
        request.setAddressType("REGISTERED");
        request.setDetailAddress("新地址");
        request.setVersion(1);

        assertThatThrownBy(() -> service.updateAddress(10L, 3L, request))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo(409);

        verify(addressMapper, never()).update(any(), any());
    }

    private void identity() {
        ServiceIdentityContext.set(new ServiceRequestIdentity(1L, 1L, "admin"));
    }

    private static void init(Class<?> entityClass) {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(
                new MybatisConfiguration(), "partner-profile-test");
        assistant.setCurrentNamespace("com.omni.master.profile." + entityClass.getSimpleName());
        TableInfoHelper.initTableInfo(assistant, entityClass);
    }
}
