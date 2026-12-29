package com.omni.booking.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

/**
 * 订舱与舱位控制领域默认业务参数配置。
 *
 * @author Omni-Stack Team
 */
@Data
@ConfigurationProperties(prefix = "omni.booking")
public class BookingProperties {

    /** 始发站默认开售小时数。 */
    private int originSaleHours = 120;

    /** 中转/国内站默认开售小时数。 */
    private int transferSaleHours = 168;

    /** 国际站默认开售小时数。 */
    private int interSaleHours = 336;

    /** 每日自动任务生成未来舱位的天数。 */
    private int generateSaleDays = 14;

    /** 订舱开始默认提前天数。 */
    private int bookingBeginDays = 7;

    /** 默认自动生成 112 与 SPA 基础销售政策的承运人清单。 */
    private List<String> bookFlightCarriers = List.of("MU", "CK", "FM", "KN");

    /** 航班收益看板默认展示的后续同航线航班数量。 */
    private int flightRevenueShowCount = 10;

    /** 本地附件存储根目录（容器持久化卷）。 */
    private String attachmentStorageDir = "/data/omni-booking/files";

    /** 单个附件允许的最大字节数（默认 10MB）。 */
    private long maxAttachmentBytes = 10L * 1024 * 1024;
}
