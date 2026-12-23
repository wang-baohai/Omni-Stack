package com.omni.master.controller;

import com.omni.common.core.operlog.OperLog;
import com.omni.common.core.operlog.OperType;
import com.omni.common.core.result.PageResult;
import com.omni.common.core.result.R;
import com.omni.master.dto.MasterRequests;
import com.omni.master.dto.MasterViews;
import com.omni.master.entity.MdPartnerGroup;
import com.omni.master.service.PartnerGroupService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 客商集团/关联群组控制器。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/master/partner-groups")
@RequiredArgsConstructor
public class PartnerGroupController {

    private final PartnerGroupService partnerGroupService;

    /** 分页查询群组。 */
    @GetMapping("/list")
    @PreAuthorize("hasAuthority('master:partner:group:list')")
    public R<PageResult<MasterViews.PartnerGroupVO>> list(@Valid MasterRequests.PartnerGroupQuery query) {
        return R.ok(partnerGroupService.pageGroups(query));
    }

    /** 查询群组详情。 */
    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('master:partner:group:list')")
    public R<MasterViews.PartnerGroupVO> get(@PathVariable @Positive Long id) {
        return R.ok(partnerGroupService.getGroup(id));
    }

    /** 按伙伴查询所属群组列表。 */
    @GetMapping("/by-partner/{partnerId}")
    @PreAuthorize("hasAuthority('master:partner:group:list')")
    public R<List<MasterViews.PartnerGroupVO>> listByPartner(@PathVariable @Positive Long partnerId) {
        return R.ok(partnerGroupService.listGroupsByPartner(partnerId));
    }

    /** 新建群组。 */
    @PostMapping
    @PreAuthorize("hasAuthority('master:partner:group:manage')")
    @OperLog(module = "主数据-客商群组", operType = OperType.CREATE,
            entityClass = MdPartnerGroup.class, idExpr = "#result.data.id")
    public R<MasterViews.PartnerGroupVO> create(@Valid @RequestBody MasterRequests.PartnerGroupRequest request) {
        return R.ok(partnerGroupService.createGroup(request));
    }

    /** 编辑群组。 */
    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('master:partner:group:manage')")
    @OperLog(module = "主数据-客商群组", operType = OperType.UPDATE,
            entityClass = MdPartnerGroup.class, idExpr = "#id")
    public R<MasterViews.PartnerGroupVO> update(@PathVariable @Positive Long id,
                                                 @Valid @RequestBody MasterRequests.PartnerGroupRequest request) {
        return R.ok(partnerGroupService.updateGroup(id, request));
    }

    /** 新增成员。 */
    @PostMapping("/{id}/members")
    @PreAuthorize("hasAuthority('master:partner:group:manage')")
    @OperLog(module = "主数据-客商群组", operType = OperType.UPDATE,
            entityClass = MdPartnerGroup.class, idExpr = "#id")
    public R<MasterViews.PartnerGroupVO> addMember(@PathVariable @Positive Long id,
                                                    @Valid @RequestBody MasterRequests.PartnerGroupMemberRequest request) {
        return R.ok(partnerGroupService.addMember(id, request));
    }

    /** 移除成员。 */
    @DeleteMapping("/{id}/members/{partnerId}")
    @PreAuthorize("hasAuthority('master:partner:group:manage')")
    @OperLog(module = "主数据-客商群组", operType = OperType.DELETE,
            entityClass = MdPartnerGroup.class, idExpr = "#id")
    public R<MasterViews.PartnerGroupVO> removeMember(@PathVariable @Positive Long id,
                                                       @PathVariable @Positive Long partnerId) {
        return R.ok(partnerGroupService.removeMember(id, partnerId));
    }
}
