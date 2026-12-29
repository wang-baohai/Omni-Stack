package com.omni.pricing.service.impl;

import com.omni.common.core.result.BusinessException;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import com.omni.pricing.dto.PricingAgreementDtos;
import com.omni.pricing.dto.PricingImportDtos;
import com.omni.pricing.service.PricingAgreementService;
import com.omni.pricing.service.PricingSpecialTariffService;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link PricingExcelImportServiceImpl} 两阶段预检导入、错误批注报告生成、IS_ALL_IN 自动判定与幂等提交单元测试。
 */
@ExtendWith(MockitoExtension.class)
class PricingExcelImportServiceTest {

    @Mock private PricingAgreementService agreementService;
    @Mock private PricingSpecialTariffService specialTariffService;

    private PricingExcelImportServiceImpl service;

    @BeforeEach
    void setUp() {
        ServiceIdentityContext.set(new ServiceRequestIdentity(1L, 1L, "admin"));
        service = new PricingExcelImportServiceImpl(agreementService, specialTariffService);
    }

    @AfterEach
    void tearDown() {
        ServiceIdentityContext.clear();
    }

    @Test
    void twoStagePreviewShouldDetectRowErrorsGenerateErrorReportAndCommitValidAllInRow() throws Exception {
        byte[] tpl = service.generateTemplate("AGREEMENT");
        // 追加一行合法（extraCodes 为空自动判定 IS_ALL_IN=1）和一行错误（超 365 天 + 非法机场码）
        byte[] uploadBytes;
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(tpl));
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = wb.getSheetAt(0);
            // 修改第 1 行样例的 extraCodes 为空 -> 验证自动判定 IS_ALL_IN = 1
            sheet.getRow(1).getCell(11).setCellValue("");
            // 添加第 2 行非法数据
            Row bad = sheet.createRow(2);
            String[] badVals = {"非法超期协议", "WEIGHTLEVEL", "CONTRACT", "I", "AGT001",
                    "BAD1", "LAX", "Q100", "100", "-5", "CNY", "MY", "2027-01-01", "2028-06-30"};
            for (int i = 0; i < badVals.length; i++) {
                bad.createCell(i).setCellValue(badVals[i]);
            }
            wb.write(out);
            uploadBytes = out.toByteArray();
        }

        PricingImportDtos.ImportPreviewResult preview = service.preview("AGREEMENT", new ByteArrayInputStream(uploadBytes));
        assertThat(preview.totalRows()).isEqualTo(2);
        assertThat(preview.validRows()).isEqualTo(1);
        assertThat(preview.errorRows()).isEqualTo(1);
        assertThat(preview.hasErrorReport()).isTrue();

        byte[] errReport = service.getErrorReport(preview.previewToken());
        assertThat(errReport.length).isGreaterThan(100);

        PricingAgreementDtos.AgreementDetailVO stubDetail = new PricingAgreementDtos.AgreementDetailVO(
                10L, "AGM-IMP-1", "美西普货季约导入样例", null, "WEIGHTLEVEL", "CONTRACT", "I",
                "AGT001", null, null, null, "CNY", "CN",
                LocalDate.of(2027, 1, 1), LocalDate.of(2027, 6, 30), "DRAFT", 1, null,
                null, null, null, List.of(), List.of(), List.of());
        when(agreementService.saveDraft(isNull(), any())).thenReturn(stubDetail);

        PricingImportDtos.ImportCommitResult commit = service.commit(preview.previewToken());
        assertThat(commit.committedRows()).isEqualTo(1);
        assertThat(commit.createdNos()).containsExactly("AGM-IMP-1");

        ArgumentCaptor<PricingAgreementDtos.AgreementSaveRequest> captor =
                ArgumentCaptor.forClass(PricingAgreementDtos.AgreementSaveRequest.class);
        verify(agreementService).saveDraft(isNull(), captor.capture());
        assertThat(captor.getValue().getItems().getFirst().getIsAllIn()).isEqualTo(1);

        // 幂等防护：重复 commit 抛出 409
        assertThatThrownBy(() -> service.commit(preview.previewToken()))
                .isInstanceOf(BusinessException.class).hasMessageContaining("重复提交");
    }
}
