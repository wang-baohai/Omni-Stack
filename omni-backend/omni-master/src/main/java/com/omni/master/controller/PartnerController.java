package com.omni.master.controller;

import com.omni.common.core.operlog.OperLog;
import com.omni.common.core.operlog.OperType;
import com.omni.common.core.result.PageResult;
import com.omni.common.core.result.R;
import com.omni.master.dto.MasterRequests;
import com.omni.master.dto.MasterViews;
import com.omni.master.entity.MdPartner;
import com.omni.master.service.MasterDataService;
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

/**
 * 交易伙伴控制器。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/master/partners")
@RequiredArgsConstructor
public class PartnerController {

    private final MasterDataService masterDataService;

    /**
     * 分页查询伙伴。
     *
     * @param query 查询条件
     * @return 伙伴分页
     */
    @GetMapping("/list")
    @PreAuthorize("hasAuthority('master:partner:list')")
    public R<PageResult<MasterViews.PartnerVO>> list(@Valid MasterRequests.PartnerQuery query) {
        return R.ok(masterDataService.pagePartners(query));
    }

    /**
     * 查询伙伴详情。
     *
     * @param id 伙伴 ID
     * @return 伙伴详情
     */
    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('master:partner:list')")
    public R<MasterViews.PartnerVO> get(@PathVariable @Positive Long id) {
        return R.ok(masterDataService.getPartner(id));
    }

    /**
     * 新建伙伴。
     *
     * @param request 新建请求
     * @return 伙伴详情
     */
    @PostMapping
    @PreAuthorize("hasAuthority('master:partner:create')")
    @OperLog(module = "主数据-伙伴", operType = OperType.CREATE,
            entityClass = MdPartner.class, idExpr = "#result.data.id")
    public R<MasterViews.PartnerVO> create(@Valid @RequestBody MasterRequests.PartnerCreateRequest request) {
        return R.ok(masterDataService.createPartner(request));
    }

    /**
     * 修改伙伴。
     *
     * @param id      伙伴 ID
     * @param request 修改请求
     * @return 伙伴详情
     */
    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('master:partner:update')")
    @OperLog(module = "主数据-伙伴", operType = OperType.UPDATE,
            entityClass = MdPartner.class, idExpr = "#id")
    public R<MasterViews.PartnerVO> update(@PathVariable @Positive Long id,
                                           @Valid @RequestBody MasterRequests.PartnerUpdateRequest request) {
        return R.ok(masterDataService.updatePartner(id, request));
    }

    /**
     * 增加伙伴角色。
     *
     * @param id      伙伴 ID
     * @param request 角色请求
     * @return 伙伴详情
     */
    @PostMapping("/{id}/roles")
    @PreAuthorize("hasAuthority('master:partner:role')")
    @OperLog(module = "主数据-伙伴", operType = OperType.UPDATE,
            entityClass = MdPartner.class, idExpr = "#id")
    public R<MasterViews.PartnerVO> addRole(@PathVariable @Positive Long id,
                                            @Valid @RequestBody MasterRequests.PartnerRoleRequest request) {
        return R.ok(masterDataService.addPartnerRole(id, request));
    }
}
