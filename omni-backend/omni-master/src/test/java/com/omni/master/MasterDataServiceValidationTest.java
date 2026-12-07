package com.omni.master;

import com.omni.master.dto.MasterRequests;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * WP-MDM-02-S03：主数据 SKU 计量单位与品类编码格式校验单测。
 */
class MasterDataServiceValidationTest {

    private static Validator validator;

    @BeforeAll
    static void setUpValidator() {
        validator = Validation.buildDefaultValidatorFactory().getValidator();
    }

    @Test
    void skuCreateRejectsLowercaseAndFreeTextUnitOrCategory() {
        MasterRequests.SkuCreateRequest invalid = new MasterRequests.SkuCreateRequest();
        invalid.setSkuCode("SKU-1001");
        invalid.setSkuName("标准轴承");
        invalid.setBaseUnit("ea");
        invalid.setCategoryCode("raw material");

        Set<ConstraintViolation<MasterRequests.SkuCreateRequest>> violations = validator.validate(invalid);
        assertThat(violations)
                .extracting(v -> v.getPropertyPath().toString())
                .contains("baseUnit", "categoryCode");
    }

    @Test
    void skuCreateAcceptsStandardUppercaseUnitAndCategoryOrNullCategory() {
        MasterRequests.SkuCreateRequest valid = new MasterRequests.SkuCreateRequest();
        valid.setSkuCode("SKU-1002");
        valid.setSkuName("标准螺栓");
        valid.setBaseUnit("PCS");
        valid.setCategoryCode("RAW_MATERIAL");

        assertThat(validator.validate(valid)).isEmpty();

        valid.setCategoryCode(null);
        assertThat(validator.validate(valid)).isEmpty();
    }

    @Test
    void unitConversionRejectsInvalidUnits() {
        MasterRequests.UnitConversionRequest invalid = new MasterRequests.UnitConversionRequest();
        invalid.setFromUnit("box!");
        invalid.setToUnit("ea ");
        invalid.setFactor(BigDecimal.TEN);

        Set<ConstraintViolation<MasterRequests.UnitConversionRequest>> violations = validator.validate(invalid);
        assertThat(violations)
                .extracting(v -> v.getPropertyPath().toString())
                .contains("fromUnit", "toUnit");
    }
}
