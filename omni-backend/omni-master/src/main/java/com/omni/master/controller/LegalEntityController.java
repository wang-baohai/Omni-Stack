package com.omni.master.controller;

import com.omni.common.core.operlog.OperLog;
import com.omni.common.core.operlog.OperType;
import com.omni.common.core.result.PageResult;
import com.omni.common.core.result.R;
import com.omni.master.dto.MasterRequests;
import com.omni.master.dto.MasterViews;
import com.omni.master.entity.MdLegalEntity;
import com.omni.master.service.LegalEntityService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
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
 * ERP 法人管理控制器。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/master/legal-entities")
@RequiredArgsConstructor
public class LegalEntityController {

    private final LegalEntityService legalEntityService;

    /**
     * 分页查询法人。
     *
     * @param query 查询条件
     * @return 法人分页
     */
    @GetMapping("/list")
    @PreAuthorize("hasAuthority('master:legal-entity:list')")
    public R<PageResult<MasterViews.LegalEntityVO>> list(@Valid MasterRequests.LegalEntityQuery query) {
        return R.ok(legalEntityService.page(query));
    }

    /**
     * 查询当前用户授权范围内的法人。
     *
     * @return 授权法人列表
     */
    @GetMapping("/authorized")
    @PreAuthorize("hasAuthority('master:legal-entity:summary')")
    public R<List<MasterViews.AuthorizedEntityVO>> authorized() {
        return R.ok(legalEntityService.authorized());
    }

    /**
     * 查询法人详情。
     *
     * @param id 法人 ID
     * @return 法人详情
     */
    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('master:legal-entity:list')")
    public R<MasterViews.LegalEntityVO> get(@PathVariable @Positive Long id) {
        return R.ok(legalEntityService.get(id));
    }

    /**
     * 新建法人。
     *
     * @param request 新建请求
     * @return 法人详情
     */
    @PostMapping
    @PreAuthorize("hasAuthority('master:legal-entity:create')")
    @OperLog(module = "主数据-法人", operType = OperType.CREATE,
            entityClass = MdLegalEntity.class, idExpr = "#result.data.id")
    public R<MasterViews.LegalEntityVO> create(
            @Valid @RequestBody MasterRequests.LegalEntityCreateRequest request) {
        return R.ok(legalEntityService.create(request));
    }

    /**
     * 修改法人。
     *
     * @param id      法人 ID
     * @param request 修改请求
     * @return 法人详情
     */
    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('master:legal-entity:update')")
    @OperLog(module = "主数据-法人", operType = OperType.UPDATE,
            entityClass = MdLegalEntity.class, idExpr = "#id")
    public R<MasterViews.LegalEntityVO> update(
            @PathVariable @Positive Long id,
            @Valid @RequestBody MasterRequests.LegalEntityUpdateRequest request) {
        return R.ok(legalEntityService.update(id, request));
    }

    /**
     * 建立组织与法人的映射。
     *
     * @param request 映射请求
     * @return 映射结果
     */
    @PostMapping("/mappings")
    @PreAuthorize("hasAuthority('master:legal-entity:mapping')")
    @OperLog(module = "主数据-法人", operType = OperType.UPDATE,
            entityClass = MdLegalEntity.class, idExpr = "#request.legalEntityId")
    public R<MasterViews.OrgMappingVO> mapOrg(
            @Valid @RequestBody MasterRequests.OrgMappingRequest request) {
        return R.ok(legalEntityService.mapOrg(request));
    }
}
