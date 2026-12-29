package com.omni.pricing.service.impl;

import com.omni.common.core.result.BusinessException;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.pricing.dto.PricingMasterDataDtos;
import com.omni.pricing.entity.PrcSerialConfig;
import com.omni.pricing.entity.PrcUldBaseWeight;
import com.omni.pricing.entity.PrcUldBaseWeightLog;
import com.omni.pricing.mapper.PrcAgentMinChargeMapper;
import com.omni.pricing.mapper.PrcLineMinWeightMapper;
import com.omni.pricing.mapper.PrcSerialConfigMapper;
import com.omni.pricing.mapper.PrcUldBaseWeightLogMapper;
import com.omni.pricing.mapper.PrcUldBaseWeightMapper;
import com.omni.pricing.mapper.PrcWeightLevelItemMapper;
import com.omni.pricing.mapper.PrcWeightLevelMapper;
import com.omni.pricing.mapper.PrcWeightLevelScaleMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * WP-P02-S02 流水号 CAS 并发重试、重量分界点唯一性与 ULD 基重变更留痕单元测试。
 */
@ExtendWith(MockitoExtension.class)
class PricingSerialAndMasterDataTest {

    @Mock
    private PrcSerialConfigMapper serialConfigMapper;
    @Mock
    private PrcWeightLevelMapper weightLevelMapper;
    @Mock
    private PrcWeightLevelItemMapper weightLevelItemMapper;
    @Mock
    private PrcWeightLevelScaleMapper weightLevelScaleMapper;
    @Mock
    private PrcUldBaseWeightMapper uldBaseWeightMapper;
    @Mock
    private PrcUldBaseWeightLogMapper uldBaseWeightLogMapper;
    @Mock
    private PrcLineMinWeightMapper lineMinWeightMapper;
    @Mock
    private PrcAgentMinChargeMapper agentMinChargeMapper;

    @BeforeEach
    void setUp() {
        ServiceIdentityContext.set(new ServiceRequestIdentity(1L, 1L, "admin"));
    }

    @AfterEach
    void tearDown() {
        ServiceIdentityContext.clear();
    }

    @Test
    void nextSerialShouldRetryOptimisticLockAndRolloverDaily() {
        PricingSerialServiceImpl serialService = new PricingSerialServiceImpl(serialConfigMapper);
        String today = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyyMMdd"));

        PrcSerialConfig firstRead = new PrcSerialConfig();
        firstRead.setId(1L);
        firstRead.setBizType("AGREEMENT");
        firstRead.setPrefix("AGM");
        firstRead.setDatePattern("yyyyMMdd");
        firstRead.setSeqLength(4);
        firstRead.setCurrentDateKey("20200101");
        firstRead.setCurrentSeq(99L);
        firstRead.setStatus("ACTIVE");

        PrcSerialConfig secondRead = new PrcSerialConfig();
        secondRead.setId(1L);
        secondRead.setBizType("AGREEMENT");
        secondRead.setPrefix("AGM");
        secondRead.setDatePattern("yyyyMMdd");
        secondRead.setSeqLength(4);
        secondRead.setCurrentDateKey("20200101");
        secondRead.setCurrentSeq(99L);
        secondRead.setStatus("ACTIVE");

        // 第一次 CAS 冲突返回 0，第二次重读并成功返回 1
        when(serialConfigMapper.selectOne(any())).thenReturn(firstRead, secondRead);
        when(serialConfigMapper.updateById(any(PrcSerialConfig.class))).thenReturn(0, 1);

        String serial = serialService.nextSerial("agreement");
        assertThat(serial).isEqualTo("AGM" + today + "0001");
    }

    @Test
    void saveWeightLevelShouldRejectDuplicateBreakpointsAndUldShouldWriteAuditLog() {
        PricingMasterDataServiceImpl masterService = new PricingMasterDataServiceImpl(
                weightLevelMapper, weightLevelItemMapper, weightLevelScaleMapper,
                uldBaseWeightMapper, uldBaseWeightLogMapper, lineMinWeightMapper, agentMinChargeMapper);

        when(weightLevelMapper.selectCount(any())).thenReturn(0L);
        PricingMasterDataDtos.WeightLevelItemInput i1 = new PricingMasterDataDtos.WeightLevelItemInput();
        i1.setBreakCode("Q45");
        i1.setMinWeight(new BigDecimal("45.000"));
        PricingMasterDataDtos.WeightLevelItemInput i2 = new PricingMasterDataDtos.WeightLevelItemInput();
        i2.setBreakCode("q45");
        i2.setMinWeight(new BigDecimal("45.000"));

        PricingMasterDataDtos.WeightLevelSaveRequest wlReq = new PricingMasterDataDtos.WeightLevelSaveRequest();
        wlReq.setLevelCode("WL-TEST");
        wlReq.setLevelName("Test WL");
        wlReq.setItems(List.of(i1, i2));

        assertThatThrownBy(() -> masterService.saveWeightLevel(null, wlReq))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("重复");

        // ULD 更新自动落盘变更留痕
        PrcUldBaseWeight existing = new PrcUldBaseWeight();
        existing.setId(9L);
        existing.setTenantId(1L);
        existing.setUldType("PMC");
        existing.setActype("B77F");
        existing.setDi("I");
        existing.setPivotWeight(new BigDecimal("2800.000"));
        existing.setMaxWeight(new BigDecimal("5035.000"));
        when(uldBaseWeightMapper.selectCount(any())).thenReturn(0L);
        when(uldBaseWeightMapper.selectById(9L)).thenReturn(existing);

        PricingMasterDataDtos.UldBaseWeightSaveRequest uldReq = new PricingMasterDataDtos.UldBaseWeightSaveRequest();
        uldReq.setUldType("PMC");
        uldReq.setActype("B77F");
        uldReq.setDi("I");
        uldReq.setPivotWeight(new BigDecimal("2900.000"));
        uldReq.setMaxWeight(new BigDecimal("5100.000"));
        uldReq.setEffectiveDate(LocalDate.of(2026, 6, 1));
        uldReq.setChangeReason("冬春航季调整大板基重");

        PricingMasterDataDtos.UldBaseWeightVO saved = masterService.saveUldBaseWeight(9L, uldReq);
        assertThat(saved.pivotWeight()).isEqualTo("2900.000");

        ArgumentCaptor<PrcUldBaseWeightLog> logCaptor = ArgumentCaptor.forClass(PrcUldBaseWeightLog.class);
        verify(uldBaseWeightLogMapper).insert(logCaptor.capture());
        assertThat(logCaptor.getValue().getBeforePivotWeight()).isEqualByComparingTo("2800.000");
        assertThat(logCaptor.getValue().getAfterPivotWeight()).isEqualByComparingTo("2900.000");
        assertThat(logCaptor.getValue().getOperatorName()).isEqualTo("admin");
    }
}
