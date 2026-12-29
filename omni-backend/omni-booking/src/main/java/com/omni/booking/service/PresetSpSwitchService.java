package com.omni.booking.service;

import com.omni.booking.dto.BookingSpaceDtos;
import com.omni.booking.entity.BkgPresetSpSwitchDetail;

import java.time.LocalDate;
import java.util.List;

/**
 * 预设销售开关与工作流审批服务接口。
 *
 * @author Omni-Stack Team
 */
public interface PresetSpSwitchService {

    /** 查询预设销售开关列表（含明细） */
    List<BookingSpaceDtos.PresetSpSwitchVO> listPresets(String depAirportCode, String status);

    /** 保存草稿或更新预设销售开关 */
    BookingSpaceDtos.PresetSpSwitchVO savePreset(Long id, BookingSpaceDtos.PresetSpSwitchSaveRequest request);

    /** 删除预设销售开关 */
    void deletePreset(Long id);

    /** 提交预设销售开关进入工作流审批（SPACE_PRESET_SWITCH） */
    BookingSpaceDtos.PresetSpSwitchVO submitApproval(Long id);

    /** 工作流审批完成回调（APPROVED / REJECTED） */
    void handleWorkflowCompleted(Long presetId, String result);

    /**
     * 按（承运人、航班号、日期、起降站、班期、适用类型）查询已审批通过的最新预设开关明细。
     * 航班级优先于航段级，同组取审批时间最新，按 salesPolicyCode 去重。
     */
    List<BkgPresetSpSwitchDetail> findLatestApprovedDetails(String carrierCode, String flightNo,
                                                            LocalDate flightDate, String depAirportCode,
                                                            String arrAirportCode, String applyType);
}
