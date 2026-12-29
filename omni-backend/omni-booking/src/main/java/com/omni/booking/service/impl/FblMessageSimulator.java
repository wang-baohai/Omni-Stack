package com.omni.booking.service.impl;

import com.omni.booking.entity.BkgCbaPublish;
import com.omni.booking.entity.BkgCbaPublishContent;
import com.omni.booking.entity.BkgCbaPublishLeg;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/**
 * IATA Cargo-IMP FBL/4（Freight Booked List）标准文本报文生成器（严格跳过无运单号占位单，支持逐航段生成）。
 *
 * @author Omni-Stack Team
 */
@Component
public class FblMessageSimulator {

    private static final DateTimeFormatter IATA_DAY_MON = DateTimeFormatter.ofPattern("ddMMM", Locale.ENGLISH);

    /**
     * 生成完整多航段 IATA Cargo-IMP FBL/4 报文（自动跳过无运单号占位记录）。
     */
    public String buildFblMessage(BkgCbaPublish publish,
                                  List<BkgCbaPublishLeg> legs,
                                  List<BkgCbaPublishContent> contents) {
        StringBuilder sb = new StringBuilder();
        appendHeader(sb, publish);
        for (BkgCbaPublishLeg leg : legs) {
            appendLegBlock(sb, leg, contents);
        }
        appendFooter(sb, publish);
        return sb.toString();
    }

    /**
     * 生成单航段 IATA Cargo-IMP FBL/4 报文（逐航段发送专用，严格跳过无运单号占位记录）。
     */
    public String buildSingleLegFblMessage(BkgCbaPublish publish,
                                           BkgCbaPublishLeg leg,
                                           List<BkgCbaPublishContent> contents) {
        StringBuilder sb = new StringBuilder();
        appendHeader(sb, publish);
        appendLegBlock(sb, leg, contents);
        appendFooter(sb, publish);
        return sb.toString();
    }

    private void appendHeader(StringBuilder sb, BkgCbaPublish publish) {
        String iataDate = publish.getFlightDate().format(IATA_DAY_MON).toUpperCase(Locale.ENGLISH);
        sb.append("FBL/4\n");
        sb.append(publish.getPublishCount()).append("/")
                .append(publish.getCarrierCode().toUpperCase(Locale.ROOT))
                .append(publish.getFlightNo().toUpperCase(Locale.ROOT)).append("/")
                .append(iataDate).append("/")
                .append(publish.getAirportCode().toUpperCase(Locale.ROOT));
        if (StringUtils.hasText(publish.getActype())) {
            sb.append("/").append(publish.getActype().toUpperCase(Locale.ROOT));
        }
        sb.append("\n");
    }

    private void appendLegBlock(StringBuilder sb, BkgCbaPublishLeg leg, List<BkgCbaPublishContent> contents) {
        sb.append(leg.getDestiAirportCode().toUpperCase(Locale.ROOT)).append("\n");
        // 严格过滤无运单号占位单，严禁向机场货站发送无主单号记录
        List<BkgCbaPublishContent> legContents = contents.stream()
                .filter(c -> StringUtils.hasText(c.getAwbNo()))
                .filter(c -> leg.getId() == null
                        ? leg.getDestiAirportCode().equalsIgnoreCase(c.getDest())
                        : leg.getId().equals(c.getLegId()))
                .toList();
        if (legContents.isEmpty()) {
            sb.append("NIL\n");
            return;
        }
        for (BkgCbaPublishContent item : legContents) {
            String prefix = StringUtils.hasText(item.getAwbPrefix()) ? item.getAwbPrefix() : "112";
            String awbNo = item.getAwbNo().trim();
            String desc = StringUtils.hasText(item.getCargoDesc())
                    ? item.getCargoDesc().replace("\n", " ").trim() : "CONSOL";
            if (desc.length() > 15) {
                desc = desc.substring(0, 15);
            }
            BigDecimal w = item.getCfmWeight() != null ? item.getCfmWeight().setScale(1, RoundingMode.HALF_UP) : BigDecimal.ZERO;
            BigDecimal v = item.getCfmVolume() != null ? item.getCfmVolume().setScale(2, RoundingMode.HALF_UP) : BigDecimal.ZERO;
            sb.append(prefix).append("-").append(awbNo)
                    .append(item.getOrigin().toUpperCase(Locale.ROOT))
                    .append(item.getDest().toUpperCase(Locale.ROOT))
                    .append("/T").append(item.getCfmPieces() != null ? item.getCfmPieces() : 0)
                    .append("K").append(w.toPlainString())
                    .append("MC").append(v.toPlainString())
                    .append("/").append(desc.toUpperCase(Locale.ROOT));
            if (StringUtils.hasText(item.getSphcd())) {
                sb.append("/").append(item.getSphcd().replace(",", "/").toUpperCase(Locale.ROOT));
            }
            sb.append("\n");
        }
    }

    private void appendFooter(StringBuilder sb, BkgCbaPublish publish) {
        if (StringUtils.hasText(publish.getFlightRemark())) {
            sb.append("OSI/").append(publish.getFlightRemark().trim()).append("\n");
        }
        sb.append("LAST");
    }
}
