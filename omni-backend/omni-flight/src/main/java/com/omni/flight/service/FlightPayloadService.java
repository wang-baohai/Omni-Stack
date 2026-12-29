package com.omni.flight.service;

import com.omni.flight.dto.FlightDtos;
import com.omni.flight.entity.FltAircraftPayloadTemplate;
import com.omni.flight.entity.FltPayload;

import java.util.List;

/**
 * 航班业载与机型业载模板服务接口。
 *
 * @author Omni-Stack Team
 */
public interface FlightPayloadService {

    /** 查询机型业载模板列表 */
    List<FltAircraftPayloadTemplate> listTemplates(String actype);

    /** 保存机型业载模板 */
    FltAircraftPayloadTemplate saveTemplate(Long id, FlightDtos.PayloadTemplateSaveRequest request);

    /** 删除机型业载模板 */
    void deleteTemplate(Long id);

    /** 保存或更新航班业载 */
    FltPayload savePayload(FlightDtos.PayloadSaveRequest request);

    /**
     * 按三级优先级解析航班业载：精确航班业载 → 共享航站同伴航班业载 → 机型模板（航线精确优先于通用）。
     *
     * @param dynamicLegId 航班动态航段 ID
     * @return 解析后的业载视图（十进制字符串）
     */
    FlightDtos.PayloadResolveVO resolvePayload(Long dynamicLegId);
}
