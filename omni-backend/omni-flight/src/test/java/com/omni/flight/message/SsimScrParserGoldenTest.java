package com.omni.flight.message;

import com.omni.flight.entity.FltSeasonAirportScr;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * IATA SSIM/SCR 报文解析与生成器黄金语料单元测试。
 */
class SsimScrParserGoldenTest {

    private final SsimScrParser parser = new SsimScrParser();
    private final SsimScrGenerator generator = new SsimScrGenerator();

    @Test
    void shouldParseTurnaroundDepartureOnlySingleDateOverDayRemarksAndCollectFaultyLine() {
        String raw = """
                \uFEFFSCR
                W26
                28AUG
                LAX
                / 注释行应当被忽略
                NCK221 CK222 25OCT27MAR 1234567 00077X PVG0630 10301PVG FF / FREIGHTER TURNAROUND /
                N CK224 15JAN 00077X 1100PVG F
                K BADLINE WITHOUT VALID FIELDS
                SI SLOT REQUEST FOR WINTER 26
                GI CONTINUATION LINE
                """;

        SsimScrMessage msg = parser.parse(raw, true);
        assertThat(msg.getMessageType()).isEqualTo("SCR");
        assertThat(msg.getSeason()).isEqualTo("W26");
        assertThat(msg.getAirport()).isEqualTo("LAX");
        assertThat(msg.getFlightLines()).hasSize(2);
        assertThat(msg.getParseErrors()).hasSize(1);
        assertThat(msg.getFootnotes()).hasSize(2);

        SsimScrMessage.FlightLine line1 = msg.getFlightLines().get(0);
        assertThat(line1.getActionType()).isEqualTo("N");
        assertThat(line1.getFirstFltNo()).isEqualTo("CK221");
        assertThat(line1.getSecondFltNo()).isEqualTo("CK222");
        assertThat(line1.getStartDate()).isEqualTo(LocalDate.of(2026, 10, 25));
        assertThat(line1.getEndDate()).isEqualTo(LocalDate.of(2027, 3, 27));
        assertThat(line1.getFltWeek()).isEqualTo("1234567");
        assertThat(line1.getSeatNum()).isEqualTo("000");
        assertThat(line1.getFltAcType()).isEqualTo("77X");
        assertThat(line1.getPreAirports()).isEqualTo("PVG");
        assertThat(line1.getArrTimeUtc()).isEqualTo(LocalTime.of(6, 30));
        assertThat(line1.getDepTimeUtc()).isEqualTo(LocalTime.of(10, 30));
        assertThat(line1.getOverDay()).isEqualTo(1);
        assertThat(line1.getNextAirports()).isEqualTo("PVG");
        assertThat(line1.getRemark()).isEqualTo("FREIGHTER TURNAROUND");

        // 单日纯离港：15JAN 在 W26 属于 2027-01-15（周五 -> 周班期 "5"）
        SsimScrMessage.FlightLine line2 = msg.getFlightLines().get(1);
        assertThat(line2.getFirstFltNo()).isNull();
        assertThat(line2.getSecondFltNo()).isEqualTo("CK224");
        assertThat(line2.getStartDate()).isEqualTo(LocalDate.of(2027, 1, 15));
        assertThat(line2.getFltWeek()).isEqualTo("5");
    }

    @Test
    void shouldGenerateStandard7DigitWeekAndChangePairCR() {
        assertThat(generator.formatFltWeek("137")).isEqualTo("1030007");

        FltSeasonAirportScr oldRec = new FltSeasonAirportScr();
        oldRec.setFirstFltNo("CK221");
        oldRec.setSecondFltNo("CK222");
        oldRec.setStartDate(LocalDate.of(2026, 10, 25));
        oldRec.setEndDate(LocalDate.of(2027, 3, 27));
        oldRec.setFltWeekUtc("135");
        oldRec.setSeatNum("000");
        oldRec.setFltAcType("77X");
        oldRec.setPreAirports("PVG");
        oldRec.setArrTimeUtc(LocalTime.of(6, 30));
        oldRec.setDepTimeUtc(LocalTime.of(10, 30));
        oldRec.setNextAirports("PVG");
        oldRec.setOverDay(1);

        FltSeasonAirportScr newRec = new FltSeasonAirportScr();
        newRec.setFirstFltNo("CK221");
        newRec.setSecondFltNo("CK222");
        newRec.setStartDate(LocalDate.of(2026, 10, 25));
        newRec.setEndDate(LocalDate.of(2027, 3, 27));
        newRec.setFltWeekUtc("135");
        newRec.setSeatNum("000");
        newRec.setFltAcType("77X");
        newRec.setPreAirports("PVG");
        newRec.setArrTimeUtc(LocalTime.of(7, 0));
        newRec.setDepTimeUtc(LocalTime.of(11, 0));
        newRec.setNextAirports("PVG");
        newRec.setOverDay(1);

        String pair = generator.generateChangePair(oldRec, newRec);
        assertThat(pair).contains("CCK221 CK222 25OCT27MAR 1030500 00077X PVG0630 10301PVG FF");
        assertThat(pair).contains("RCK221 CK222 25OCT27MAR 1030500 00077X PVG0700 11001PVG FF");
    }
}
