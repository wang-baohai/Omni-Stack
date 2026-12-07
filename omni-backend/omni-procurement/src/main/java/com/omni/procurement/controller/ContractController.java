package com.omni.procurement.controller;

import com.omni.common.core.operlog.OperLog;
import com.omni.common.core.operlog.OperType;
import com.omni.common.core.result.R;
import com.omni.common.service.datascope.ServiceDataScope;
import com.omni.procurement.dto.ContractDtos;
import com.omni.procurement.entity.ProcContract;
import com.omni.procurement.service.ContractService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 采购合同控制器。
 *
 * @author Omni-Stack Team
 */
@RestController
@RequestMapping("/api/procurement/contract")
@RequiredArgsConstructor
public class ContractController {

    private final ContractService contractService;

    /**
     * 查询合同列表。
     *
     * @return 合同列表
     */
    @GetMapping("/list")
    @PreAuthorize("hasAuthority('procurement:purchase-order:list')")
    @ServiceDataScope(permissionCode = "procurement:purchase-order:list")
    public R<List<ContractDtos.ContractView>> list() {
        return R.ok(contractService.list());
    }

    /**
     * 查询合同详情。
     *
     * @param id 合同 ID
     * @return 合同视图
     */
    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('procurement:purchase-order:list')")
    @ServiceDataScope(permissionCode = "procurement:purchase-order:list")
    public R<ContractDtos.ContractView> get(@PathVariable @Positive Long id) {
        return R.ok(contractService.get(id));
    }

    /**
     * 创建合同。
     *
     * @param request 合同请求
     * @return 合同视图
     */
    @PostMapping
    @PreAuthorize("hasAuthority('procurement:purchase-order:create')")
    @OperLog(module = "采购合同", operType = OperType.CREATE,
            entityClass = ProcContract.class, idExpr = "#result.data.id")
    public R<ContractDtos.ContractView> create(
            @Valid @RequestBody ContractDtos.CreateRequest request) {
        return R.ok(contractService.create(request));
    }
}
