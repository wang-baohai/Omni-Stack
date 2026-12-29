package com.omni.booking.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.omni.booking.client.FlightInternalClient;
import com.omni.booking.client.InternalServiceContracts;
import com.omni.booking.dto.BookingDownstreamDtos;
import com.omni.booking.dto.BookingExecutionDtos;
import com.omni.booking.entity.BkgCargoStockAwb;
import com.omni.booking.entity.BkgCargoStockUld;
import com.omni.booking.entity.BkgPullGoodsItem;
import com.omni.booking.entity.BkgPullGoodsUld;
import com.omni.booking.mapper.BkgCargoStockAwbMapper;
import com.omni.booking.mapper.BkgCargoStockUldMapper;
import com.omni.booking.mapper.BkgPullGoodsItemMapper;
import com.omni.booking.mapper.BkgPullGoodsUldMapper;
import com.omni.booking.service.PullGoodsService;
import com.omni.booking.validation.FlightDepartureGuard;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.PageResult;
import com.omni.common.core.result.R;
import com.omni.common.service.identity.ServiceIdentityContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 拉货补运服务实现（WP-06 增强跨所有非 BULK 板同运单一致性、真实动态航线校验、BULK 置底分组与空 ULD 自动清理）。
 *
 * @author Omni-Stack Team
 */
@Service
public class PullGoodsServiceImpl implements PullGoodsService {

    private final BkgCargoStockUldMapper stockUldMapper;
    private final BkgCargoStockAwbMapper stockAwbMapper;
    private final BkgPullGoodsUldMapper pullGoodsUldMapper;
    private final BkgPullGoodsItemMapper pullGoodsItemMapper;
    private final FlightDepartureGuard flightDepartureGuard;
    private final FlightInternalClient flightInternalClient;

    /** 兼容既有单测 5 参构造 */
    public PullGoodsServiceImpl(BkgCargoStockUldMapper stockUldMapper,
                                BkgCargoStockAwbMapper stockAwbMapper,
                                BkgPullGoodsUldMapper pullGoodsUldMapper,
                                BkgPullGoodsItemMapper pullGoodsItemMapper,
                                FlightDepartureGuard flightDepartureGuard) {
        this(stockUldMapper, stockAwbMapper, pullGoodsUldMapper, pullGoodsItemMapper, flightDepartureGuard, null);
    }

    @Autowired
    public PullGoodsServiceImpl(BkgCargoStockUldMapper stockUldMapper,
                                BkgCargoStockAwbMapper stockAwbMapper,
                                BkgPullGoodsUldMapper pullGoodsUldMapper,
                                BkgPullGoodsItemMapper pullGoodsItemMapper,
                                FlightDepartureGuard flightDepartureGuard,
                                FlightInternalClient flightInternalClient) {
        this.stockUldMapper = stockUldMapper;
        this.stockAwbMapper = stockAwbMapper;
        this.pullGoodsUldMapper = pullGoodsUldMapper;
        this.pullGoodsItemMapper = pullGoodsItemMapper;
        this.flightDepartureGuard = flightDepartureGuard;
        this.flightInternalClient = flightInternalClient;
    }

    /** {@inheritDoc} */
    @Override
    public PageResult<BookingDownstreamDtos.PullGoodsItemVO> pagePullGoods(
            int pageNum, int pageSize, String repCarrierCode, String repFlightNo,
            LocalDate repFlightDate, String awbNo) {
        LambdaQueryWrapper<BkgPullGoodsItem> wrapper = new LambdaQueryWrapper<BkgPullGoodsItem>()
                .orderByDesc(BkgPullGoodsItem::getId);
        if (StringUtils.hasText(repCarrierCode)) {
            wrapper.eq(BkgPullGoodsItem::getRepCarrierCode, repCarrierCode.trim().toUpperCase(Locale.ROOT));
        }
        if (StringUtils.hasText(repFlightNo)) {
            wrapper.eq(BkgPullGoodsItem::getRepFlightNo, repFlightNo.trim().toUpperCase(Locale.ROOT));
        }
        if (repFlightDate != null) {
            wrapper.eq(BkgPullGoodsItem::getRepFlightDate, repFlightDate);
        }
        if (StringUtils.hasText(awbNo)) {
            wrapper.like(BkgPullGoodsItem::getAwbNo, awbNo.trim());
        }
        Page<BkgPullGoodsItem> page = pullGoodsItemMapper.selectPage(new Page<>(pageNum, pageSize), wrapper);
        List<BookingDownstreamDtos.PullGoodsItemVO> rows = page.getRecords().stream().map(this::toVO).toList();
        return new PageResult<>(rows, page.getTotal(), pageSize, pageNum);
    }

    /** {@inheritDoc} */
    @Override
    public List<BookingExecutionDtos.PullGoodsUldGroupVO> listGroupedByUld(
            String depAirportCode, String arrAirportCode, String repCarrierCode, String repFlightNo, LocalDate repFlightDate) {
        LambdaQueryWrapper<BkgPullGoodsItem> itemQuery = new LambdaQueryWrapper<BkgPullGoodsItem>()
                .orderByAsc(BkgPullGoodsItem::getBoardNo, BkgPullGoodsItem::getId);
        if (StringUtils.hasText(depAirportCode)) {
            itemQuery.eq(BkgPullGoodsItem::getDepAirportCode, depAirportCode.trim().toUpperCase(Locale.ROOT));
        }
        if (StringUtils.hasText(arrAirportCode)) {
            itemQuery.eq(BkgPullGoodsItem::getArrAirportCode, arrAirportCode.trim().toUpperCase(Locale.ROOT));
        }
        if (StringUtils.hasText(repCarrierCode)) {
            itemQuery.eq(BkgPullGoodsItem::getRepCarrierCode, repCarrierCode.trim().toUpperCase(Locale.ROOT));
        }
        if (StringUtils.hasText(repFlightNo)) {
            itemQuery.eq(BkgPullGoodsItem::getRepFlightNo, repFlightNo.trim().toUpperCase(Locale.ROOT));
        }
        if (repFlightDate != null) {
            itemQuery.eq(BkgPullGoodsItem::getRepFlightDate, repFlightDate);
        }
        List<BkgPullGoodsItem> items = pullGoodsItemMapper.selectList(itemQuery);
        if (items.isEmpty()) {
            return List.of();
        }
        Set<Long> uldIds = items.stream().map(BkgPullGoodsItem::getUldId).collect(Collectors.toSet());
        Map<Long, BkgPullGoodsUld> uldMap = pullGoodsUldMapper.selectBatchIds(uldIds).stream()
                .collect(Collectors.toMap(BkgPullGoodsUld::getId, u -> u, (a, b) -> a));

        Map<Long, List<BookingDownstreamDtos.PullGoodsItemVO>> grouped = new LinkedHashMap<>();
        for (BkgPullGoodsItem i : items) {
            grouped.computeIfAbsent(i.getUldId(), k -> new ArrayList<>()).add(toVO(i));
        }

        List<BookingExecutionDtos.PullGoodsUldGroupVO> result = new ArrayList<>();
        for (Map.Entry<Long, List<BookingDownstreamDtos.PullGoodsItemVO>> entry : grouped.entrySet()) {
            BkgPullGoodsUld uld = uldMap.get(entry.getKey());
            String boardNo = uld != null ? uld.getBoardNo() : entry.getValue().getFirst().boardNo();
            String uldType = uld != null ? uld.getUldType() : "BULK";
            boolean isBulk = "BULK".equalsIgnoreCase(uldType) || "BULK".equalsIgnoreCase(boardNo);
            result.add(new BookingExecutionDtos.PullGoodsUldGroupVO(
                    entry.getKey(), boardNo, uldType,
                    uld != null ? uld.getDepAirportCode() : entry.getValue().getFirst().depAirportCode(),
                    uld != null ? uld.getArrAirportCode() : entry.getValue().getFirst().arrAirportCode(),
                    isBulk, entry.getValue()));
        }
        // 非 BULK 板箱在前，BULK 散货始终置底
        result.sort(Comparator.comparing(BookingExecutionDtos.PullGoodsUldGroupVO::bulk)
                .thenComparing(BookingExecutionDtos.PullGoodsUldGroupVO::boardNo));
        return result;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public List<BookingDownstreamDtos.PullGoodsItemVO> savePullGoods(BookingDownstreamDtos.SavePullGoodsRequest req) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        BkgCargoStockUld stockUld = stockUldMapper.selectById(req.getStockUldId());
        if (stockUld == null) {
            throw new BusinessException(404, "拉货库存板箱不存在: " + req.getStockUldId());
        }

        List<BkgCargoStockAwb> stockAwbs = stockAwbMapper.selectList(new LambdaQueryWrapper<BkgCargoStockAwb>()
                .eq(BkgCargoStockAwb::getStockUldId, stockUld.getId()));
        Map<Long, BkgCargoStockAwb> stockAwbMap = new HashMap<>();
        for (BkgCargoStockAwb a : stockAwbs) {
            stockAwbMap.put(a.getId(), a);
        }

        boolean isBulk = "BULK".equalsIgnoreCase(stockUld.getUldType());

        BkgPullGoodsUld pullUld = pullGoodsUldMapper.selectOne(new LambdaQueryWrapper<BkgPullGoodsUld>()
                .eq(BkgPullGoodsUld::getBoardNo, stockUld.getBoardNo())
                .last("LIMIT 1"));
        if (pullUld == null) {
            pullUld = new BkgPullGoodsUld();
            pullUld.setTenantId(tenantId);
            pullUld.setBoardNo(stockUld.getBoardNo());
            pullUld.setUldType(stockUld.getUldType());
            pullUld.setBoardWeight(stockUld.getBoardWeight());
            pullUld.setDepAirportCode(stockUld.getDepAirportCode());
            pullUld.setArrAirportCode(stockUld.getArrAirportCode());
            pullGoodsUldMapper.insert(pullUld);
        }

        // 整板批量模式：校验所有运单起降站一致 + 目标补班航班真实飞经该航线
        if (req.isWholeBoardMode()) {
            String firstRoute = null;
            for (BookingDownstreamDtos.PullGoodsItemInput in : req.getItems()) {
                BkgCargoStockAwb awb = stockAwbMap.get(in.getStockAwbId());
                if (awb == null) {
                    throw new BusinessException(404, "库存运单不存在于指定板箱: " + in.getStockAwbId());
                }
                String route = awb.getDepAirportCode() + "-" + awb.getArrAirportCode();
                if (firstRoute == null) {
                    firstRoute = route;
                } else if (!firstRoute.equals(route)) {
                    throw new BusinessException(400, "整板批量补运要求板箱内所有运单起降站完全一致");
                }
                verifyDynamicFlightRouteExists(tenantId, in.getRepCarrierCode(), in.getRepFlightNo(),
                        in.getRepFlightDate(), awb.getDepAirportCode(), awb.getArrAirportCode());
            }
            pullGoodsItemMapper.delete(new LambdaQueryWrapper<BkgPullGoodsItem>()
                    .eq(BkgPullGoodsItem::getBoardNo, stockUld.getBoardNo()));
        }

        Map<Long, Integer> reqPiecesByAwb = new HashMap<>();
        Map<Long, BigDecimal> reqWeightByAwb = new HashMap<>();
        Map<String, String> awbFlightConsistency = new HashMap<>();
        Set<String> seenAwbRepFlights = new HashSet<>();

        List<BkgPullGoodsItem> toInsert = new ArrayList<>();
        for (BookingDownstreamDtos.PullGoodsItemInput in : req.getItems()) {
            BkgCargoStockAwb awb = stockAwbMap.get(in.getStockAwbId());
            if (awb == null) {
                throw new BusinessException(404, "库存运单不存在: " + in.getStockAwbId());
            }
            String repCarrier = in.getRepCarrierCode().trim().toUpperCase(Locale.ROOT);
            String repFltNo = in.getRepFlightNo().trim().toUpperCase(Locale.ROOT);
            LocalDate repDate = in.getRepFlightDate();

            // 1. 补运航班日期 >= 原航班日期
            if (repDate.isBefore(awb.getFlightDate())) {
                throw new BusinessException(400, "补运航班日期(" + repDate + ")不可早于原航班日期(" + awb.getFlightDate() + ")");
            }

            // 2. 补运目标航班未起飞
            verifyTargetFlightNotDeparted(tenantId, repCarrier, repFltNo, repDate,
                    awb.getDepAirportCode(), awb.getArrAirportCode());

            // 3. 单运单多班禁止同班重复
            String awbKey = awb.getAwbPrefix() + "-" + awb.getAwbNo();
            String repFlightKey = repCarrier + repFltNo + "/" + repDate;
            if (!req.isWholeBoardMode() && !seenAwbRepFlights.add(awbKey + "@" + repFlightKey)) {
                throw new BusinessException(400, "同一运单(" + awbKey + ")不允许重复补运至同一航班: " + repFlightKey);
            }

            // 4. 非 BULK 板箱：本板内 + 跨其它所有非 BULK 板箱同运单补运目标航班必须一致
            if (!isBulk) {
                String existingInBatch = awbFlightConsistency.putIfAbsent(awbKey, repFlightKey);
                if (existingInBatch != null && !existingInBatch.equals(repFlightKey)) {
                    throw new BusinessException(400, "非 BULK 板箱同一运单(" + awbKey + ")补运目标航班必须一致");
                }
                validateRepFlightsConsistentAcrossBoards(awb.getAwbPrefix(), awb.getAwbNo(), repFlightKey);
            }

            // 5. 补运总件重 <= 库存量
            int alreadyPcs = reqPiecesByAwb.getOrDefault(awb.getId(), 0);
            BigDecimal alreadyWeight = reqWeightByAwb.getOrDefault(awb.getId(), BigDecimal.ZERO);
            if (!req.isWholeBoardMode()) {
                List<BkgPullGoodsItem> existedList = pullGoodsItemMapper.selectList(
                        new LambdaQueryWrapper<BkgPullGoodsItem>()
                                .eq(BkgPullGoodsItem::getBoardNo, stockUld.getBoardNo())
                                .eq(BkgPullGoodsItem::getAwbPrefix, awb.getAwbPrefix())
                                .eq(BkgPullGoodsItem::getAwbNo, awb.getAwbNo()));
                for (BkgPullGoodsItem ex : existedList) {
                    alreadyPcs += ex.getRepPieces() != null ? ex.getRepPieces() : 0;
                    alreadyWeight = alreadyWeight.add(ex.getRepWeight() != null ? ex.getRepWeight() : BigDecimal.ZERO);
                }
            }
            int nextPcs = alreadyPcs + in.getRepPieces();
            BigDecimal nextWeight = alreadyWeight.add(in.getRepWeight());
            if (nextPcs > awb.getStockPieces() || nextWeight.compareTo(awb.getStockWeight()) > 0) {
                throw new BusinessException(400, "补运件数/重量超出库存上限: 运单 " + awbKey);
            }
            reqPiecesByAwb.put(awb.getId(), nextPcs);
            reqWeightByAwb.put(awb.getId(), nextWeight);

            BigDecimal fee = in.getFee() != null
                    ? in.getFee().setScale(4, RoundingMode.HALF_UP)
                    : in.getRepWeight().multiply(awb.getUnitPrice() != null ? awb.getUnitPrice() : BigDecimal.ZERO)
                    .setScale(4, RoundingMode.HALF_UP);

            BkgPullGoodsItem item = new BkgPullGoodsItem();
            item.setTenantId(tenantId);
            item.setUldId(pullUld.getId());
            item.setBoardNo(stockUld.getBoardNo());
            item.setResId(awb.getResId());
            item.setAwbPrefix(awb.getAwbPrefix());
            item.setAwbNo(awb.getAwbNo());
            item.setOrigCarrierCode(awb.getCarrierCode());
            item.setOrigFlightNo(awb.getFlightNo());
            item.setOrigFlightDate(awb.getFlightDate());
            item.setDepAirportCode(awb.getDepAirportCode());
            item.setArrAirportCode(awb.getArrAirportCode());
            item.setPieces(awb.getStockPieces());
            item.setWeight(awb.getStockWeight());
            item.setRepCarrierCode(repCarrier);
            item.setRepFlightNo(repFltNo);
            item.setRepFlightDate(repDate);
            item.setRepPieces(in.getRepPieces());
            item.setRepWeight(in.getRepWeight().setScale(3, RoundingMode.HALF_UP));
            item.setFee(fee);
            item.setDwTime(LocalDateTime.now());
            toInsert.add(item);
        }

        List<BookingDownstreamDtos.PullGoodsItemVO> saved = new ArrayList<>();
        for (BkgPullGoodsItem item : toInsert) {
            pullGoodsItemMapper.insert(item);
            saved.add(toVO(item));
        }
        return saved;
    }

    /** 跨所有非 BULK 板箱校验同一运单补运航班一致性 */
    private void validateRepFlightsConsistentAcrossBoards(String awbPrefix, String awbNo, String repFlightKey) {
        List<BkgPullGoodsItem> persistedSameAwb = pullGoodsItemMapper.selectList(
                new LambdaQueryWrapper<BkgPullGoodsItem>()
                        .eq(BkgPullGoodsItem::getAwbPrefix, awbPrefix)
                        .eq(BkgPullGoodsItem::getAwbNo, awbNo));
        if (persistedSameAwb.isEmpty()) {
            return;
        }
        for (BkgPullGoodsItem existed : persistedSameAwb) {
            if ("BULK".equalsIgnoreCase(existed.getBoardNo())) {
                continue;
            }
            BkgPullGoodsUld otherUld = existed.getUldId() != null ? pullGoodsUldMapper.selectById(existed.getUldId()) : null;
            if (otherUld != null && "BULK".equalsIgnoreCase(otherUld.getUldType())) {
                continue;
            }
            String existedKey = existed.getRepCarrierCode() + existed.getRepFlightNo() + "/" + existed.getRepFlightDate();
            if (!Objects.equals(existedKey, repFlightKey)) {
                throw new BusinessException(400, "非 BULK 板箱跨板一致性拦截：运单 " + awbPrefix + "-" + awbNo
                        + " 在板箱[" + existed.getBoardNo() + "]已补运至(" + existedKey + ")，不可跨板补运至(" + repFlightKey + ")");
            }
        }
    }

    /** 校验目标补班航班在 omni-flight 动态中真实飞经 (dep, arr) 且未取消 */
    private void verifyDynamicFlightRouteExists(Long tenantId, String carrier, String flightNo,
                                                LocalDate flightDate, String dep, String arr) {
        if (flightInternalClient == null) {
            return;
        }
        R<InternalServiceContracts.DynamicLegDTO> resp = flightInternalClient.getDynamicByKey(
                tenantId, tenantId, carrier.trim().toUpperCase(Locale.ROOT), flightNo.trim(),
                flightDate, dep.toUpperCase(Locale.ROOT), arr.toUpperCase(Locale.ROOT));
        if (resp == null || resp.getCode() != 200 || resp.getData() == null) {
            throw new BusinessException(400, "补运目标航班 " + carrier + flightNo + "/" + flightDate
                    + " 未飞经航段 " + dep + "-" + arr + "，禁止批量补运");
        }
        if ("CANCEL".equalsIgnoreCase(resp.getData().getFlightStatus())) {
            throw new BusinessException(400, "补运目标航班 " + carrier + flightNo + " 已取消，禁止补运");
        }
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deletePullGoodsItem(Long id) {
        BkgPullGoodsItem row = pullGoodsItemMapper.selectById(id);
        if (row == null) {
            throw new BusinessException(404, "拉货补运明细不存在: " + id);
        }
        pullGoodsItemMapper.deleteById(id);
        cleanupUldIfEmpty(row.getUldId());
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int deleteByBoardNo(String boardNo) {
        int removed = pullGoodsItemMapper.delete(new LambdaQueryWrapper<BkgPullGoodsItem>()
                .eq(BkgPullGoodsItem::getBoardNo, boardNo.trim()));
        pullGoodsUldMapper.delete(new LambdaQueryWrapper<BkgPullGoodsUld>()
                .eq(BkgPullGoodsUld::getBoardNo, boardNo.trim()));
        return removed;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public int deleteByUldAndAwb(Long uldId, String awbPrefix, String awbNo) {
        int removed = pullGoodsItemMapper.delete(new LambdaQueryWrapper<BkgPullGoodsItem>()
                .eq(BkgPullGoodsItem::getUldId, uldId)
                .eq(BkgPullGoodsItem::getAwbPrefix, awbPrefix.trim())
                .eq(BkgPullGoodsItem::getAwbNo, awbNo.trim()));
        cleanupUldIfEmpty(uldId);
        return removed;
    }

    private void cleanupUldIfEmpty(Long uldId) {
        if (uldId == null) {
            return;
        }
        Long remaining = pullGoodsItemMapper.selectCount(new LambdaQueryWrapper<BkgPullGoodsItem>()
                .eq(BkgPullGoodsItem::getUldId, uldId));
        if (remaining == null || remaining == 0) {
            pullGoodsUldMapper.deleteById(uldId);
        }
    }

    private void verifyTargetFlightNotDeparted(Long tenantId, String carrier, String flightNo,
                                               LocalDate flightDate, String dep, String arr) {
        if (flightDepartureGuard.isFlightDeparted(tenantId, carrier, flightNo, flightDate, dep, arr)) {
            throw new BusinessException(400, "补运目标航班(" + carrier + flightNo + "/" + flightDate + ")已起飞，禁止补运");
        }
    }

    private BookingDownstreamDtos.PullGoodsItemVO toVO(BkgPullGoodsItem i) {
        return new BookingDownstreamDtos.PullGoodsItemVO(
                i.getId(), i.getUldId(), i.getBoardNo(), i.getAwbPrefix(), i.getAwbNo(),
                i.getOrigCarrierCode(), i.getOrigFlightNo(), i.getOrigFlightDate(),
                i.getDepAirportCode(), i.getArrAirportCode(),
                i.getRepCarrierCode(), i.getRepFlightNo(), i.getRepFlightDate(),
                i.getRepPieces(),
                i.getRepWeight().setScale(3, RoundingMode.HALF_UP).toPlainString(),
                i.getFee().setScale(4, RoundingMode.HALF_UP).toPlainString(),
                i.getCreateTime());
    }
}
