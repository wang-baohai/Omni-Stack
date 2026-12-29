package com.omni.flight.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.omni.common.core.result.BusinessException;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.flight.dto.FlightDtos;
import com.omni.flight.entity.FltAircraftPayloadTemplate;
import com.omni.flight.entity.FltDynamicLeg;
import com.omni.flight.entity.FltPayload;
import com.omni.flight.mapper.FltAircraftPayloadTemplateMapper;
import com.omni.flight.mapper.FltDynamicLegMapper;
import com.omni.flight.mapper.FltPayloadMapper;
import com.omni.flight.service.FlightAirportService;
import com.omni.flight.service.FlightPayloadService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Locale;

/**
 * 航班业载与机型业载模板服务实现（三级回退策略）。
 *
 * @author Omni-Stack Team
 */
@Service
@RequiredArgsConstructor
public class FlightPayloadServiceImpl implements FlightPayloadService {

    /** 体积兜底换算系数（1kg ≈ 0.006m3） */
    private static final BigDecimal VOLUME_FACTOR = new BigDecimal("0.006");

    private final FltPayloadMapper payloadMapper;
    private final FltDynamicLegMapper dynamicLegMapper;
    private final FltAircraftPayloadTemplateMapper templateMapper;
    private final FlightAirportService airportService;

    /** {@inheritDoc} */
    @Override
    public List<FltAircraftPayloadTemplate> listTemplates(String actype) {
        LambdaQueryWrapper<FltAircraftPayloadTemplate> wrapper = new LambdaQueryWrapper<FltAircraftPayloadTemplate>()
                .orderByAsc(FltAircraftPayloadTemplate::getActype, FltAircraftPayloadTemplate::getDepAirportCode);
        if (StringUtils.hasText(actype)) {
            wrapper.eq(FltAircraftPayloadTemplate::getActype, actype.trim().toUpperCase(Locale.ROOT));
        }
        return templateMapper.selectList(wrapper);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public FltAircraftPayloadTemplate saveTemplate(Long id, FlightDtos.PayloadTemplateSaveRequest request) {
        FltAircraftPayloadTemplate entity;
        if (id != null) {
            entity = templateMapper.selectById(id);
            if (entity == null) {
                throw new BusinessException(404, "机型业载模板不存在");
            }
        } else {
            entity = new FltAircraftPayloadTemplate();
            entity.setTenantId(ServiceIdentityContext.requireTenantId());
        }
        entity.setActype(request.getActype().trim().toUpperCase(Locale.ROOT));
        entity.setDepAirportCode(StringUtils.hasText(request.getDepAirportCode())
                ? request.getDepAirportCode().trim().toUpperCase(Locale.ROOT) : null);
        entity.setArrAirportCode(StringUtils.hasText(request.getArrAirportCode())
                ? request.getArrAirportCode().trim().toUpperCase(Locale.ROOT) : null);
        entity.setFlightCategory(StringUtils.hasText(request.getFlightCategory())
                ? request.getFlightCategory().trim().toUpperCase(Locale.ROOT) : "P");
        entity.setDefaultMaxWeight(scale3(request.getDefaultMaxWeight()));
        entity.setDefaultMaxVolume(scale3(resolveVolume(request.getDefaultMaxWeight(), request.getDefaultMaxVolume())));
        entity.setDefaultPassengerNum(request.getDefaultPassengerNum() != null ? request.getDefaultPassengerNum() : 0);
        entity.setDefaultBaggageWeight(scale3(zeroIfNull(request.getDefaultBaggageWeight())));
        entity.setDefaultBaggageVolume(scale3(zeroIfNull(request.getDefaultBaggageVolume())));
        entity.setStatus(StringUtils.hasText(request.getStatus()) ? request.getStatus().trim() : "NORMAL");
        if (id != null) {
            templateMapper.updateById(entity);
        } else {
            templateMapper.insert(entity);
        }
        return entity;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteTemplate(Long id) {
        FltAircraftPayloadTemplate entity = templateMapper.selectById(id);
        if (entity == null) {
            throw new BusinessException(404, "机型业载模板不存在");
        }
        templateMapper.deleteById(id);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public FltPayload savePayload(FlightDtos.PayloadSaveRequest request) {
        FltDynamicLeg leg = dynamicLegMapper.selectById(request.getDynamicLegId());
        if (leg == null) {
            throw new BusinessException(404, "航班动态航段不存在");
        }
        FltPayload entity = payloadMapper.selectOne(new LambdaQueryWrapper<FltPayload>()
                .eq(FltPayload::getDynamicLegId, request.getDynamicLegId())
                .last("LIMIT 1"));
        boolean isNew = entity == null;
        if (isNew) {
            entity = new FltPayload();
            entity.setTenantId(ServiceIdentityContext.requireTenantId());
            entity.setDynamicLegId(request.getDynamicLegId());
        }
        entity.setMaxWeight(scale3(request.getMaxWeight()));
        entity.setMaxVolume(scale3(resolveVolume(request.getMaxWeight(), request.getMaxVolume())));
        entity.setPassengerNum(request.getPassengerNum() != null ? request.getPassengerNum() : 0);
        entity.setBaggageWeight(scale3(zeroIfNull(request.getBaggageWeight())));
        entity.setBaggageVolume(scale3(zeroIfNull(request.getBaggageVolume())));
        entity.setSourceType(StringUtils.hasText(request.getSourceType())
                ? request.getSourceType().trim() : "PAYLOAD_INFO");
        if (isNew) {
            payloadMapper.insert(entity);
        } else {
            payloadMapper.updateById(entity);
        }
        return entity;
    }

    /** {@inheritDoc} */
    @Override
    public FlightDtos.PayloadResolveVO resolvePayload(Long dynamicLegId) {
        FltDynamicLeg leg = dynamicLegMapper.selectById(dynamicLegId);
        if (leg == null) {
            throw new BusinessException(404, "航班动态航段不存在");
        }

        // 一级：精确命中航班自身业载
        FltPayload direct = payloadMapper.selectOne(new LambdaQueryWrapper<FltPayload>()
                .eq(FltPayload::getDynamicLegId, dynamicLegId)
                .last("LIMIT 1"));
        if (direct != null) {
            return toResolveVO(dynamicLegId, direct.getMaxWeight(), direct.getMaxVolume(),
                    direct.getPassengerNum(), direct.getBaggageWeight(), direct.getBaggageVolume(),
                    direct.getSourceType());
        }

        // 二级：共享航站替换出发站二次回退
        String replaceAirport = airportService.resolveReplaceAirport(leg.getDepAirportCode());
        if (StringUtils.hasText(replaceAirport)) {
            FltDynamicLeg peerLeg = dynamicLegMapper.selectOne(new LambdaQueryWrapper<FltDynamicLeg>()
                    .eq(FltDynamicLeg::getCarrierCode, leg.getCarrierCode())
                    .eq(FltDynamicLeg::getFlightNo, leg.getFlightNo())
                    .eq(FltDynamicLeg::getFlightDate, leg.getFlightDate())
                    .eq(FltDynamicLeg::getDepAirportCode, replaceAirport)
                    .eq(FltDynamicLeg::getArrAirportCode, leg.getArrAirportCode())
                    .last("LIMIT 1"));
            if (peerLeg != null) {
                FltPayload peerPayload = payloadMapper.selectOne(new LambdaQueryWrapper<FltPayload>()
                        .eq(FltPayload::getDynamicLegId, peerLeg.getId())
                        .last("LIMIT 1"));
                if (peerPayload != null) {
                    return toResolveVO(dynamicLegId, peerPayload.getMaxWeight(), peerPayload.getMaxVolume(),
                            peerPayload.getPassengerNum(), peerPayload.getBaggageWeight(),
                            peerPayload.getBaggageVolume(), "SHARED_AIRPORT");
                }
            }
        }

        // 三级：机型业载模板回退（航线精确模板优先，其次机型通用模板）
        FltAircraftPayloadTemplate template = findTemplate(leg.getActype(),
                leg.getDepAirportCode(), leg.getArrAirportCode());
        if (template == null && StringUtils.hasText(replaceAirport)) {
            template = findTemplate(leg.getActype(), replaceAirport, leg.getArrAirportCode());
        }
        if (template != null) {
            return toResolveVO(dynamicLegId, template.getDefaultMaxWeight(), template.getDefaultMaxVolume(),
                    template.getDefaultPassengerNum(), template.getDefaultBaggageWeight(),
                    template.getDefaultBaggageVolume(), "TEMPLATE");
        }

        throw new BusinessException(404, "未找到航班业载及机型模板: actype=" + leg.getActype());
    }

    private FltAircraftPayloadTemplate findTemplate(String actype, String dep, String arr) {
        FltAircraftPayloadTemplate routeExact = templateMapper.selectOne(
                new LambdaQueryWrapper<FltAircraftPayloadTemplate>()
                        .eq(FltAircraftPayloadTemplate::getActype, actype)
                        .eq(FltAircraftPayloadTemplate::getDepAirportCode, dep)
                        .eq(FltAircraftPayloadTemplate::getArrAirportCode, arr)
                        .eq(FltAircraftPayloadTemplate::getStatus, "NORMAL")
                        .last("LIMIT 1"));
        if (routeExact != null) {
            return routeExact;
        }
        return templateMapper.selectOne(new LambdaQueryWrapper<FltAircraftPayloadTemplate>()
                .eq(FltAircraftPayloadTemplate::getActype, actype)
                .isNull(FltAircraftPayloadTemplate::getDepAirportCode)
                .isNull(FltAircraftPayloadTemplate::getArrAirportCode)
                .eq(FltAircraftPayloadTemplate::getStatus, "NORMAL")
                .last("LIMIT 1"));
    }

    private FlightDtos.PayloadResolveVO toResolveVO(Long legId, BigDecimal weight, BigDecimal volume,
                                                    Integer passengerNum, BigDecimal bagWeight,
                                                    BigDecimal bagVolume, String sourceType) {
        BigDecimal safeWeight = scale3(zeroIfNull(weight));
        BigDecimal safeVolume = scale3(resolveVolume(safeWeight, volume));
        return new FlightDtos.PayloadResolveVO(
                legId,
                safeWeight.toPlainString(),
                safeVolume.toPlainString(),
                passengerNum != null ? passengerNum : 0,
                scale3(zeroIfNull(bagWeight)).toPlainString(),
                scale3(zeroIfNull(bagVolume)).toPlainString(),
                sourceType);
    }

    private BigDecimal resolveVolume(BigDecimal maxWeight, BigDecimal maxVolume) {
        if (maxVolume != null && maxVolume.compareTo(BigDecimal.ZERO) > 0) {
            return maxVolume;
        }
        return zeroIfNull(maxWeight).multiply(VOLUME_FACTOR);
    }

    private BigDecimal scale3(BigDecimal value) {
        return value.setScale(3, RoundingMode.HALF_UP);
    }

    private BigDecimal zeroIfNull(BigDecimal value) {
        return value != null ? value : BigDecimal.ZERO;
    }
}
