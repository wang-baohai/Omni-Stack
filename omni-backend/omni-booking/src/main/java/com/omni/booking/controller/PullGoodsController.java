package com.omni.booking.controller;

import com.omni.booking.dto.BookingDownstreamDtos;
import com.omni.booking.dto.BookingExecutionDtos;
import com.omni.booking.service.CargoStockSimulatorService;
import com.omni.booking.service.PullGoodsService;
import com.omni.common.core.operlog.OperLog;
import com.omni.common.core.operlog.OperType;
import com.omni.common.core.result.PageResult;
import com.omni.common.core.result.R;
import com.omni.common.service.datascope.ServiceDataScope;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

/**
 * 货站拉货库存池与拉货补运控制器。
 *
 * @author Omni-Stack Team
 */
@Validated
@RestController
@RequestMapping("/api/booking")
@RequiredArgsConstructor
public class PullGoodsController {

    private final CargoStockSimulatorService stockSimulatorService;
    private final PullGoodsService pullGoodsService;

    /** 分页查询拉货库存板箱 */
    @PreAuthorize("hasAuthority('booking:pull-goods:list')")
    @ServiceDataScope(permissionCode = "booking:pull-goods:list")
    @GetMapping("/stock/ulds")
    public R<PageResult<BookingDownstreamDtos.CargoStockUldVO>> pageStock(
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) String depAirportCode,
            @RequestParam(required = false) String arrAirportCode,
            @RequestParam(required = false) String boardNo) {
        return R.ok(stockSimulatorService.pageStockUlds(pageNum, pageSize, depAirportCode, arrAirportCode, boardNo));
    }

    /** 手工/仿真录入货站拉货库存 */
    @PreAuthorize("hasAuthority('booking:pull-goods:save')")
    @ServiceDataScope(permissionCode = "booking:pull-goods:save")
    @OperLog(module = "拉货库存与补运", operType = OperType.CREATE)
    @PostMapping("/stock/ulds")
    public R<BookingDownstreamDtos.CargoStockUldVO> createStock(
            @Valid @RequestBody BookingDownstreamDtos.CreateCargoStockRequest request) {
        return R.ok(stockSimulatorService.createManualStock(request));
    }

    /** 从 SS 订舱一键模拟拉货入库 */
    @PreAuthorize("hasAuthority('booking:pull-goods:save')")
    @ServiceDataScope(permissionCode = "booking:pull-goods:save")
    @OperLog(module = "拉货库存与补运", operType = OperType.CREATE)
    @PostMapping("/stock/simulate-from-booking")
    public R<BookingDownstreamDtos.CargoStockUldVO> simulateFromBooking(
            @Valid @RequestBody BookingDownstreamDtos.SimulatePullFromBookingRequest request) {
        return R.ok(stockSimulatorService.simulatePullFromBooking(request));
    }

    /** 分页查询拉货补运明细 */
    @PreAuthorize("hasAuthority('booking:pull-goods:list')")
    @ServiceDataScope(permissionCode = "booking:pull-goods:list")
    @GetMapping("/pull-goods")
    public R<PageResult<BookingDownstreamDtos.PullGoodsItemVO>> pagePullGoods(
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) String repCarrierCode,
            @RequestParam(required = false) String repFlightNo,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate repFlightDate,
            @RequestParam(required = false) String awbNo) {
        return R.ok(pullGoodsService.pagePullGoods(pageNum, pageSize, repCarrierCode, repFlightNo, repFlightDate, awbNo));
    }

    /** 保存拉货补运记录 */
    @PreAuthorize("hasAuthority('booking:pull-goods:save')")
    @ServiceDataScope(permissionCode = "booking:pull-goods:save")
    @OperLog(module = "拉货库存与补运", operType = OperType.CREATE)
    @PostMapping("/pull-goods")
    public R<List<BookingDownstreamDtos.PullGoodsItemVO>> savePullGoods(
            @Valid @RequestBody BookingDownstreamDtos.SavePullGoodsRequest request) {
        return R.ok(pullGoodsService.savePullGoods(request));
    }

    /** 按 ULD 分组查询拉货补运（BULK 始终置底） */
    @PreAuthorize("hasAuthority('booking:pull-goods:list')")
    @ServiceDataScope(permissionCode = "booking:pull-goods:list")
    @GetMapping("/pull-goods/by-uld")
    public R<List<BookingExecutionDtos.PullGoodsUldGroupVO>> listGroupedByUld(
            @RequestParam(required = false) String depAirportCode,
            @RequestParam(required = false) String arrAirportCode,
            @RequestParam(required = false) String repCarrierCode,
            @RequestParam(required = false) String repFlightNo,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate repFlightDate) {
        return R.ok(pullGoodsService.listGroupedByUld(depAirportCode, arrAirportCode, repCarrierCode, repFlightNo, repFlightDate));
    }

    /** 删除拉货补运明细（若板箱空则自动清理板箱头） */
    @PreAuthorize("hasAuthority('booking:pull-goods:delete')")
    @ServiceDataScope(permissionCode = "booking:pull-goods:delete")
    @OperLog(module = "拉货库存与补运", operType = OperType.DELETE)
    @DeleteMapping("/pull-goods/{id}")
    public R<Void> deletePullGoods(@PathVariable @Positive Long id) {
        pullGoodsService.deletePullGoodsItem(id);
        return R.ok();
    }

    /** 按板箱号批量删除拉货补运并清理板箱头 */
    @PreAuthorize("hasAuthority('booking:pull-goods:delete')")
    @OperLog(module = "拉货库存与补运", operType = OperType.DELETE)
    @DeleteMapping("/pull-goods/by-board/{boardNo}")
    public R<Integer> deleteByBoardNo(@PathVariable String boardNo) {
        return R.ok(pullGoodsService.deleteByBoardNo(boardNo));
    }

    /** 按板箱与运单删除补运记录（无剩余明细自动删空 ULD 头） */
    @PreAuthorize("hasAuthority('booking:pull-goods:delete')")
    @OperLog(module = "拉货库存与补运", operType = OperType.DELETE)
    @DeleteMapping("/pull-goods/by-uld-awb")
    public R<Integer> deleteByUldAndAwb(@RequestParam @Positive Long uldId,
                                        @RequestParam String awbPrefix,
                                        @RequestParam String awbNo) {
        return R.ok(pullGoodsService.deleteByUldAndAwb(uldId, awbPrefix, awbNo));
    }
}
