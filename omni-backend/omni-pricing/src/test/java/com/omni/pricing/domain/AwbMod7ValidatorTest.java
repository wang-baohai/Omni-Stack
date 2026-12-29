package com.omni.pricing.domain;

import com.omni.common.core.result.BusinessException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * IATA 8 位运单号 Mod7 校验器单元测试。
 */
class AwbMod7ValidatorTest {

    @Test
    void shouldValidateMod7Correctly() {
        // 1000001 % 7 == 2 => 10000012 合法
        assertThat(AwbMod7Validator.isValid("10000012")).isTrue();
        assertThat(AwbMod7Validator.requireValidSerial7("10000012")).isEqualTo(1000001);

        // 1000000 % 7 == 1 => 10000001 合法
        assertThat(AwbMod7Validator.isValid("10000001")).isTrue();

        // 校验位错误、长度错误、空白、非数字全部拒绝
        assertThat(AwbMod7Validator.isValid("10000011")).isFalse();
        assertThat(AwbMod7Validator.isValid("1000001")).isFalse();
        assertThat(AwbMod7Validator.isValid("100000100")).isFalse();
        assertThat(AwbMod7Validator.isValid("1000001A")).isFalse();
        assertThat(AwbMod7Validator.isValid("   ")).isFalse();

        assertThatThrownBy(() -> AwbMod7Validator.requireValidSerial7("10000011"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Mod7");
    }
}
