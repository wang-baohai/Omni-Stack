package com.omni.pricing.service.impl;

import com.omni.common.core.result.BusinessException;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.pricing.consumer.PricingWorkflowCompletionConsumer;
import com.omni.pricing.dto.PricingAgreementDtos;
import com.omni.pricing.dto.PricingMasterDataDtos;
import com.omni.pricing.entity.PrcAgreement;
import com.omni.pricing.entity.PrcAgreementItem;
import com.omni.pricing.entity.PrcAgreementItemPrice;
import com.omni.pricing.entity.PrcEventInbox;
import com.omni.pricing.entity.PrcRatePublished;
import com.omni.pricing.entity.PrcRatePublishedPrice;
import com.omni.pricing.mapper.PrcAgreementBasePriceMapper;
import com.omni.pricing.mapper.PrcAgreementDateRangeMapper;
import com.omni.pricing.mapper.PrcAgreementDeleteMapper;
import com.omni.pricing.mapper.PrcAgreementItemMapper;
import com.omni.pricing.mapper.PrcAgreementItemPriceMapper;
import com.omni.pricing.mapper.PrcAgreementMapper;
import com.omni.pricing.mapper.PrcEventInboxMapper;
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
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * WP-P03-S03 协议发布 3 表读模型（分组展开+价格排序）、publishTime 幂等守卫、草稿直删 vs 已发布审批删与消费者幂等单元测试。
 */
@ExtendWith(MockitoExtension.class)
class AgreementPublishAndDeleteWorkflowTest {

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
    @Mock
    private PrcEventInboxMapper inboxMapper;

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
    void draftDirectDeleteShouldSucceedWhilePublishedDirectDeleteMustBeBlocked() {
        PrcAgreement draft = new PrcAgreement();
        draft.setId(1L);
        draft.setStatus("DRAFT");
        when(agreementMapper.selectById(1L)).thenReturn(draft);
        service.deleteDraftDirectly(1L);
        verify(agreementMapper).deleteById(1L);

        PrcAgreement published = new PrcAgreement();
        published.setId(2L);
        published.setStatus("PUBLISHED");
        published.setPublishTime(LocalDateTime.now());
        when(agreementMapper.selectById(2L)).thenReturn(published);
        assertThatThrownBy(() -> service.deleteDraftDirectly(2L))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("删除审批流");
    }

    @Test
    void publishShouldExpandGroupSortPricesByWeightBreakAscAndGuardReplayByPublishTime() {
        PrcAgreement agm = new PrcAgreement();
        agm.setId(50L);
        agm.setTenantId(1L);
        agm.setAgreementNo("AGM-2026-0050");
        agm.setAgreementName("美西大区阶梯协议");
        agm.setPricingMeth("WEIGHTLEVEL");
        agm.setSalesPolicyCode("CONTRACT");
        agm.setDi("I");
        agm.setCurrencyCode("CNY");
        agm.setAreaCode("CN");
        agm.setEffectiveDate(LocalDate.of(2026, 6, 1));
        agm.setExpireDate(LocalDate.of(2026, 12, 31));
        agm.setStatus("APPROVING");
        agm.setVersionNo(1);

        PrcAgreementItem item = new PrcAgreementItem();
        item.setId(501L);
        item.setAgreementId(50L);
        item.setOrigin("PVG");
        item.setDestGroupId(99L);
        item.setIsAllIn(1);
        item.setExtraFlag(0);
        item.setMinCharge(new BigDecimal("400.0000"));

        // 刻意乱序输入 Q300 / M(null) / Q45 / N(null)，验证发布后严格按 weightBreak ASC(nullsFirst) + breakCode ASC
        PrcAgreementItemPrice p300 = price(1L, 501L, "Q300", new BigDecimal("300.000"), "24.0000");
        PrcAgreementItemPrice pM = price(2L, 501L, "M", null, "380.0000");
        PrcAgreementItemPrice p45 = price(3L, 501L, "Q45", new BigDecimal("45.000"), "32.0000");
        PrcAgreementItemPrice pN = price(4L, 501L, "N", null, "40.0000");

        when(agreementMapper.selectById(50L)).thenReturn(agm);
        when(itemMapper.selectList(any())).thenReturn(List.of(item));
        when(priceMapper.selectList(any())).thenReturn(List.of(p300, pM, p45, pN));
        when(groupService.getGroupDetail(99L)).thenReturn(new PricingMasterDataDtos.GroupDetailVO(
                99L, "AIRPORT", "GRP-US-WEST", "美西", "INCLUDE", 0, "ACTIVE", null,
                List.of(
                        new PricingMasterDataDtos.GroupMemberVO(1L, 99L, "LAX", "洛杉矶", "INCLUDE", 1),
                        new PricingMasterDataDtos.GroupMemberVO(2L, 99L, "SFO", "旧金山", "INCLUDE", 2)
                )));

        PricingAgreementDtos.PublishedSummaryVO summary = service.handlePublishWorkflowCompleted(50L, "APPROVED", false);
        assertThat(summary.publishedRowCount()).isEqualTo(2); // LAX + SFO
        assertThat(summary.publishedPriceCount()).isEqualTo(8); // 2 * 4
        assertThat(agm.getPublishTime()).isNotNull();

        ArgumentCaptor<PrcRatePublished> pubCaptor = ArgumentCaptor.forClass(PrcRatePublished.class);
        verify(publishedMapper, times(2)).insert(pubCaptor.capture());
        assertThat(pubCaptor.getAllValues()).extracting(PrcRatePublished::getDest).containsExactly("LAX", "SFO");
        assertThat(pubCaptor.getAllValues().getFirst().getIsAllIn()).isEqualTo(1);

        ArgumentCaptor<PrcRatePublishedPrice> priceCaptor = ArgumentCaptor.forClass(PrcRatePublishedPrice.class);
        verify(publishedPriceMapper, times(8)).insert(priceCaptor.capture());
        List<String> firstRowOrder = priceCaptor.getAllValues().subList(0, 4).stream()
                .map(PrcRatePublishedPrice::getBreakCode).toList();
        assertThat(firstRowOrder).containsExactly("M", "N", "Q45", "Q300");

        verify(groupService).adjustReferenceCount(99L, 1);

        // 模拟工作流重放回调：因 publishTime != null，直接幂等跳过，不再插入新读模型行
        PricingAgreementDtos.PublishedSummaryVO replay = service.handlePublishWorkflowCompleted(50L, "APPROVED", false);
        assertThat(replay.publishedRowCount()).isZero();
        verify(publishedMapper, times(2)).insert(any(PrcRatePublished.class));
    }

    @Test
    void workflowConsumerShouldDeduplicateByInbox() {
        PricingAgreementServiceImpl mockAgreementSvc = org.mockito.Mockito.mock(PricingAgreementServiceImpl.class);
        PricingWorkflowCompletionConsumer consumer = new PricingWorkflowCompletionConsumer(
                inboxMapper, mockAgreementSvc, new com.fasterxml.jackson.databind.ObjectMapper());

        PricingAgreementDtos.WorkflowCompletedEvent evt = new PricingAgreementDtos.WorkflowCompletedEvent();
        evt.setEventId("wf-prc-evt-1");
        evt.setEventType(PricingWorkflowCompletionConsumer.EVENT_WORKFLOW_COMPLETED);
        evt.setTenantId(1L);
        evt.setBusinessType(PricingWorkflowCoordinator.BUSINESS_TYPE_AGREEMENT_PUBLISH);
        evt.setBusinessKey("50:1");
        evt.setResult("APPROVED");

        when(inboxMapper.selectCount(any())).thenReturn(0L, 1L);
        assertThat(consumer.processEvent(evt)).isTrue();
        assertThat(consumer.processEvent(evt)).isFalse();
        verify(mockAgreementSvc, times(1)).handlePublishWorkflowCompleted(50L, "APPROVED", true);
        verify(inboxMapper, times(1)).insert(any(PrcEventInbox.class));

        // 无关业务类型直接忽略
        evt.setBusinessType("OTHER_BIZ");
        assertThat(consumer.processEvent(evt)).isFalse();
        verify(mockAgreementSvc, never()).handleDeleteWorkflowCompleted(any(), any());
    }

    private PrcAgreementItemPrice price(Long id, Long itemId, String breakCode, BigDecimal wb, String unitPrice) {
        PrcAgreementItemPrice p = new PrcAgreementItemPrice();
        p.setId(id);
        p.setAgreementId(50L);
        p.setItemId(itemId);
        p.setBreakCode(breakCode);
        p.setWeightBreak(wb);
        p.setPriceType("UNIT");
        p.setUnitPrice(new BigDecimal(unitPrice));
        return p;
    }
}
