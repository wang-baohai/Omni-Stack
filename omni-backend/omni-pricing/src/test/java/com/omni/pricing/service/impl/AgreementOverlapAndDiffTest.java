package com.omni.pricing.service.impl;

import com.omni.common.core.result.BusinessException;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.pricing.dto.PricingAgreementDtos;
import com.omni.pricing.dto.PricingMasterDataDtos;
import com.omni.pricing.entity.PrcAgreement;
import com.omni.pricing.entity.PrcAgreementItem;
import com.omni.pricing.entity.PrcAgreementItemPrice;
import com.omni.pricing.mapper.PrcAgreementBasePriceMapper;
import com.omni.pricing.mapper.PrcAgreementDateRangeMapper;
import com.omni.pricing.mapper.PrcAgreementDeleteMapper;
import com.omni.pricing.mapper.PrcAgreementItemMapper;
import com.omni.pricing.mapper.PrcAgreementItemPriceMapper;
import com.omni.pricing.mapper.PrcAgreementMapper;
import com.omni.pricing.mapper.PrcRatePublishedGroupMapper;
import com.omni.pricing.mapper.PrcRatePublishedMapper;
import com.omni.pricing.mapper.PrcRatePublishedPriceMapper;
import com.omni.pricing.service.AreaPrecisionService;
import com.omni.pricing.service.PricingGroupService;
import com.omni.pricing.service.PricingSerialService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * WP-P03-S02 运价协议 365 天校验、基准价销售政策强制、重叠归一化检测与精度安全 Diff 单元测试。
 */
@ExtendWith(MockitoExtension.class)
class AgreementOverlapAndDiffTest {

    @Mock
    private PrcAgreementMapper agreementMapper;
    @Mock
    private PrcAgreementItemMapper itemMapper;
    @Mock
    private PrcAgreementItemPriceMapper priceMapper;
    @Mock
    private PrcAgreementDateRangeMapper dateRangeMapper;
    @Mock
    private PrcAgreementBasePriceMapper basePriceMapper;
    @Mock
    private PrcAgreementDeleteMapper deleteMapper;
    @Mock
    private PrcRatePublishedGroupMapper publishedGroupMapper;
    @Mock
    private PrcRatePublishedMapper publishedMapper;
    @Mock
    private PrcRatePublishedPriceMapper publishedPriceMapper;
    @Mock
    private PricingGroupService groupService;
    @Mock
    private AreaPrecisionService areaPrecisionService;
    @Mock
    private PricingSerialService serialService;
    @Mock
    private PricingWorkflowCoordinator workflowCoordinator;

    @InjectMocks
    private PricingAgreementServiceImpl service;

    @BeforeEach
    void setUp() {
        ServiceIdentityContext.set(new ServiceRequestIdentity(1L, 1L, "admin"));
    }

    @AfterEach
    void tearDown() {
        ServiceIdentityContext.clear();
    }

    @Test
    void saveDraftShouldEnforce365DaysAndBasePriceSalesPolicyCodeList() {
        PricingAgreementDtos.AgreementSaveRequest tooLong = new PricingAgreementDtos.AgreementSaveRequest();
        tooLong.setAgreementName("超期协议");
        tooLong.setSalesPolicyCode("CONTRACT");
        tooLong.setEffectiveDate(LocalDate.of(2026, 1, 1));
        tooLong.setExpireDate(LocalDate.of(2027, 6, 1));

        assertThatThrownBy(() -> service.saveDraft(null, tooLong))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("365");

        PricingAgreementDtos.AgreementBasePriceInput badBase = new PricingAgreementDtos.AgreementBasePriceInput();
        badBase.setBaseAgreementNo("AGM-BASE-01");
        badBase.setSalesPolicyCodeList("   ");

        PricingAgreementDtos.AgreementSaveRequest missingPolicy = new PricingAgreementDtos.AgreementSaveRequest();
        missingPolicy.setAgreementName("缺政策基准价协议");
        missingPolicy.setSalesPolicyCode("CONTRACT");
        missingPolicy.setEffectiveDate(LocalDate.of(2026, 6, 1));
        missingPolicy.setExpireDate(LocalDate.of(2026, 12, 31));
        missingPolicy.setBasePrices(List.of(badBase));

        assertThatThrownBy(() -> service.saveDraft(null, missingPolicy))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("salesPolicyCodeList");
    }

    @Test
    void checkOverlapsShouldNormalizeExpiredPrefixAndSuggestAutoTruncate() {
        PrcAgreement target = agreement(2L, "AGM-NEW", "美西新协议", "CONTRACT", "I", "WEIGHTLEVEL",
                "AGT001", LocalDate.of(2026, 7, 1), LocalDate.of(2026, 12, 31), "DRAFT");
        PrcAgreement existing = agreement(1L, "AGM-OLD", "过期_美西旧协议", "CONTRACT", "I", "WEIGHTLEVEL",
                "AGT001", LocalDate.of(2026, 1, 1), LocalDate.of(2026, 9, 30), "PUBLISHED");

        PrcAgreementItem itemNew = routeItem(20L, 2L, "PVG", "LAX");
        PrcAgreementItem itemOld = routeItem(10L, 1L, "PVG", "LAX");

        when(agreementMapper.selectById(2L)).thenReturn(target);
        when(agreementMapper.selectList(any())).thenReturn(List.of(existing));
        when(itemMapper.selectList(any())).thenReturn(List.of(itemNew), List.of(itemOld));

        PricingAgreementDtos.OverlapCheckResult result = service.checkOverlaps(2L);
        assertThat(result.hasConflict()).isTrue();
        assertThat(result.conflicts()).hasSize(1);
        assertThat(result.conflicts().getFirst().conflictAgreementName()).isEqualTo("美西旧协议");
        assertThat(result.conflicts().getFirst().suggestedTruncatedExpireDate()).isEqualTo(LocalDate.of(2026, 6, 30));
    }

    @Test
    void diffAgreementsShouldComputeExactBigDecimalDeltaWithoutMultiply100BugOnMdbl() {
        PrcAgreement base = agreement(1L, "AGM-V1", "密度比V1", "CONTRACT", "I", "MDBL",
                "AGT001", LocalDate.of(2026, 1, 1), LocalDate.of(2026, 6, 30), "PUBLISHED");
        PrcAgreement target = agreement(2L, "AGM-V2", "密度比V2", "CONTRACT", "I", "MDBL",
                "AGT001", LocalDate.of(2026, 7, 1), LocalDate.of(2026, 12, 31), "DRAFT");

        PrcAgreementItem baseItem = routeItem(10L, 1L, "PVG", "LAX");
        PrcAgreementItem targetItem = routeItem(20L, 2L, "PVG", "LAX");

        PrcAgreementItemPrice oldP = price(100L, 1L, 10L, "Q100", "100.000", "1:300", "22.5000");
        PrcAgreementItemPrice newP = price(200L, 2L, 20L, "Q100", "100.000", "1:300", "24.7500");

        when(agreementMapper.selectById(1L)).thenReturn(base);
        when(agreementMapper.selectById(2L)).thenReturn(target);
        when(itemMapper.selectList(any())).thenReturn(List.of(baseItem), List.of(targetItem));
        when(priceMapper.selectList(any())).thenReturn(List.of(oldP), List.of(newP));
        when(dateRangeMapper.selectList(any())).thenReturn(List.of());
        when(basePriceMapper.selectList(any())).thenReturn(List.of());
        when(areaPrecisionService.resolvePrecision("CN", "CNY", "PRICE"))
                .thenReturn(new PricingMasterDataDtos.PrecisionRule("CN", "CNY", "PRICE", 2, "HALF_UP"));

        PricingAgreementDtos.AgreementDiffResult diff = service.diffAgreements(1L, 2L);
        assertThat(diff.changedCount()).isEqualTo(1);
        assertThat(diff.diffs()).hasSize(1);
        PricingAgreementDtos.PriceCellDiffVO cell = diff.diffs().getFirst();
        assertThat(cell.densityCode()).isEqualTo("1:300");
        assertThat(cell.diffType()).isEqualTo("INCREASED");
        assertThat(cell.oldPrice()).isEqualTo("22.50");
        assertThat(cell.newPrice()).isEqualTo("24.75");
        assertThat(cell.delta()).isEqualTo("+2.25");
        assertThat(cell.percentChange()).isEqualTo("10.00%");
    }

    private PrcAgreement agreement(Long id, String no, String name, String policy, String di, String meth,
                                   String agent, LocalDate eff, LocalDate exp, String status) {
        PrcAgreement a = new PrcAgreement();
        a.setId(id);
        a.setTenantId(1L);
        a.setAgreementNo(no);
        a.setAgreementName(name);
        a.setSalesPolicyCode(policy);
        a.setDi(di);
        a.setPricingMeth(meth);
        a.setAgentSixCode(agent);
        a.setCurrencyCode("CNY");
        a.setAreaCode("CN");
        a.setEffectiveDate(eff);
        a.setExpireDate(exp);
        a.setStatus(status);
        a.setVersionNo(1);
        return a;
    }

    private PrcAgreementItem routeItem(Long id, Long agmId, String origin, String dest) {
        PrcAgreementItem it = new PrcAgreementItem();
        it.setId(id);
        it.setAgreementId(agmId);
        it.setOrigin(origin);
        it.setDest(dest);
        it.setIsAllIn(0);
        it.setExtraFlag(1);
        it.setOptimalFlag(0);
        it.setPmFlag(0);
        it.setMinCharge(BigDecimal.ZERO);
        return it;
    }

    private PrcAgreementItemPrice price(Long id, Long agmId, Long itemId, String breakCode, String wb,
                                        String density, String unitPrice) {
        PrcAgreementItemPrice p = new PrcAgreementItemPrice();
        p.setId(id);
        p.setAgreementId(agmId);
        p.setItemId(itemId);
        p.setBreakCode(breakCode);
        p.setWeightBreak(wb != null ? new BigDecimal(wb) : null);
        p.setDensityCode(density);
        p.setPriceType("UNIT");
        p.setUnitPrice(new BigDecimal(unitPrice));
        return p;
    }
}
