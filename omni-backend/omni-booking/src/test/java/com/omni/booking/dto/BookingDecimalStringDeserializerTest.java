package com.omni.booking.dto;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 订舱数值字符串反序列化器单元测试。
 *
 * @author Omni-Stack Team
 */
class BookingDecimalStringDeserializerTest {

    private final ObjectMapper jackson2 = new ObjectMapper();
    private final tools.jackson.databind.ObjectMapper jackson3 = new tools.jackson.databind.ObjectMapper();

    @Test
    void should_accept_decimal_string_and_reject_json_number() throws Exception {
        Sample sample2 = jackson2.readValue("{\"fee\":\"8500.2500\"}", Sample.class);
        assertThat(sample2.fee).isEqualByComparingTo("8500.2500");

        Sample sample3 = jackson3.readValue("{\"fee\":\"1200.500\"}", Sample.class);
        assertThat(sample3.fee).isEqualByComparingTo("1200.500");

        assertThatThrownBy(() -> jackson2.readValue("{\"fee\":8500.25}", Sample.class))
                .isInstanceOf(Exception.class);
        assertThatThrownBy(() -> jackson3.readValue("{\"fee\":8500.25}", Sample.class))
                .isInstanceOf(Exception.class);
    }

    static class Sample {
        @JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        public BigDecimal fee;
    }
}
