package com.omni.flight.service;

import com.omni.flight.dto.FlightDtos;
import com.omni.flight.entity.FltTransitConnectRule;

import java.util.List;

/**
 * 中转衔接规则服务接口。
 *
 * @author Omni-Stack Team
 */
public interface FlightTransitRuleService {

    /** 查询中转衔接规则列表 */
    List<FltTransitConnectRule> listRules(String airportCode);

    /** 保存中转衔接规则 */
    FltTransitConnectRule saveRule(Long id, FlightDtos.TransitRuleSaveRequest request);

    /** 删除中转衔接规则 */
    void deleteRule(Long id);

    /** 校验多航段顺序中转衔接时间是否满足规则 */
    FlightDtos.TransitValidateResult validateTransitConnections(List<FlightDtos.TransitLegItem> legs);
}
