package com.omni.pricing.service.impl;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.omni.common.core.result.BusinessException;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.pricing.domain.AwbMod7Validator;
import com.omni.pricing.dto.PricingAgreementDtos;
import com.omni.pricing.dto.PricingImportDtos;
import com.omni.pricing.dto.PricingSpecialDtos;
import com.omni.pricing.service.PricingAgreementService;
import com.omni.pricing.service.PricingExcelImportService;
import com.omni.pricing.service.PricingSpecialTariffService;
import lombok.RequiredArgsConstructor;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * 运价 .xlsx 两阶段预检导入服务实现（Apache POI OOXML，JDK 25 原生零反射隐患）。
 *
 * @author Omni-Stack Team
 */
@Service
@RequiredArgsConstructor
public class PricingExcelImportServiceImpl implements PricingExcelImportService {

    private final PricingAgreementService agreementService;
    private final PricingSpecialTariffService specialTariffService;

    private final Cache<String, PreviewSession> sessionCache = Caffeine.newBuilder()
            .maximumSize(500)
            .expireAfterWrite(Duration.ofMinutes(15))
            .build();

    private record PreviewSession(
            Long tenantId,
            String bizType,
            List<PricingImportDtos.PreviewRowVO> rows,
            byte[] errorReportBytes,
            boolean committed) {
    }

    /** {@inheritDoc} */
    @Override
    public byte[] generateTemplate(String bizType) {
        String type = normalizeBizType(bizType);
        List<String> headers = headersFor(type);
        List<String> sample = sampleRowFor(type);

        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet(type);
            Row headerRow = sheet.createRow(0);
            for (int i = 0; i < headers.size(); i++) {
                headerRow.createCell(i).setCellValue(headers.get(i));
            }
            Row sampleRow = sheet.createRow(1);
            for (int i = 0; i < sample.size(); i++) {
                sampleRow.createCell(i).setCellValue(sample.get(i));
            }
            wb.write(out);
            return out.toByteArray();
        } catch (IOException ex) {
            throw new BusinessException(500, "生成 Excel 模板失败: " + ex.getMessage());
        }
    }

    /** {@inheritDoc} */
    @Override
    public PricingImportDtos.ImportPreviewResult preview(String bizType, InputStream xlsxStream) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        String type = normalizeBizType(bizType);
        List<String> headers = headersFor(type);
        DataFormatter formatter = new DataFormatter();

        List<PricingImportDtos.PreviewRowVO> previewRows = new ArrayList<>();
        int validCount = 0;
        int errorCount = 0;

        try (Workbook wb = new XSSFWorkbook(xlsxStream)) {
            Sheet sheet = wb.getNumberOfSheets() > 0 ? wb.getSheetAt(0) : null;
            if (sheet == null || sheet.getLastRowNum() < 1) {
                throw new BusinessException(400, "Excel 表格为空，请先下载模板并填写至少一行数据");
            }
            for (int r = 1; r <= sheet.getLastRowNum(); r++) {
                Row row = sheet.getRow(r);
                if (row == null) {
                    continue;
                }
                Map<String, String> values = new LinkedHashMap<>();
                boolean allBlank = true;
                for (int c = 0; c < headers.size(); c++) {
                    Cell cell = row.getCell(c);
                    String text = cell != null ? formatter.formatCellValue(cell).trim() : "";
                    if (!text.isEmpty()) {
                        allBlank = false;
                    }
                    values.put(headers.get(c), text);
                }
                if (allBlank) {
                    continue;
                }
                List<String> errors = validateRow(type, values);
                boolean ok = errors.isEmpty();
                if (ok) {
                    validCount++;
                } else {
                    errorCount++;
                }
                previewRows.add(new PricingImportDtos.PreviewRowVO(r + 1, ok, values, errors));
            }
        } catch (BusinessException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new BusinessException(400, "解析 .xlsx 文件失败，请确认使用标准 Excel 2007+ 格式: " + ex.getMessage());
        }

        String token = "IMP-" + UUID.randomUUID().toString().replace("-", "").substring(0, 14).toUpperCase(Locale.ROOT);
        byte[] errorReport = errorCount > 0 ? buildErrorReportXlsx(type, headers, previewRows) : null;
        sessionCache.put(token, new PreviewSession(tenantId, type, previewRows, errorReport, false));

        return new PricingImportDtos.ImportPreviewResult(
                token, type, previewRows.size(), validCount, errorCount, errorReport != null, previewRows);
    }

    /** {@inheritDoc} */
    @Override
    public byte[] getErrorReport(String previewToken) {
        PreviewSession session = requireSession(previewToken);
        if (session.errorReportBytes == null) {
            throw new BusinessException(404, "当前预检批次无错误行报告");
        }
        return session.errorReportBytes;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public PricingImportDtos.ImportCommitResult commit(String previewToken) {
        PreviewSession session = requireSession(previewToken);
        if (session.committed) {
            throw new BusinessException(409, "该预检令牌已提交落盘，请勿重复提交");
        }
        List<PricingImportDtos.PreviewRowVO> validRows = session.rows.stream()
                .filter(PricingImportDtos.PreviewRowVO::valid).toList();
        if (validRows.isEmpty()) {
            throw new BusinessException(400, "当前预检批次没有可入库的有效行");
        }

        List<String> createdNos = new ArrayList<>();
        for (PricingImportDtos.PreviewRowVO row : validRows) {
            Map<String, String> v = row.values();
            switch (session.bizType) {
                case "AGREEMENT" -> {
                    PricingAgreementDtos.AgreementSaveRequest req = new PricingAgreementDtos.AgreementSaveRequest();
                    req.setAgreementName(v.get("agreementName"));
                    req.setPricingMeth(v.get("pricingMeth"));
                    req.setSalesPolicyCode(v.get("salesPolicyCode"));
                    req.setDi(v.get("di"));
                    req.setAgentSixCode(v.get("agentSixCode"));
                    req.setCurrencyCode(v.getOrDefault("currencyCode", "CNY"));
                    req.setAreaCode("CN");
                    req.setEffectiveDate(LocalDate.parse(v.get("effectiveDate")));
                    req.setExpireDate(LocalDate.parse(v.get("expireDate")));

                    PricingAgreementDtos.AgreementItemInput item = new PricingAgreementDtos.AgreementItemInput();
                    item.setOrigin(v.get("origin"));
                    item.setDest(v.get("dest"));
                    String extraCodes = v.getOrDefault("extraCodes", "");
                    // 按参考仓规则：extraCodes 为空自动判定 IS_ALL_IN = 1
                    item.setIsAllIn(extraCodes.isBlank() ? 1 : 0);
                    item.setAllowedExtraCodes(extraCodes.isBlank() ? "AW" : extraCodes);
                    item.setMinCharge(new BigDecimal("320.00"));
                    PricingAgreementDtos.AgreementPriceInput price = new PricingAgreementDtos.AgreementPriceInput();
                    price.setBreakCode(v.get("breakCode"));
                    price.setWeightBreak("M".equalsIgnoreCase(v.get("breakCode")) ? null : new BigDecimal(v.get("weightBreak")));
                    price.setPriceType("M".equalsIgnoreCase(v.get("breakCode")) ? "FLAT" : "UNIT");
                    price.setUnitPrice(new BigDecimal(v.get("unitPrice")));
                    item.setPrices(List.of(price));
                    req.setItems(List.of(item));
                    req.setDateRanges(List.of());
                    req.setBasePrices(List.of());
                    createdNos.add(agreementService.saveDraft(null, req).agreementNo());
                }
                case "TACT" -> {
                    PricingSpecialDtos.TactRateSaveRequest req = new PricingSpecialDtos.TactRateSaveRequest();
                    req.setPeriod(v.get("period"));
                    req.setDi(v.get("di"));
                    req.setOrigin(v.get("origin"));
                    req.setDest(v.get("dest"));
                    req.setCarrierCode(v.get("carrierCode"));
                    req.setRateClass(v.get("rateClass"));
                    req.setWeightBreak(StringUtils.hasText(v.get("weightBreak")) ? new BigDecimal(v.get("weightBreak")) : null);
                    req.setUnitPrice(new BigDecimal(v.get("unitPrice")));
                    req.setCurrencyCode(v.getOrDefault("currencyCode", "CNY"));
                    req.setEffectiveDate(LocalDate.parse(v.get("effectiveDate")));
                    req.setExpireDate(LocalDate.parse(v.get("expireDate")));
                    createdNos.add("TACT-" + specialTariffService.saveTactRate(null, req).getId());
                }
                case "GUIDE" -> {
                    PricingSpecialDtos.GuideRateSaveRequest req = new PricingSpecialDtos.GuideRateSaveRequest();
                    req.setPeriodCode(v.get("periodCode"));
                    req.setDi(v.get("di"));
                    req.setOrigin(v.get("origin"));
                    req.setDest(v.get("dest"));
                    req.setBreakCode(v.get("breakCode"));
                    req.setGuidePrice(new BigDecimal(v.get("guidePrice")));
                    req.setMinGuidePrice(new BigDecimal(v.get("minGuidePrice")));
                    req.setCurrencyCode(v.getOrDefault("currencyCode", "CNY"));
                    req.setEffectiveDate(LocalDate.parse(v.get("effectiveDate")));
                    req.setExpireDate(LocalDate.parse(v.get("expireDate")));
                    createdNos.add(specialTariffService.saveGuideRate(null, req).getGuideNo());
                }
                case "ADJUST" -> {
                    PricingSpecialDtos.AwbAdjustSaveRequest req = new PricingSpecialDtos.AwbAdjustSaveRequest();
                    req.setAdjustType(v.get("adjustType"));
                    req.setAwbPrefix(v.get("awbPrefix"));
                    req.setAwbNo(v.get("awbNo"));
                    req.setDi(v.get("di"));
                    req.setOrigin(v.get("origin"));
                    req.setDest(v.get("dest"));
                    req.setAdjustedUnitPrice(new BigDecimal(v.get("adjustedUnitPrice")));
                    req.setReason(v.get("reason"));
                    createdNos.add(specialTariffService.saveAwbAdjust(null, req).getAdjustNo());
                }
                default -> throw new BusinessException(400, "不支持的导入业务类型: " + session.bizType);
            }
        }

        sessionCache.put(previewToken, new PreviewSession(
                session.tenantId, session.bizType, session.rows, session.errorReportBytes, true));
        return new PricingImportDtos.ImportCommitResult(previewToken, session.bizType, createdNos.size(), createdNos);
    }

    private List<String> validateRow(String type, Map<String, String> v) {
        List<String> errors = new ArrayList<>();
        if (!v.getOrDefault("origin", "").matches("^[A-Za-z]{3}$")) {
            errors.add("origin 必须为3位IATA机场码");
        }
        if (!v.getOrDefault("dest", "").matches("^[A-Za-z]{3}$")) {
            errors.add("dest 必须为3位IATA机场码");
        }
        if (!"I".equalsIgnoreCase(v.get("di")) && !"D".equalsIgnoreCase(v.get("di"))) {
            errors.add("di 必须为 I 或 D");
        }
        if ("AGREEMENT".equals(type) || "TACT".equals(type) || "GUIDE".equals(type)) {
            LocalDate eff = parseDate(v.get("effectiveDate"), "effectiveDate", errors);
            LocalDate exp = parseDate(v.get("expireDate"), "expireDate", errors);
            if (eff != null && exp != null) {
                if (exp.isBefore(eff)) {
                    errors.add("expireDate 不能早于 effectiveDate");
                } else if ("AGREEMENT".equals(type) && ChronoUnit.DAYS.between(eff, exp) > 365) {
                    errors.add("协议有效期跨度不能超过 365 天");
                }
            }
        }
        if ("AGREEMENT".equals(type)) {
            if (!StringUtils.hasText(v.get("agreementName"))) {
                errors.add("agreementName 不能为空");
            }
            parsePositiveDecimal(v.get("unitPrice"), "unitPrice", errors);
        } else if ("TACT".equals(type)) {
            if (!StringUtils.hasText(v.get("period"))) {
                errors.add("period 期次不能为空");
            }
            parsePositiveDecimal(v.get("unitPrice"), "unitPrice", errors);
        } else if ("GUIDE".equals(type)) {
            parsePositiveDecimal(v.get("guidePrice"), "guidePrice", errors);
            parsePositiveDecimal(v.get("minGuidePrice"), "minGuidePrice", errors);
        } else if ("ADJUST".equals(type)) {
            if (!AwbMod7Validator.isValid(v.get("awbNo"))) {
                errors.add("awbNo 不满足8位数字Mod7校验");
            }
            parsePositiveDecimal(v.get("adjustedUnitPrice"), "adjustedUnitPrice", errors);
            if (!StringUtils.hasText(v.get("reason"))) {
                errors.add("reason 不能为空");
            }
        }
        return errors;
    }

    private byte[] buildErrorReportXlsx(String type, List<String> headers, List<PricingImportDtos.PreviewRowVO> rows) {
        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet(type + "_ERRORS");
            Row headerRow = sheet.createRow(0);
            for (int i = 0; i < headers.size(); i++) {
                headerRow.createCell(i).setCellValue(headers.get(i));
            }
            headerRow.createCell(headers.size()).setCellValue("VALIDATION_ERRORS");
            int rIdx = 1;
            for (PricingImportDtos.PreviewRowVO row : rows) {
                Row r = sheet.createRow(rIdx++);
                for (int i = 0; i < headers.size(); i++) {
                    r.createCell(i).setCellValue(row.values().getOrDefault(headers.get(i), ""));
                }
                r.createCell(headers.size()).setCellValue(row.valid() ? "OK" : String.join("; ", row.errors()));
            }
            wb.write(out);
            return out.toByteArray();
        } catch (IOException ex) {
            throw new BusinessException(500, "生成错误报告失败: " + ex.getMessage());
        }
    }

    private PreviewSession requireSession(String token) {
        Long tenantId = ServiceIdentityContext.requireTenantId();
        PreviewSession s = sessionCache.getIfPresent(token);
        if (s == null || !tenantId.equals(s.tenantId)) {
            throw new BusinessException(404, "预检令牌不存在或已过期: " + token);
        }
        return s;
    }

    private String normalizeBizType(String bizType) {
        String t = bizType == null ? "" : bizType.trim().toUpperCase(Locale.ROOT);
        if (!List.of("AGREEMENT", "TACT", "GUIDE", "ADJUST").contains(t)) {
            throw new BusinessException(400, "仅支持 AGREEMENT/TACT/GUIDE/ADJUST 导入模板");
        }
        return t;
    }

    private List<String> headersFor(String type) {
        return switch (type) {
            case "AGREEMENT" -> List.of("agreementName", "pricingMeth", "salesPolicyCode", "di", "agentSixCode",
                    "origin", "dest", "breakCode", "weightBreak", "unitPrice", "currencyCode", "extraCodes",
                    "effectiveDate", "expireDate");
            case "TACT" -> List.of("period", "di", "origin", "dest", "carrierCode", "rateClass", "weightBreak",
                    "unitPrice", "currencyCode", "effectiveDate", "expireDate");
            case "GUIDE" -> List.of("periodCode", "di", "origin", "dest", "breakCode", "guidePrice",
                    "minGuidePrice", "currencyCode", "effectiveDate", "expireDate");
            case "ADJUST" -> List.of("adjustType", "awbPrefix", "awbNo", "di", "origin", "dest",
                    "adjustedUnitPrice", "reason");
            default -> List.of();
        };
    }

    private List<String> sampleRowFor(String type) {
        return switch (type) {
            case "AGREEMENT" -> List.of("美西普货季约导入样例", "WEIGHTLEVEL", "CONTRACT", "I", "AGT001",
                    "PVG", "LAX", "Q100", "100", "21.80", "CNY", "MY,MS,AW", "2027-01-01", "2027-06-30");
            case "TACT" -> List.of("202702", "I", "PVG", "LAX", "MU", "Q", "100", "31.50", "CNY", "2027-02-01", "2027-12-31");
            case "GUIDE" -> List.of("202702", "I", "PVG", "LAX", "Q100", "24.20", "20.57", "CNY", "2027-02-01", "2027-02-28");
            case "ADJUST" -> List.of("ZQ", "112", "77000000", "I", "PVG", "LAX", "18.80", "大客户账前特批");
            default -> List.of();
        };
    }

    private LocalDate parseDate(String raw, String field, List<String> errors) {
        try {
            return LocalDate.parse(raw);
        } catch (Exception ex) {
            errors.add(field + " 日期格式须为 yyyy-MM-dd");
            return null;
        }
    }

    private void parsePositiveDecimal(String raw, String field, List<String> errors) {
        try {
            BigDecimal d = new BigDecimal(raw);
            if (d.compareTo(BigDecimal.ZERO) <= 0) {
                errors.add(field + " 必须大于 0");
            }
        } catch (Exception ex) {
            errors.add(field + " 必须为有效十进制数值");
        }
    }
}
