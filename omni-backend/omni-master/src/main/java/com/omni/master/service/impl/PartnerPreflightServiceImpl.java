package com.omni.master.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.omni.common.core.partner.EnterpriseProfile;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.master.dto.MasterRequests;
import com.omni.master.dto.MasterViews;
import com.omni.master.entity.MdPartner;
import com.omni.master.entity.MdSourceMapping;
import com.omni.master.mapper.MdPartnerMapper;
import com.omni.master.mapper.MdSourceMappingMapper;
import com.omni.master.service.PartnerPreflightService;
import com.omni.common.core.partner.EnterpriseVerifyProvider;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 客商建档预判重与工商核验服务实现。
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PartnerPreflightServiceImpl implements PartnerPreflightService {

    private final MdPartnerMapper partnerMapper;
    private final MdSourceMappingMapper sourceMappingMapper;
    private final EnterpriseVerifyProvider enterpriseVerifyProvider;

    /** {@inheritDoc} */
    @Override
    public List<EnterpriseProfile> suggest(String keyword) {
        if (!StringUtils.hasText(keyword) || enterpriseVerifyProvider == null) {
            return List.of();
        }
        List<EnterpriseProfile> suggestions = enterpriseVerifyProvider.searchSuggestions(keyword.trim());
        return suggestions == null ? List.of() : suggestions;
    }

    /** {@inheritDoc} */
    @Override
    public EnterpriseProfile verify(String creditCode) {
        if (!StringUtils.hasText(creditCode) || enterpriseVerifyProvider == null) {
            return null;
        }
        return enterpriseVerifyProvider.verifyByCreditCode(creditCode);
    }

    /** {@inheritDoc} */
    @Override
    public MasterViews.PartnerPreflightResultVO preflightDuplicate(
            MasterRequests.PartnerPreflightRequest request) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        List<MasterViews.PartnerPreflightHitVO> hits = new ArrayList<>();
        Set<Long> hitPartnerIds = new LinkedHashSet<>();
        String creditCode = normalizeCreditCode(request.getCreditCode());
        if (creditCode != null) {
            List<MdPartner> codeOwners = partnerMapper.selectList(new LambdaQueryWrapper<MdPartner>()
                    .eq(MdPartner::getTenantId, tenantId)
                    .apply("UPPER(TRIM(credit_code)) = {0}", creditCode));
            for (MdPartner partner : codeOwners) {
                hits.add(hit("CREDIT_CODE", partner, "BLOCK",
                        "统一社会信用代码已存在，禁止重复建档"));
                hitPartnerIds.add(partner.getId());
            }
        }
        if (StringUtils.hasText(request.getName())) {
            String name = request.getName().trim();
            String escapedName = escapeLike(name);
            List<MdPartner> nameOwners = partnerMapper.selectList(new LambdaQueryWrapper<MdPartner>()
                    .eq(MdPartner::getTenantId, tenantId)
                    .and(wrapper -> wrapper.eq(MdPartner::getNormalizedName, normalizeName(name))
                            .or().like(MdPartner::getPartnerName, escapedName))
                    .last("LIMIT 10"));
            for (MdPartner partner : nameOwners) {
                if (!hitPartnerIds.add(partner.getId())) {
                    continue;
                }
                hits.add(hit("NAME", partner, "WARN", "已存在同名或相似名称客商，请确认是否重复建档"));
            }
        }
        if (StringUtils.hasText(request.getShortName())) {
            String shortName = escapeLike(request.getShortName().trim());
            List<MdPartner> shortNameOwners = partnerMapper.selectList(new LambdaQueryWrapper<MdPartner>()
                    .eq(MdPartner::getTenantId, tenantId)
                    .like(MdPartner::getShortName, shortName)
                    .last("LIMIT 10"));
            for (MdPartner partner : shortNameOwners) {
                if (!hitPartnerIds.add(partner.getId())) {
                    continue;
                }
                hits.add(hit("SHORT_NAME", partner, "WARN", "已存在相同简称客商，请确认是否重复建档"));
            }
        }
        attachSourceMappings(tenantId, hits);
        boolean blocked = hits.stream().anyMatch(item -> "BLOCK".equals(item.getConflictLevel()));
        String conflictLevel = blocked ? "BLOCK" : hits.isEmpty() ? "NONE" : "WARN";
        List<EnterpriseProfile> suggestions = StringUtils.hasText(request.getName())
                ? suggest(request.getName())
                : StringUtils.hasText(request.getShortName())
                ? suggest(request.getShortName()) : List.of();
        EnterpriseProfile verified = creditCode == null ? null : verify(creditCode);
        log.info("客商建档预判重完成: tenantId={}, conflictLevel={}, hits={}",
                tenantId, conflictLevel, hits.size());
        return MasterViews.PartnerPreflightResultVO.builder()
                .conflictLevel(conflictLevel)
                .allowSubmit(!blocked)
                .hits(hits)
                .suggestions(suggestions)
                .verifiedProfile(verified)
                .build();
    }

    private void attachSourceMappings(Long tenantId, List<MasterViews.PartnerPreflightHitVO> hits) {
        if (hits.isEmpty()) {
            return;
        }
        Set<Long> partnerIds = new LinkedHashSet<>();
        hits.forEach(hit -> partnerIds.add(hit.getPartnerId()));
        List<MdSourceMapping> mappings = sourceMappingMapper.selectList(new LambdaQueryWrapper<MdSourceMapping>()
                .eq(MdSourceMapping::getTenantId, tenantId)
                .eq(MdSourceMapping::getTargetType, "PARTNER")
                .in(MdSourceMapping::getTargetId, partnerIds));
        Map<Long, List<String>> byPartner = new HashMap<>();
        for (MdSourceMapping mapping : mappings) {
            byPartner.computeIfAbsent(mapping.getTargetId(), key -> new ArrayList<>())
                    .add(mapping.getSourceDomain() + ":" + mapping.getSourceType() + ":" + mapping.getSourceId());
        }
        for (MasterViews.PartnerPreflightHitVO hit : hits) {
            hit.setSourceMappings(byPartner.getOrDefault(hit.getPartnerId(), List.of()));
        }
    }

    private MasterViews.PartnerPreflightHitVO hit(String hitType, MdPartner partner,
                                                  String conflictLevel, String reason) {
        return MasterViews.PartnerPreflightHitVO.builder()
                .hitType(hitType)
                .partnerId(partner.getId())
                .partnerCode(partner.getPartnerCode())
                .maskedName(maskName(partner.getPartnerName()))
                .maskedCreditCode(maskCreditCode(partner.getCreditCode()))
                .conflictLevel(conflictLevel)
                .reason(reason)
                .sourceMappings(List.of())
                .build();
    }

    private String normalizeCreditCode(String creditCode) {
        if (!StringUtils.hasText(creditCode)) {
            return null;
        }
        return creditCode.replaceAll("\\s+", "").toUpperCase(Locale.ROOT);
    }

    private String escapeLike(String value) {
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private String normalizeName(String name) {
        return name == null ? "" : name.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", "");
    }

    private String maskName(String name) {
        if (!StringUtils.hasText(name)) {
            return null;
        }
        if (name.length() <= 2) {
            return name.charAt(0) + "**";
        }
        return name.substring(0, 2) + "****" + name.substring(name.length() - 1);
    }

    private String maskCreditCode(String creditCode) {
        if (!StringUtils.hasText(creditCode)) {
            return null;
        }
        if (creditCode.length() <= 8) {
            return "****";
        }
        return creditCode.substring(0, 4) + "****" + creditCode.substring(creditCode.length() - 4);
    }
}
