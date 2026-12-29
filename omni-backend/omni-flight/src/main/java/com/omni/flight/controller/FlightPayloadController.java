package com.omni.flight.controller;

import com.omni.common.core.operlog.OperLog;
import com.omni.common.core.operlog.OperType;
import com.omni.common.core.result.R;
import com.omni.flight.dto.FlightDtos;
import com.omni.flight.entity.FltAircraftPayloadTemplate;
import com.omni.flight.entity.FltPayload;
import com.omni.flight.service.FlightPayloadService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 航班业载与机型业载模板控制器。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/flight/payloads")
@RequiredArgsConstructor
public class FlightPayloadController {

    private final FlightPayloadService payloadService;

    /** 查询机型业载模板列表 */
    @PreAuthorize("hasAuthority('flight:schedule:list')")
    @GetMapping("/templates")
    public R<List<FltAircraftPayloadTemplate>> listTemplates(@RequestParam(required = false) String actype) {
        return R.ok(payloadService.listTemplates(actype));
    }

    /** 新增机型业载模板 */
    @PreAuthorize("hasAuthority('flight:airport:write')")
    @OperLog(module = "机型业载模板", operType = OperType.CREATE, entityClass = FltAircraftPayloadTemplate.class, idExpr = "#result.data.id")
    @PostMapping("/templates")
    public R<FltAircraftPayloadTemplate> createTemplate(@Valid @RequestBody FlightDtos.PayloadTemplateSaveRequest request) {
        return R.ok(payloadService.saveTemplate(null, request));
    }

    /** 更新机型业载模板 */
    @PreAuthorize("hasAuthority('flight:airport:write')")
    @OperLog(module = "机型业载模板", operType = OperType.UPDATE, entityClass = FltAircraftPayloadTemplate.class, idExpr = "#id")
    @PutMapping("/templates/{id}")
    public R<FltAircraftPayloadTemplate> updateTemplate(@PathVariable @Positive Long id,
                                                        @Valid @RequestBody FlightDtos.PayloadTemplateSaveRequest request) {
        return R.ok(payloadService.saveTemplate(id, request));
    }

    /** 删除机型业载模板 */
    @PreAuthorize("hasAuthority('flight:airport:write')")
    @OperLog(module = "机型业载模板", operType = OperType.DELETE, entityClass = FltAircraftPayloadTemplate.class, idExpr = "#id")
    @DeleteMapping("/templates/{id}")
    public R<Void> deleteTemplate(@PathVariable @Positive Long id) {
        payloadService.deleteTemplate(id);
        return R.ok();
    }

    /** 保存或更新航班精确业载 */
    @PreAuthorize("hasAuthority('flight:schedule:update')")
    @OperLog(module = "航班业载维护", operType = OperType.UPDATE, entityClass = FltPayload.class, idExpr = "#result.data.id")
    @PostMapping
    public R<FltPayload> savePayload(@Valid @RequestBody FlightDtos.PayloadSaveRequest request) {
        return R.ok(payloadService.savePayload(request));
    }

    /** 按三级策略解析指定动态航段的可用业载 */
    @PreAuthorize("hasAuthority('flight:schedule:list')")
    @GetMapping("/resolve/{dynamicLegId}")
    public R<FlightDtos.PayloadResolveVO> resolvePayload(@PathVariable @Positive Long dynamicLegId) {
        return R.ok(payloadService.resolvePayload(dynamicLegId));
    }
}
