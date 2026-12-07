package com.omni.master.controller;

import com.omni.common.core.operlog.OperLog;
import com.omni.common.core.operlog.OperType;
import com.omni.common.core.result.R;
import com.omni.master.dto.MasterRequests;
import com.omni.master.dto.MasterViews;
import com.omni.master.entity.MdSourceMapping;
import com.omni.master.service.MasterDataService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 旧来源映射与复核控制器。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/master/source-mappings")
@RequiredArgsConstructor
public class SourceMappingController {

    private final MasterDataService masterDataService;

    /**
     * 批量导入旧来源。
     *
     * @param request 导入请求
     * @return 导入结果
     */
    @PostMapping("/import")
    @PreAuthorize("hasAuthority('master:mapping:import')")
    @OperLog(module = "主数据-来源映射", operType = OperType.IMPORT,
            entityClass = MdSourceMapping.class)
    public R<MasterViews.ImportResultVO> importSources(
            @Valid @RequestBody MasterRequests.SourceImportRequest request) {
        return R.ok(masterDataService.importSources(request));
    }

    /**
     * 查询复核记录。
     *
     * @param status 状态，可为空
     * @return 复核列表
     */
    @GetMapping("/reviews")
    @PreAuthorize("hasAuthority('master:mapping:review')")
    public R<List<MasterViews.MatchReviewVO>> reviews(
            @RequestParam(required = false) String status) {
        return R.ok(masterDataService.listReviews(status));
    }

    /**
     * 处理复核记录。
     *
     * @param id      复核 ID
     * @param request 处理请求
     * @return 复核结果
     */
    @PostMapping("/reviews/{id}/resolve")
    @PreAuthorize("hasAuthority('master:mapping:review')")
    @OperLog(module = "主数据-来源映射", operType = OperType.UPDATE,
            entityClass = MdSourceMapping.class, idExpr = "#id")
    public R<MasterViews.MatchReviewVO> resolve(
            @PathVariable @Positive Long id,
            @Valid @RequestBody MasterRequests.ReviewResolveRequest request) {
        return R.ok(masterDataService.resolveReview(id, request));
    }

    /**
     * 按来源键解析映射。
     *
     * @param domain   来源域
     * @param type     来源类型
     * @param sourceId 来源 ID
     * @return 映射
     */
    @GetMapping("/resolve")
    @PreAuthorize("hasAuthority('master:mapping:resolve')")
    public R<MasterViews.SourceMappingVO> resolveSource(
            @RequestParam String domain,
            @RequestParam String type,
            @RequestParam String sourceId) {
        return R.ok(masterDataService.resolveSource(domain, type, sourceId));
    }
}
