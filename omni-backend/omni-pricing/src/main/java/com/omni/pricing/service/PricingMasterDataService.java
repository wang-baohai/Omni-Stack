package com.omni.pricing.service;

import com.omni.common.core.result.PageResult;
import com.omni.pricing.dto.PricingMasterDataDtos;
import com.omni.pricing.entity.PrcAgentMinCharge;
import com.omni.pricing.entity.PrcLineMinWeight;

import java.util.List;

/**
 * 运价计费参数主数据服务接口（重量等级/密度比、ULD 基重与留痕、航线最低重、代理最低运费）。
 *
 * @author Omni-Stack Team
 */
public interface PricingMasterDataService {

    /** 分页查询重量等级/密度比模板（含明细） */
    PageResult<PricingMasterDataDtos.WeightLevelDetailVO> pageWeightLevels(int pageNum, int pageSize, String levelType, String di);

    /** 保存重量等级/密度比模板（校验分界点唯一与权重顺序） */
    PricingMasterDataDtos.WeightLevelDetailVO saveWeightLevel(Long id, PricingMasterDataDtos.WeightLevelSaveRequest request);

    /** 删除重量等级/密度比模板 */
    void deleteWeightLevel(Long id);

    /** 分页查询 ULD 集装器基重标准 */
    PageResult<PricingMasterDataDtos.UldBaseWeightVO> pageUldBaseWeights(int pageNum, int pageSize, String uldType, String di);

    /** 保存 ULD 基重标准并自动写入变更留痕日志 */
    PricingMasterDataDtos.UldBaseWeightVO saveUldBaseWeight(Long id, PricingMasterDataDtos.UldBaseWeightSaveRequest request);

    /** 删除 ULD 基重标准 */
    void deleteUldBaseWeight(Long id);

    /** 查询指定 ULD 基重的变更留痕历史 */
    List<PricingMasterDataDtos.UldBaseWeightLogVO> listUldBaseWeightLogs(Long uldBaseWeightId);

    /** 分页查询航线最低计费重量 */
    PageResult<PrcLineMinWeight> pageLineMinWeights(int pageNum, int pageSize, String origin, String dest);

    /** 保存航线最低计费重量 */
    PrcLineMinWeight saveLineMinWeight(Long id, PricingMasterDataDtos.LineMinWeightSaveRequest request);

    /** 删除航线最低计费重量 */
    void deleteLineMinWeight(Long id);

    /** 分页查询代理人最低运费 */
    PageResult<PrcAgentMinCharge> pageAgentMinCharges(int pageNum, int pageSize, String agentSixCode, String origin, String dest);

    /** 保存代理人最低运费 */
    PrcAgentMinCharge saveAgentMinCharge(Long id, PricingMasterDataDtos.AgentMinChargeSaveRequest request);

    /** 删除代理人最低运费 */
    void deleteAgentMinCharge(Long id);
}
