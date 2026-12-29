package com.omni.flight.service;

import com.omni.common.core.result.PageResult;
import com.omni.flight.dto.FlightSeasonScrDtos;
import com.omni.flight.entity.FltScrLog;
import com.omni.flight.entity.FltSeason;
import com.omni.flight.entity.FltSeasonAirportScrVersion;
import com.omni.flight.entity.FltSeasonApply;
import com.omni.flight.entity.FltSeasonFlightTime;
import com.omni.flight.message.SsimScrMessage;

import java.math.BigDecimal;
import java.util.List;

/**
 * IATA 航季、航权、国内时刻与境外 SCR 双轨版本协调服务接口。
 *
 * @author Omni-Stack Team
 */
public interface FlightSeasonScrService {

    /** 查询航季列表 */
    List<FltSeason> listSeasons();

    /** 保存航季 */
    FltSeason saveSeason(Long id, FlightSeasonScrDtos.SeasonSaveRequest request);

    /** 自动按 IATA 规则（3月/10月最后周日）生成未来 3 年夏秋/冬春航季 */
    int autoGenerateSeasons(int yearsAhead);

    /** 查询指定航季航权列表 */
    List<FltSeasonApply> listApplies(String flightSession, String flightNo);

    /** 保存航权申请（含经停时刻） */
    FltSeasonApply saveApply(Long id, FlightSeasonScrDtos.SeasonApplySaveRequest request);

    /** 删除航权申请 */
    void deleteApply(Long id);

    /** 查询国内航班时刻列表 */
    List<FltSeasonFlightTime> listDomesticTimes(String flightSession, String flightCarrierNo);

    /** 保存国内航班时刻（含航段明细） */
    FltSeasonFlightTime saveDomesticTime(Long id, FlightSeasonScrDtos.DomesticFlightTimeSaveRequest request);

    /** 确认或撤回航季国内时刻 */
    int confirmDomesticSeason(String flightSession, boolean confirmed);

    /** 分页查询境外 SCR 记录（SAL 自动对比最新 SHL 版本标红 diff） */
    PageResult<FlightSeasonScrDtos.AirportScrVO> pageAirportScr(int pageNum, int pageSize,
                                                                String flightSession, String scrType,
                                                                String scrAirport, String isVersion,
                                                                String versionNo, String flightNo);

    /** 新增或更新境外 SCR 记录（变更动作 C 自动生成 C+R 报文对缓存） */
    FlightSeasonScrDtos.AirportScrVO saveAirportScr(Long id, FlightSeasonScrDtos.AirportScrSaveRequest request);

    /** 删除境外 SCR 记录 */
    void deleteAirportScr(Long id);

    /** 解析标准 SSIM/SCR 报文（可选直接落库并记录 flt_scr_log） */
    SsimScrMessage parseScrMessage(FlightSeasonScrDtos.ScrParseRequest request);

    /** 预览并发送 SCR 报文（更新发送状态并写 flt_scr_log） */
    String previewAndSendScr(FlightSeasonScrDtos.ScrSendRequest request, boolean doSend);

    /** 确认快照版本（IS_VERSION=Y，生成 {season}{scrType}{MMddHHmm}） */
    FltSeasonAirportScrVersion confirmVersion(String flightSession, String scrType, String remark);

    /** 导入历史快照版本覆盖当前操作态（IS_VERSION=N） */
    int importVersion(Long versionId);

    /** 查询版本列表 */
    List<FltSeasonAirportScrVersion> listVersions(String flightSession, String scrType);

    /** 按连飞航班号拆分 SCR（含 overDay 周班期循环移位） */
    List<FlightSeasonScrDtos.AirportScrVO> splitByFlightNo(Long scrId);

    /** 按周班期拆分 SCR */
    List<FlightSeasonScrDtos.AirportScrVO> splitByWeek(FlightSeasonScrDtos.ScrSplitWeekRequest request);

    /** 四阶段流转：SAL -> SRD */
    int salGenerateSrd(String flightSession);

    /** 四阶段流转：SRD -> HDB（过滤 actionRate >= minActionRate，默认 80%） */
    int srdGenerateHdb(String flightSession, BigDecimal minActionRate);

    /** 四阶段流转：HDB -> 次年同航季 SHL */
    int hdbGenerateNextShl(String flightSession);

    /** 一键生成 KPL 运行时刻库 */
    int autoGenerateKpl(String flightSession);

    /** 定时/手工由最新 SAL 快照生成 HDB 历史基准 */
    int autoGenerateHdb(String flightSession);

    /** 查询 SCR 报文收发审计日志 */
    List<FltScrLog> listScrLogs(String seasonCode, String applyAirport);
}
