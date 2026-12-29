package com.omni.booking.service;

import com.omni.booking.dto.BookingExecutionDtos;
import com.omni.common.core.result.PageResult;

import java.time.LocalDate;
import java.util.List;

/**
 * 超限大件货物管理服务接口（联动 omni-flight 舱门约束校验、共享 bkg_attachment 与 PDF 导出）。
 *
 * @author Omni-Stack Team
 */
public interface ExceedGoodsService {

    /** 分页查询超限货物 */
    PageResult<BookingExecutionDtos.ExceedGoodsVO> pageExceedGoods(int pageNum, int pageSize,
                                                                   String awbNo, String flightNo,
                                                                   LocalDate flightDate, String status);

    /** CBA 按航班关联查询超限货物清单 */
    List<BookingExecutionDtos.ExceedGoodsVO> listByFlight(String carrierCode, String flightNo, LocalDate flightDate);

    /** 根据运单号初始化超限货物表单（自动带出订舱航线/尺寸/首段航班及 omni-flight 舱门尺寸上限） */
    BookingExecutionDtos.ExceedGoodsInitVO loadInitByAwb(String awbPrefix, String awbNo);

    /** 保存或更新超限货物（自动调用 omni-flight 校验舱门宽高与关联 EXCEED_GOODS 附件） */
    BookingExecutionDtos.ExceedGoodsVO saveExceedGoods(Long id, BookingExecutionDtos.ExceedGoodsSaveRequest req);

    /** 删除超限货物并级联删除关联附件 */
    void deleteExceedGoods(Long id);

    /** 导出超限货物确认单 PDF */
    byte[] exportExceedGoodsPdf(Long id);
}
