package com.omni.booking.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.omni.booking.client.FlightInternalClient;
import com.omni.booking.client.InternalServiceContracts;
import com.omni.booking.dto.BookingCoreDtos;
import com.omni.booking.dto.BookingExecutionDtos;
import com.omni.booking.entity.BkgAttachment;
import com.omni.booking.entity.BkgExceedGoods;
import com.omni.booking.entity.BkgReservation;
import com.omni.booking.entity.BkgSegment;
import com.omni.booking.mapper.BkgAttachmentMapper;
import com.omni.booking.mapper.BkgExceedGoodsMapper;
import com.omni.booking.mapper.BkgReservationMapper;
import com.omni.booking.mapper.BkgSegmentMapper;
import com.omni.booking.service.ExceedGoodsService;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.PageResult;
import com.omni.common.core.result.R;
import com.omni.common.service.identity.ServiceIdentityContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;

/**
 * 超限大件货物管理服务实现。
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ExceedGoodsServiceImpl implements ExceedGoodsService {

    public static final String REC_TYPE_EXCEED_GOODS = "EXCEED_GOODS";

    private final BkgExceedGoodsMapper exceedGoodsMapper;
    private final BkgReservationMapper reservationMapper;
    private final BkgSegmentMapper segmentMapper;
    private final BkgAttachmentMapper attachmentMapper;
    private final FlightInternalClient flightInternalClient;

    /** {@inheritDoc} */
    @Override
    public PageResult<BookingExecutionDtos.ExceedGoodsVO> pageExceedGoods(int pageNum, int pageSize,
                                                                          String awbNo, String flightNo,
                                                                          LocalDate flightDate, String status) {
        LambdaQueryWrapper<BkgExceedGoods> w = new LambdaQueryWrapper<BkgExceedGoods>()
                .orderByDesc(BkgExceedGoods::getId);
        if (StringUtils.hasText(awbNo)) {
            w.like(BkgExceedGoods::getAwbNo, awbNo.trim());
        }
        if (StringUtils.hasText(flightNo)) {
            w.like(BkgExceedGoods::getFlightNo, flightNo.trim());
        }
        if (flightDate != null) {
            w.eq(BkgExceedGoods::getFlightDate, flightDate);
        }
        if (StringUtils.hasText(status)) {
            w.eq(BkgExceedGoods::getStatus, upper(status));
        }
        Page<BkgExceedGoods> page = exceedGoodsMapper.selectPage(new Page<>(pageNum, pageSize), w);
        List<BookingExecutionDtos.ExceedGoodsVO> rows = page.getRecords().stream().map(this::toVO).toList();
        return new PageResult<>(rows, page.getTotal(), pageSize, pageNum);
    }

    /** {@inheritDoc} */
    @Override
    public List<BookingExecutionDtos.ExceedGoodsVO> listByFlight(String carrierCode, String flightNo, LocalDate flightDate) {
        return exceedGoodsMapper.selectList(new LambdaQueryWrapper<BkgExceedGoods>()
                        .eq(BkgExceedGoods::getCarrierCode, upper(carrierCode))
                        .eq(BkgExceedGoods::getFlightNo, flightNo.trim())
                        .eq(BkgExceedGoods::getFlightDate, flightDate)
                        .orderByDesc(BkgExceedGoods::getId))
                .stream().map(this::toVO).toList();
    }

    /** {@inheritDoc} */
    @Override
    public BookingExecutionDtos.ExceedGoodsInitVO loadInitByAwb(String awbPrefix, String awbNo) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        BkgReservation res = reservationMapper.selectOne(new LambdaQueryWrapper<BkgReservation>()
                .eq(BkgReservation::getAwbPrefix, awbPrefix.trim())
                .eq(BkgReservation::getAwbNo, awbNo.trim())
                .last("LIMIT 1"));
        if (res == null) {
            throw new BusinessException(404, "未找到对应运单的订舱记录: " + awbPrefix + "-" + awbNo);
        }
        List<BkgSegment> segs = segmentMapper.selectList(new LambdaQueryWrapper<BkgSegment>()
                .eq(BkgSegment::getResId, res.getId())
                .ne(BkgSegment::getStatus, "UU")
                .orderByAsc(BkgSegment::getId));
        BkgSegment first = segs.isEmpty() ? null : segs.getFirst();
        String actype = first != null ? first.getActype() : null;
        InternalServiceContracts.ActypeConstraintsDTO constraints = fetchActypeConstraints(tenantId, actype);

        return new BookingExecutionDtos.ExceedGoodsInitVO(
                res.getAwbPrefix(), res.getAwbNo(), res.getId(),
                res.getOrigin(), res.getTransfer1(), res.getTransfer2(), res.getTransfer3(), res.getDest(),
                first != null ? first.getCarrierCode() : null,
                first != null ? first.getFlightNo() : null,
                first != null ? first.getFlightDate() : null,
                actype, res.getDimsDesc(),
                constraints != null ? constraints.getMaxDoorWidthCm() : null,
                constraints != null ? constraints.getMaxDoorHeightCm() : null,
                constraints != null ? constraints.getMaxFloorAffordability() : null);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public BookingExecutionDtos.ExceedGoodsVO saveExceedGoods(Long id, BookingExecutionDtos.ExceedGoodsSaveRequest req) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        BkgExceedGoods entity = id != null ? exceedGoodsMapper.selectById(id) : new BkgExceedGoods();
        if (entity == null) {
            throw new BusinessException(404, "超限货物记录不存在: " + id);
        }
        if (id == null) {
            entity.setTenantId(tenantId);
        }
        entity.setAwbPrefix(req.getAwbPrefix().trim());
        entity.setAwbNo(req.getAwbNo().trim());
        entity.setResId(req.getResId());
        entity.setOrigin(upper(req.getOrigin()));
        entity.setTransfer1(upperOrNull(req.getTransfer1()));
        entity.setTransfer2(upperOrNull(req.getTransfer2()));
        entity.setTransfer3(upperOrNull(req.getTransfer3()));
        entity.setDest(upper(req.getDest()));
        entity.setCarrierCode(upper(req.getCarrierCode()));
        entity.setFlightNo(req.getFlightNo().trim());
        entity.setFlightDate(req.getFlightDate());
        entity.setActype(upperOrNull(req.getActype()));
        entity.setDimsDesc(req.getDimsDesc());
        entity.setSingleMaxWeight(req.getSingleMaxWeight());
        entity.setLengthCm(req.getLengthCm());
        entity.setWidthCm(req.getWidthCm());
        entity.setHeightCm(req.getHeightCm());
        entity.setIfOpen(req.getIfOpen() != null ? req.getIfOpen() : 0);
        entity.setStatus(StringUtils.hasText(req.getStatus()) ? upper(req.getStatus()) : "UNDO");
        entity.setRemark(req.getRemark());

        // 实时联动 omni-flight 货舱门物理约束校验
        evaluateDoorConstraints(tenantId, entity);

        if (id != null) {
            exceedGoodsMapper.updateById(entity);
        } else {
            exceedGoodsMapper.insert(entity);
        }

        // 绑定共享 bkg_attachment(rec_type='EXCEED_GOODS', rec_id=entity.id)
        if (req.getAttachmentUploadIds() != null && attachmentMapper != null) {
            for (String uploadId : req.getAttachmentUploadIds()) {
                if (!StringUtils.hasText(uploadId)) {
                    continue;
                }
                BkgAttachment att = attachmentMapper.selectOne(new LambdaQueryWrapper<BkgAttachment>()
                        .eq(BkgAttachment::getUploadId, uploadId.trim())
                        .last("LIMIT 1"));
                if (att != null) {
                    att.setRecType(REC_TYPE_EXCEED_GOODS);
                    att.setRecId(entity.getId());
                    attachmentMapper.updateById(att);
                }
            }
        }
        return toVO(entity);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteExceedGoods(Long id) {
        if (exceedGoodsMapper.selectById(id) == null) {
            throw new BusinessException(404, "超限货物记录不存在: " + id);
        }
        if (attachmentMapper != null) {
            attachmentMapper.delete(new LambdaQueryWrapper<BkgAttachment>()
                    .eq(BkgAttachment::getRecType, REC_TYPE_EXCEED_GOODS)
                    .eq(BkgAttachment::getRecId, id));
        }
        exceedGoodsMapper.deleteById(id);
    }

    /** {@inheritDoc} */
    @Override
    public byte[] exportExceedGoodsPdf(Long id) {
        BkgExceedGoods e = exceedGoodsMapper.selectById(id);
        if (e == null) {
            throw new BusinessException(404, "超限货物记录不存在: " + id);
        }
        String text = "EXCEED GOODS SHEET | AWB: " + e.getAwbPrefix() + "-" + e.getAwbNo()
                + " | FLT: " + e.getCarrierCode() + e.getFlightNo() + " " + e.getFlightDate()
                + " | ROUTE: " + e.getOrigin() + "-" + e.getDest()
                + " | ACTYPE: " + (e.getActype() != null ? e.getActype() : "-")
                + " | DIMS: " + (e.getLengthCm() != null ? e.getLengthCm() : "-")
                + "x" + (e.getWidthCm() != null ? e.getWidthCm() : "-")
                + "x" + (e.getHeightCm() != null ? e.getHeightCm() : "-") + "cm"
                + " | DOOR_OK: " + (Integer.valueOf(1).equals(e.getDoorCheckPassed()) ? "PASS" : "WARN");
        return buildMinimalPdf(text);
    }

    private void evaluateDoorConstraints(Long tenantId, BkgExceedGoods entity) {
        if (!StringUtils.hasText(entity.getActype())) {
            entity.setDoorCheckPassed(1);
            entity.setDoorCheckMessage("未指定机型，跳过舱门物理尺寸自动校核");
            return;
        }
        InternalServiceContracts.ActypeConstraintsDTO c = fetchActypeConstraints(tenantId, entity.getActype());
        if (c == null) {
            entity.setDoorCheckPassed(1);
            entity.setDoorCheckMessage("机型 " + entity.getActype() + " 暂无舱门约束主数据");
            return;
        }
        StringBuilder warn = new StringBuilder();
        if (entity.getWidthCm() != null && StringUtils.hasText(c.getMaxDoorWidthCm())) {
            BigDecimal maxW = new BigDecimal(c.getMaxDoorWidthCm());
            if (entity.getWidthCm().compareTo(maxW) > 0) {
                warn.append("货物宽度(").append(entity.getWidthCm()).append("cm)超出机型最大舱门宽(").append(maxW).append("cm); ");
            }
        }
        if (entity.getHeightCm() != null && StringUtils.hasText(c.getMaxDoorHeightCm())) {
            BigDecimal maxH = new BigDecimal(c.getMaxDoorHeightCm());
            if (entity.getHeightCm().compareTo(maxH) > 0) {
                warn.append("货物高度(").append(entity.getHeightCm()).append("cm)超出机型最大舱门高(").append(maxH).append("cm); ");
            }
        }
        if (warn.isEmpty()) {
            entity.setDoorCheckPassed(1);
            entity.setDoorCheckMessage("舱门尺寸校验通过 (最大宽 " + c.getMaxDoorWidthCm() + "cm × 高 " + c.getMaxDoorHeightCm() + "cm)");
        } else {
            entity.setDoorCheckPassed(0);
            entity.setDoorCheckMessage(warn.toString().trim());
        }
    }

    private InternalServiceContracts.ActypeConstraintsDTO fetchActypeConstraints(Long tenantId, String actype) {
        if (!StringUtils.hasText(actype) || flightInternalClient == null) {
            return null;
        }
        try {
            R<InternalServiceContracts.ActypeConstraintsDTO> r =
                    flightInternalClient.getActypeConstraints(tenantId, tenantId, upper(actype));
            return (r != null && r.getCode() == 200) ? r.getData() : null;
        } catch (Exception ex) {
            log.warn("查询机型舱门约束降级: actype={}, err={}", actype, ex.getMessage());
            return null;
        }
    }

    /** 生成标准单页 PDF 1.4 字节流（零第三方依赖） */
    public static byte[] buildMinimalPdf(String asciiLine) {
        String safe = asciiLine.replaceAll("[^\\x20-\\x7E]", "?")
                .replace("\\", "\\\\").replace("(", "\\(").replace(")", "\\)");
        String stream = "BT /F1 11 Tf 40 760 Td (" + safe + ") Tj ET";
        StringBuilder pdf = new StringBuilder();
        pdf.append("%PDF-1.4\n");
        pdf.append("1 0 obj << /Type /Catalog /Pages 2 0 R >> endobj\n");
        pdf.append("2 0 obj << /Type /Pages /Kids [3 0 R] /Count 1 >> endobj\n");
        pdf.append("3 0 obj << /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Contents 4 0 R /Resources << /Font << /F1 5 0 R >> >> >> endobj\n");
        pdf.append("4 0 obj << /Length ").append(stream.length()).append(" >> stream\n").append(stream).append("\nendstream endobj\n");
        pdf.append("5 0 obj << /Type /Font /Subtype /Type1 /BaseFont /Helvetica >> endobj\n");
        pdf.append("trailer << /Root 1 0 R >>\n%%EOF\n");
        return pdf.toString().getBytes(StandardCharsets.US_ASCII);
    }

    private BookingExecutionDtos.ExceedGoodsVO toVO(BkgExceedGoods e) {
        List<BookingCoreDtos.AttachmentVO> atts = attachmentMapper == null ? List.of()
                : attachmentMapper.selectList(new LambdaQueryWrapper<BkgAttachment>()
                        .eq(BkgAttachment::getRecType, REC_TYPE_EXCEED_GOODS)
                        .eq(BkgAttachment::getRecId, e.getId()))
                .stream()
                .map(a -> new BookingCoreDtos.AttachmentVO(
                        a.getId(), a.getResId(), a.getRecSubType(), a.getUploadId(),
                        a.getFileName(), a.getContentType(), a.getFileSize()))
                .toList();
        return new BookingExecutionDtos.ExceedGoodsVO(
                e.getId(), e.getAwbPrefix(), e.getAwbNo(), e.getResId(),
                e.getOrigin(), e.getTransfer1(), e.getTransfer2(), e.getTransfer3(), e.getDest(),
                e.getCarrierCode(), e.getFlightNo(), e.getFlightDate(), e.getActype(), e.getDimsDesc(),
                fmt(e.getSingleMaxWeight(), 3), fmt(e.getLengthCm(), 2), fmt(e.getWidthCm(), 2), fmt(e.getHeightCm(), 2),
                Integer.valueOf(1).equals(e.getDoorCheckPassed()), e.getDoorCheckMessage(),
                Integer.valueOf(1).equals(e.getIfOpen()), e.getStatus(), e.getRemark(), atts);
    }

    private String fmt(BigDecimal v, int scale) {
        return v != null ? v.setScale(scale, RoundingMode.HALF_UP).toPlainString() : null;
    }

    private String upper(String s) {
        return s.trim().toUpperCase(Locale.ROOT);
    }

    private String upperOrNull(String s) {
        return StringUtils.hasText(s) ? upper(s) : null;
    }
}
