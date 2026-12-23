package com.omni.master.controller;

import com.omni.common.core.operlog.OperLog;
import com.omni.common.core.operlog.OperType;
import com.omni.common.core.result.R;
import com.omni.master.dto.MasterRequests;
import com.omni.master.dto.MasterViews;
import com.omni.master.entity.MdPartnerLegalEntity;
import com.omni.master.service.PartnerLegalEntityService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import com.omni.common.service.datascope.ServiceDataScope;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 客商×我方法人×角色绑定控制器。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/master/partners/{partnerId}/legal-entities")
@RequiredArgsConstructor
public class PartnerLegalEntityController {

    private final PartnerLegalEntityService partnerLegalEntityService;

    /**
     * 查询伙伴的法人绑定列表。
     *
     * @param partnerId 伙伴 ID
     * @return 绑定列表
     */
    @ServiceDataScope(permissionCode = "master:partner:legal-entity:list")
    @GetMapping
    @PreAuthorize("hasAuthority('master:partner:legal-entity:list')")
    public R<List<MasterViews.PartnerLegalEntityVO>> list(@PathVariable @Positive Long partnerId) {
        return R.ok(partnerLegalEntityService.listByPartner(partnerId));
    }

    /**
     * 新增法人角色绑定。
     *
     * @param partnerId 伙伴 ID
     * @param request   绑定请求
     * @return 绑定详情
     */
    @ServiceDataScope(permissionCode = "master:partner:legal-entity:manage")
    @PostMapping
    @PreAuthorize("hasAuthority('master:partner:legal-entity:manage')")
    @OperLog(module = "主数据-客商法人绑定", operType = OperType.CREATE,
            entityClass = MdPartnerLegalEntity.class, idExpr = "#result.data.id")
    public R<MasterViews.PartnerLegalEntityVO> bind(@PathVariable @Positive Long partnerId,
                                                     @Valid @RequestBody MasterRequests.PartnerLegalEntityBindRequest request) {
        return R.ok(partnerLegalEntityService.bind(partnerId, request));
    }

    /**
     * 更新法人绑定。
     *
     * @param partnerId 伙伴 ID
     * @param bindingId 绑定 ID
     * @param request   更新请求
     * @return 绑定详情
     */
    @ServiceDataScope(permissionCode = "master:partner:legal-entity:manage")
    @PutMapping("/{bindingId}")
    @PreAuthorize("hasAuthority('master:partner:legal-entity:manage')")
    @OperLog(module = "主数据-客商法人绑定", operType = OperType.UPDATE,
            entityClass = MdPartnerLegalEntity.class, idExpr = "#bindingId")
    public R<MasterViews.PartnerLegalEntityVO> update(@PathVariable @Positive Long partnerId,
                                                       @PathVariable @Positive Long bindingId,
                                                       @Valid @RequestBody MasterRequests.PartnerLegalEntityUpdateRequest request) {
        return R.ok(partnerLegalEntityService.update(partnerId, bindingId, request));
    }

    /**
     * 启停法人合作状态。
     *
     * @param partnerId 伙伴 ID
     * @param bindingId 绑定 ID
     * @param request   状态请求
     * @return 绑定详情
     */
    @ServiceDataScope(permissionCode = "master:partner:legal-entity:manage")
    @PostMapping("/{bindingId}/status")
    @PreAuthorize("hasAuthority('master:partner:legal-entity:manage')")
    @OperLog(module = "主数据-客商法人绑定", operType = OperType.UPDATE,
            entityClass = MdPartnerLegalEntity.class, idExpr = "#bindingId")
    public R<MasterViews.PartnerLegalEntityVO> changeStatus(@PathVariable @Positive Long partnerId,
                                                             @PathVariable @Positive Long bindingId,
                                                             @Valid @RequestBody MasterRequests.PartnerLegalEntityStatusRequest request) {
        return R.ok(partnerLegalEntityService.changeCooperationStatus(
                partnerId, bindingId, request.getVersion(), request.getCooperationStatus()));
    }
}
