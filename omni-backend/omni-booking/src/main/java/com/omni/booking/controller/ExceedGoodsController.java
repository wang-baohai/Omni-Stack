package com.omni.booking.controller;

import com.omni.booking.dto.BookingExecutionDtos;
import com.omni.booking.service.ExceedGoodsService;
import com.omni.common.core.operlog.OperLog;
import com.omni.common.core.operlog.OperType;
import com.omni.common.core.result.PageResult;
import com.omni.common.core.result.R;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

/**
 * 超限大件货物管理控制器（联动 omni-flight 舱门约束校验与 PDF 导出）。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/booking/exceed-goods")
@RequiredArgsConstructor
public class ExceedGoodsController {

    private final ExceedGoodsService exceedGoodsService;

    /** 分页查询超限货物 */
    @PreAuthorize("hasAuthority('booking:exceed:list')")
    @GetMapping
    public R<PageResult<BookingExecutionDtos.ExceedGoodsVO>> page(
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) String awbNo,
            @RequestParam(required = false) String flightNo,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate flightDate,
            @RequestParam(required = false) String status) {
        return R.ok(exceedGoodsService.pageExceedGoods(pageNum, pageSize, awbNo, flightNo, flightDate, status));
    }

    /** CBA 按航班关联查询超限货物 */
    @PreAuthorize("hasAuthority('booking:exceed:list')")
    @GetMapping("/by-flight")
    public R<List<BookingExecutionDtos.ExceedGoodsVO>> byFlight(
            @RequestParam @NotBlank String carrierCode,
            @RequestParam @NotBlank String flightNo,
            @RequestParam @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate flightDate) {
        return R.ok(exceedGoodsService.listByFlight(carrierCode, flightNo, flightDate));
    }

    /** 按运单号初始化超限货物表单（带出航线与舱门约束） */
    @PreAuthorize("hasAuthority('booking:exceed:list')")
    @GetMapping("/load-init")
    public R<BookingExecutionDtos.ExceedGoodsInitVO> loadInit(
            @RequestParam @NotBlank String awbPrefix,
            @RequestParam @NotBlank String awbNo) {
        return R.ok(exceedGoodsService.loadInitByAwb(awbPrefix, awbNo));
    }

    /** 新增超限货物 */
    @PreAuthorize("hasAuthority('booking:exceed:write')")
    @OperLog(module = "超限货物管理", operType = OperType.CREATE)
    @PostMapping
    public R<BookingExecutionDtos.ExceedGoodsVO> create(
            @Valid @RequestBody BookingExecutionDtos.ExceedGoodsSaveRequest req) {
        return R.ok(exceedGoodsService.saveExceedGoods(null, req));
    }

    /** 更新超限货物 */
    @PreAuthorize("hasAuthority('booking:exceed:write')")
    @OperLog(module = "超限货物管理", operType = OperType.UPDATE)
    @PutMapping("/{id}")
    public R<BookingExecutionDtos.ExceedGoodsVO> update(
            @PathVariable @Positive Long id,
            @Valid @RequestBody BookingExecutionDtos.ExceedGoodsSaveRequest req) {
        return R.ok(exceedGoodsService.saveExceedGoods(id, req));
    }

    /** 删除超限货物（级联删附件） */
    @PreAuthorize("hasAuthority('booking:exceed:write')")
    @OperLog(module = "超限货物管理", operType = OperType.DELETE)
    @DeleteMapping("/{id}")
    public R<Void> delete(@PathVariable @Positive Long id) {
        exceedGoodsService.deleteExceedGoods(id);
        return R.ok();
    }

    /** 导出超限货物确认单 PDF */
    @PreAuthorize("hasAuthority('booking:exceed:list')")
    @GetMapping("/{id}/pdf")
    public ResponseEntity<byte[]> exportPdf(@PathVariable @Positive Long id) {
        byte[] pdf = exceedGoodsService.exportExceedGoodsPdf(id);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_PDF);
        headers.setContentDisposition(ContentDisposition.attachment()
                .filename("exceed-goods-" + id + ".pdf", StandardCharsets.UTF_8)
                .build());
        return ResponseEntity.ok().headers(headers).body(pdf);
    }
}
