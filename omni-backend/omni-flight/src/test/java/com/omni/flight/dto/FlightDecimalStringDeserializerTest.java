package com.omni.flight.dto;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 运力数值字符串反序列化器单元测试。
 *
 * @author Omni-Stack Team
 */
class FlightDecimalStringDeserializerTest {

    private final ObjectMapper jackson2 = new ObjectMapper();
    private final tools.jackson.databind.ObjectMapper jackson3 = new tools.jackson.databind.ObjectMapper();

    @Test
    void should_accept_decimal_string_and_reject_json_number() throws Exception {
        Sample sample2 = jackson2.readValue("{\"weight\":\"1234.560\"}", Sample.class);
        assertThat(sample2.weight).isEqualByComparingTo("1234.560");

        Sample sample3 = jackson3.readValue("{\"weight\":\"9876.543\"}", Sample.class);
        assertThat(sample3.weight).isEqualByComparingTo("9876.543");

        assertThatThrownBy(() -> jackson2.readValue("{\"weight\":1234.56}", Sample.class))
                .isInstanceOf(Exception.class);
        assertThatThrownBy(() -> jackson3.readValue("{\"weight\":1234.56}", Sample.class))
                .isInstanceOf(Exception.class);
        assertThatThrownBy(() -> jackson2.readValue("{\"weight\":\"   \"}", Sample.class))
                .isInstanceOf(Exception.class);
        assertThatThrownBy(() -> jackson3.readValue("{\"weight\":\"abc\"}", Sample.class))
                .isInstanceOf(Exception.class);
    }

    static class Sample {
        @JsonDeserialize(using = Jackson2DecimalStringDeserializer.class)
        @tools.jackson.databind.annotation.JsonDeserialize(using = Jackson3DecimalStringDeserializer.class)
        public BigDecimal weight;
    }
}
