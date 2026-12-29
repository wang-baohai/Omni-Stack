package com.omni.booking.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.omni.booking.client.InternalServiceContracts;
import com.omni.booking.client.PricingInternalClient;
import com.omni.booking.dto.BookingChangeDtos;
import com.omni.booking.dto.BookingCoreDtos;
import com.omni.booking.dto.BookingDownstreamDtos;
import com.omni.booking.dto.BookingWorkbenchDtos;
import com.omni.booking.entity.BkgChangeRequest;
import com.omni.booking.entity.BkgPortalNotification;
import com.omni.booking.entity.BkgReservation;
import com.omni.booking.mapper.BkgChangeRequestMapper;
import com.omni.booking.mapper.BkgPortalNotificationMapper;
import com.omni.booking.mapper.BkgReservationMapper;
import com.omni.booking.security.AgentPortalAccessGuard;
import com.omni.booking.service.BookingAllocateService;
import com.omni.booking.service.BookingChangeService;
import com.omni.booking.service.BookingPortalService;
import com.omni.booking.service.BookingService;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.PageResult;
import com.omni.common.core.result.R;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * 代理人门户业务服务实现：严格通过 {@link AgentPortalAccessGuard} 提取权威代理人身份并覆盖请求体，
 * 杜绝外部代理人伪造归属代码或越权访问内部数据。
 *
 * @author Omni-Stack Team
 */
@Service
@RequiredArgsConstructor
public class BookingPortalServiceImpl implements BookingPortalService {

    private final AgentPortalAccessGuard portalGuard;
    private final BkgReservationMapper reservationMapper;
    private final BkgChangeRequestMapper changeRequestMapper;
    private final BkgPortalNotificationMapper notificationMapper;
    private final BookingService bookingService;
    private final BookingAllocateService allocateService;
    private final BookingChangeService changeService;
    private final PricingInternalClient pricingInternalClient;

    /** {@inheritDoc} */
    @Override
    public BookingDownstreamDtos.AgentPortalProfileVO getProfile() {
        return portalGuard.requireActiveAgent();
    }

    /** {@inheritDoc} */
    @Override
    public PageResult<BookingCoreDtos.ReservationVO> pageMyReservations(
            int pageNum, int pageSize, String origin, String dest, String awbNo) {
        BookingDownstreamDtos.AgentPortalProfileVO profile = portalGuard.requireActiveAgent();
        LambdaQueryWrapper<BkgReservation> wrapper = new LambdaQueryWrapper<BkgReservation>()
                .eq(BkgReservation::getOwnParticipantCode, profile.agentCode())
                .orderByDesc(BkgReservation::getId);
        if (StringUtils.hasText(profile.vipCode())) {
            wrapper.eq(BkgReservation::getVipParticipantCode, profile.vipCode());
        }
        if (StringUtils.hasText(origin)) {
            wrapper.eq(BkgReservation::getOrigin, origin.trim().toUpperCase(Locale.ROOT));
        }
        if (StringUtils.hasText(dest)) {
            wrapper.eq(BkgReservation::getDest, dest.trim().toUpperCase(Locale.ROOT));
        }
        if (StringUtils.hasText(awbNo)) {
            wrapper.like(BkgReservation::getAwbNo, awbNo.trim());
        }
        Page<BkgReservation> page = reservationMapper.selectPage(new Page<>(pageNum, pageSize), wrapper);
        List<BookingCoreDtos.ReservationVO> rows = page.getRecords().stream()
                .map(bookingService::toReservationVO).toList();
        return new PageResult<>(rows, page.getTotal(), pageSize, pageNum);
    }

    /** {@inheritDoc} */
    @Override
    public BookingCoreDtos.ReservationVO getMyReservation(Long resId) {
        BookingDownstreamDtos.AgentPortalProfileVO profile = portalGuard.requireActiveAgent();
        BkgReservation res = reservationMapper.selectById(resId);
        portalGuard.assertOwnsReservation(profile, res);
        return bookingService.toReservationVO(res);
    }

    /** {@inheritDoc} */
    @Override
    public BookingCoreDtos.ReservationVO createMyReservation(BookingCoreDtos.BookingSaveRequest request) {
        BookingDownstreamDtos.AgentPortalProfileVO profile = portalGuard.requireActiveAgent();
        overridePortalAgentIdentity(profile, request);
        return bookingService.create(request, true);
    }

    /** {@inheritDoc} */
    @Override
    public BookingCoreDtos.ReservationVO updateMyReservation(Long resId, BookingCoreDtos.BookingSaveRequest request) {
        BookingDownstreamDtos.AgentPortalProfileVO profile = portalGuard.requireActiveAgent();
        BkgReservation existing = reservationMapper.selectById(resId);
        portalGuard.assertOwnsReservation(profile, existing);
        overridePortalAgentIdentity(profile, request);
        return bookingService.update(resId, request, true);
    }

    /** {@inheritDoc} */
    @Override
    public void deleteMyReservation(Long resId) {
        BookingDownstreamDtos.AgentPortalProfileVO profile = portalGuard.requireActiveAgent();
        BkgReservation existing = reservationMapper.selectById(resId);
        portalGuard.assertOwnsReservation(profile, existing);
        bookingService.delete(resId);
    }

    /** {@inheritDoc} */
    @Override
    public List<BookingWorkbenchDtos.AllocateRowResult> preCheckAllocate(
            BookingWorkbenchDtos.BatchAllocateRequest request) {
        BookingDownstreamDtos.AgentPortalProfileVO profile = portalGuard.requireActiveAgent();
        BkgReservation parent = reservationMapper.selectById(request.getParentResId());
        portalGuard.assertOwnsReservation(profile, parent);
        return allocateService.preCheck(request);
    }

    /** {@inheritDoc} */
    @Override
    public BookingWorkbenchDtos.BatchAllocateResponse batchAllocate(
            BookingWorkbenchDtos.BatchAllocateRequest request) {
        BookingDownstreamDtos.AgentPortalProfileVO profile = portalGuard.requireActiveAgent();
        BkgReservation parent = reservationMapper.selectById(request.getParentResId());
        portalGuard.assertOwnsReservation(profile, parent);
        return allocateService.batchAllocate(request, true);
    }

    /** {@inheritDoc} */
    @Override
    public BookingChangeDtos.SubmitChangeResponse submitChange(BookingChangeDtos.SubmitChangeRequest request) {
        BookingDownstreamDtos.AgentPortalProfileVO profile = portalGuard.requireActiveAgent();
        BkgReservation res = reservationMapper.selectById(request.getResId());
        portalGuard.assertOwnsReservation(profile, res);
        request.setChangeSource("PORTAL");
        return changeService.submitChange(request);
    }

    /** {@inheritDoc} */
    @Override
    public PageResult<BookingChangeDtos.ChangeRequestVO> pageMyChanges(int pageNum, int pageSize, String status) {
        BookingDownstreamDtos.AgentPortalProfileVO profile = portalGuard.requireActiveAgent();
        LambdaQueryWrapper<BkgChangeRequest> wrapper = new LambdaQueryWrapper<BkgChangeRequest>()
                .eq(BkgChangeRequest::getOwnParticipantCode, profile.agentCode())
                .orderByDesc(BkgChangeRequest::getId);
        if (StringUtils.hasText(status)) {
            wrapper.eq(BkgChangeRequest::getStatus, status.trim().toUpperCase(Locale.ROOT));
        }
        Page<BkgChangeRequest> page = changeRequestMapper.selectPage(new Page<>(pageNum, pageSize), wrapper);
        List<BookingChangeDtos.ChangeRequestVO> rows = page.getRecords().stream()
                .map(c -> changeService.getDetail(c.getId())).toList();
        return new PageResult<>(rows, page.getTotal(), pageSize, pageNum);
    }

    /** {@inheritDoc} */
    @Override
    public InternalServiceContracts.RateCalcResult simulateRate(InternalServiceContracts.RateCalcQuery query) {
        BookingDownstreamDtos.AgentPortalProfileVO profile = portalGuard.requireActiveAgent();
        query.setTenantId(profile.tenantId());
        query.setAgentSixCode(profile.accAgentCode());
        query.setVipCode(profile.vipCode());
        R<InternalServiceContracts.RateCalcResult> resp = pricingInternalClient.calculateRate(profile.tenantId(), query);
        if (resp == null || resp.getCode() != 200 || resp.getData() == null) {
            throw new BusinessException(502, "运价试算服务暂不可用");
        }
        return resp.getData();
    }

    /** {@inheritDoc} */
    @Override
    public PageResult<BookingDownstreamDtos.PortalNotificationVO> pageNotifications(
            int pageNum, int pageSize, Boolean unreadOnly) {
        BookingDownstreamDtos.AgentPortalProfileVO profile = portalGuard.requireActiveAgent();
        LambdaQueryWrapper<BkgPortalNotification> wrapper = new LambdaQueryWrapper<BkgPortalNotification>()
                .eq(BkgPortalNotification::getAgentCode, profile.agentCode())
                .orderByDesc(BkgPortalNotification::getId);
        if (StringUtils.hasText(profile.vipCode())) {
            wrapper.eq(BkgPortalNotification::getVipCode, profile.vipCode());
        }
        if (Boolean.TRUE.equals(unreadOnly)) {
            wrapper.eq(BkgPortalNotification::getReadFlag, 0);
        }
        Page<BkgPortalNotification> page = notificationMapper.selectPage(new Page<>(pageNum, pageSize), wrapper);
        List<BookingDownstreamDtos.PortalNotificationVO> rows = page.getRecords().stream()
                .map(n -> new BookingDownstreamDtos.PortalNotificationVO(
                        n.getId(), n.getAgentCode(), n.getVipCode(), n.getResId(), n.getAction(),
                        n.getTitle(), n.getContent(), Integer.valueOf(1).equals(n.getReadFlag()), n.getCreateTime()))
                .toList();
        return new PageResult<>(rows, page.getTotal(), pageSize, pageNum);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void markNotificationRead(Long notificationId) {
        BookingDownstreamDtos.AgentPortalProfileVO profile = portalGuard.requireActiveAgent();
        BkgPortalNotification n = notificationMapper.selectById(notificationId);
        if (n == null) {
            throw new BusinessException(404, "通知不存在");
        }
        if (!Objects.equals(profile.agentCode(), n.getAgentCode())) {
            throw new BusinessException(403, "无权操作其他代理人的站内通知");
        }
        n.setReadFlag(1);
        notificationMapper.updateById(n);
    }

    private void overridePortalAgentIdentity(BookingDownstreamDtos.AgentPortalProfileVO profile,
                                             BookingCoreDtos.BookingSaveRequest request) {
        request.setBookedFrom("PORTAL");
        request.setAgentPartnerId(profile.agentPartnerId());
        request.setOwnParticipantCode(profile.agentCode());
        request.setAccAgentCode(profile.accAgentCode());
        request.setVipParticipantCode(profile.vipCode());
    }
}
