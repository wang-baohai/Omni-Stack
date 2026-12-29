package com.omni.booking.service;

import com.omni.booking.dto.BookingSpaceDtos;
import com.omni.booking.entity.BkgApproveRule;
import com.omni.booking.entity.BkgAutoConfirmRule;
import com.omni.booking.entity.BkgCharterCabin;
import com.omni.booking.entity.BkgEmbargoRule;

import java.time.LocalDate;
import java.util.List;

/**
 * 订舱规则中心服务接口（禁运、包舱、自动批复规则与航站批舱细则）。
 *
 * @author Omni-Stack Team
 */
public interface BookingRuleService {

    // ---------- 禁运规则 ----------
    List<BkgEmbargoRule> listEmbargoRules();
    BkgEmbargoRule saveEmbargoRule(Long id, BookingSpaceDtos.EmbargoRuleSaveRequest request);
    void deleteEmbargoRule(Long id);
    /** 校验是否命中生效禁运规则，命中则抛出 400 业务异常 */
    void doMatchEmbargo(BookingSpaceDtos.EmbargoMatchQuery query);

    // ---------- 包舱配置 ----------
    List<BkgCharterCabin> listCharterCabins();
    BkgCharterCabin saveCharterCabin(Long id, BookingSpaceDtos.CharterCabinSaveRequest request);
    void deleteCharterCabin(Long id);
    /** 判断航班在指定日期是否为包舱航班（用于豁免普通航线批复权限） */
    boolean isCharterFlight(String carrierCode, String flightNo, String depAirportCode,
                            String arrAirportCode, LocalDate flightDate);

    // ---------- 自动批复规则 ----------
    List<BkgApproveRule> listApproveRules();
    BkgApproveRule saveApproveRule(Long id, BookingSpaceDtos.ApproveRuleSaveRequest request);
    void deleteApproveRule(Long id);
    /** 按日期/起降站/销售政策/客货机类型与优先级查询启用的自动批复规则 */
    List<BkgApproveRule> findMatchingApproveRules(String depAirportCode, String arrAirportCode,
                                                  String flightCategory, String salesPolicyCode,
                                                  String di, LocalDate flightDate);

    // ---------- 航站自动批舱细则 ----------
    List<BkgAutoConfirmRule> listAutoConfirmRules();
    BkgAutoConfirmRule saveAutoConfirmRule(Long id, BookingSpaceDtos.AutoConfirmRuleSaveRequest request);
    void deleteAutoConfirmRule(Long id);
    /** 查询启用的航站自动批舱细则（按优先级升序） */
    List<BkgAutoConfirmRule> findMatchingAutoConfirmRules(String depAirportCode, String arrAirportCode,
                                                          LocalDate flightDate);
}
