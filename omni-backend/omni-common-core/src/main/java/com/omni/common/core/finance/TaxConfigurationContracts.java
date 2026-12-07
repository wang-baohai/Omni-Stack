package com.omni.common.core.finance;

import com.omni.common.core.result.BusinessException;

import java.io.Serial;
import java.io.Serializable;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Objects;

/** 财务发布的外部税务配置版本及单据行估算快照。 */
public final class TaxConfigurationContracts {
    public static final String EVENT_TYPE = "finance.tax-configuration.published.v1";
    public static final String PRODUCER = "omni-finance";

    private TaxConfigurationContracts() {
    }

    /** 已批准的配置版本，比例以十进制字符串传输。 */
    public record Version(Long id, String providerCode, String externalConfigCode, String externalVersion,
                          String legalEntityCode, String currencyCode, String direction, String invoiceType,
                          String taxCode, String rate, LocalDate effectiveFrom, LocalDate effectiveThrough)
            implements Serializable {
        @Serial private static final long serialVersionUID = 1L;

        /** 日期是否在批准的生效窗口内。 */
        public boolean effectiveOn(LocalDate date) {
            return !date.isBefore(effectiveFrom) && !date.isAfter(effectiveThrough);
        }
    }

    /** 在配置发布的同一本地事务生成的 Outbox 消息。 */
    public record Published(String eventType, String producer, Long tenantId, Version configuration)
            implements Serializable {
        @Serial private static final long serialVersionUID = 1L;
    }

    /** 原单行金额和税额估算，正式回执另由 Finance 核对。 */
    public record Snapshot(Version configuration, String netAmount, String estimatedTaxAmount, String grossAmount)
            implements Serializable {
        @Serial private static final long serialVersionUID = 1L;

        /** 用本域金额及适用版本生成精确到分的行估算。 */
        public static Snapshot estimate(Version version, String entity, String currency, String direction,
                                        LocalDate date, BigDecimal lineNet) {
            if (version == null || !Objects.equals(entity, version.legalEntityCode())
                    || !Objects.equals(currency, version.currencyCode())
                    || !direction.equals(version.direction()) || !version.effectiveOn(date)) {
                throw new BusinessException(409, "税务配置未发布或不适用于本单法人、币种、来源和日期");
            }
            return withAmount(version, lineNet);
        }

        /** 补货等同源草稿继承原版本，并按新数量重新派生金额。 */
        public Snapshot withNetAmount(BigDecimal lineNet) {
            return withAmount(configuration, lineNet);
        }

        private static Snapshot withAmount(Version version, BigDecimal lineNet) {
            BigDecimal net = lineNet.setScale(2, RoundingMode.HALF_UP);
            BigDecimal tax = net.multiply(new BigDecimal(version.rate())).setScale(2, RoundingMode.HALF_UP);
            return new Snapshot(version, net.toPlainString(), tax.toPlainString(), net.add(tax).toPlainString());
        }
    }
}
