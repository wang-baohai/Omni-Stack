package com.omni.flight.message;

import com.omni.common.core.result.BusinessException;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.Month;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 标准 IATA SSIM / SCR 时刻报文解析引擎。
 * <p>
 * 完整支持：UTF-8 BOM 清理、HTML 段落/注释跳过、4 行报文头校验、到达/连飞/纯离港航线识别、
 * 单日/日期段 + 7 位位置周班期解析、过夜天数 {@code overDay}、行尾备注 {@code /.../}、
 * {@code SI/GI} 尾注解析与行级容错收集。
 * </p>
 *
 * @author Omni-Stack Team
 */
@Component
public class SsimScrParser {

    private static final Set<String> VALID_MSG_TYPES = Set.of(
            "SSIM", "SHL", "SCR", "SMA", "SAL", "SRD", "SIR", "SAQ", "WCR", "WIR", "GCR");
    private static final Set<String> VALID_ACTIONS = Set.of(
            "A", "C", "D", "H", "K", "N", "O", "P", "R", "T", "U", "W", "X", "Z");
    private static final Pattern SEASON_PATTERN = Pattern.compile("^([SW])(\\d{2})$");
    private static final Pattern SINGLE_DATE_PATTERN = Pattern.compile("^(\\d{2})([A-Z]{3})$");
    private static final Pattern RANGE_DATE_PATTERN = Pattern.compile("^(\\d{2}[A-Z]{3})(\\d{2}[A-Z]{3})$");
    private static final Pattern EQUIP_PATTERN = Pattern.compile("^(\\d{3})([A-Z0-9]+)$");
    private static final Pattern ARR_TOKEN_PATTERN = Pattern.compile("^((?:[A-Z]{3})+)(\\d{4})$");
    private static final Pattern DEP_TOKEN_PATTERN = Pattern.compile("^(\\d{4})(\\d)?((?:[A-Z]{3})+)$");
    private static final Pattern REMARK_PATTERN = Pattern.compile("/([^/]*)/\\s*$");

    private static final Map<String, Month> MONTH_MAP = Map.ofEntries(
            Map.entry("JAN", Month.JANUARY), Map.entry("FEB", Month.FEBRUARY),
            Map.entry("MAR", Month.MARCH), Map.entry("APR", Month.APRIL),
            Map.entry("MAY", Month.MAY), Map.entry("JUN", Month.JUNE),
            Map.entry("JUL", Month.JULY), Map.entry("AUG", Month.AUGUST),
            Map.entry("SEP", Month.SEPTEMBER), Map.entry("OCT", Month.OCTOBER),
            Map.entry("NOV", Month.NOVEMBER), Map.entry("DEC", Month.DECEMBER)
    );

    /**
     * 解析完整 IATA SSIM/SCR 报文文本。
     *
     * @param rawMessage 原始报文文本
     * @param tolerant   是否开启行级容错（true 收集错误并继续解析合法行；false 遇错立即抛异常）
     * @return 解析结果模型
     */
    public SsimScrMessage parse(String rawMessage, boolean tolerant) {
        if (!StringUtils.hasText(rawMessage)) {
            throw new BusinessException(400, "时刻报文内容不能为空");
        }
        List<String> lines = preprocessLines(rawMessage);
        if (lines.size() < 4) {
            throw new BusinessException(400, "IATA 时刻报文至少包含 4 行报文头（类型/航季/日期/机场）");
        }

        SsimScrMessage msg = new SsimScrMessage();
        String msgType = lines.get(0).trim().toUpperCase(Locale.ROOT);
        if (!VALID_MSG_TYPES.contains(msgType)) {
            throw new BusinessException(400, "不支持的时刻报文类型: " + msgType);
        }
        msg.setMessageType(msgType);

        String season = lines.get(1).trim().toUpperCase(Locale.ROOT);
        Matcher sm = SEASON_PATTERN.matcher(season);
        if (!sm.matches()) {
            throw new BusinessException(400, "航季格式错误（应为 W26/S26）: " + season);
        }
        msg.setSeason(season);

        msg.setMessageDate(parseSeasonDate(lines.get(2).trim().toUpperCase(Locale.ROOT), season));

        String airport = lines.get(3).trim().toUpperCase(Locale.ROOT);
        if (!airport.matches("^[A-Z]{3}$")) {
            throw new BusinessException(400, "协调机场必须为 3 位三字码: " + airport);
        }
        msg.setAirport(airport);

        boolean inFootnotes = false;
        for (int idx = 4; idx < lines.size(); idx++) {
            String line = lines.get(idx);
            String trimmed = line.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            if (trimmed.startsWith("SI") || trimmed.startsWith("GI")) {
                inFootnotes = true;
                msg.getFootnotes().add(trimmed);
                continue;
            }
            if (inFootnotes) {
                if (!msg.getFootnotes().isEmpty() && !VALID_ACTIONS.contains(trimmed.substring(0, 1))) {
                    int last = msg.getFootnotes().size() - 1;
                    msg.getFootnotes().set(last, msg.getFootnotes().get(last) + " " + trimmed);
                    continue;
                }
                String err = "第" + (idx + 1) + "行：尾注(SI/GI)之后不允许再出现航线行；原文：" + line;
                if (tolerant) {
                    msg.getParseErrors().add(err);
                    continue;
                }
                throw new BusinessException(400, err);
            }
            try {
                msg.getFlightLines().add(parseFlightLine(line, idx + 1, season));
            } catch (Exception ex) {
                String err = "第" + (idx + 1) + "行：" + ex.getMessage() + "；原文：" + line;
                if (tolerant) {
                    msg.getParseErrors().add(err);
                } else {
                    throw new BusinessException(400, err);
                }
            }
        }
        return msg;
    }

    private SsimScrMessage.FlightLine parseFlightLine(String rawLine, int lineNo, String season) {
        SsimScrMessage.FlightLine fl = new SsimScrMessage.FlightLine();
        fl.setLineNo(lineNo);
        fl.setRawLine(rawLine);

        String working = rawLine.trim();
        Matcher rm = REMARK_PATTERN.matcher(working);
        if (rm.find()) {
            fl.setRemark(rm.group(1).trim());
            working = working.substring(0, rm.start()).trim();
        }
        if (working.length() < 2) {
            throw new IllegalArgumentException("航线行长度不足");
        }
        String action = working.substring(0, 1).toUpperCase(Locale.ROOT);
        if (!VALID_ACTIONS.contains(action)) {
            throw new IllegalArgumentException("非法 SCR 动作码: " + action);
        }
        fl.setActionType(action);

        // 依据第 2 个字符是否为空格区分“到港/连飞”与“纯离港”
        boolean hasArrival = !Character.isWhitespace(working.charAt(1));
        String[] tokens = working.split("\\s+");
        int pos = 0;

        if (hasArrival) {
            fl.setFirstFltNo(tokens[pos].substring(1).toUpperCase(Locale.ROOT));
            pos++;
            if (pos < tokens.length && !isDateToken(tokens[pos])) {
                fl.setSecondFltNo(tokens[pos].toUpperCase(Locale.ROOT));
                pos++;
            }
        } else {
            pos++; // 跳过单独的 action token
            if (pos >= tokens.length) {
                throw new IllegalArgumentException("缺少离港航班号");
            }
            fl.setSecondFltNo(tokens[pos].toUpperCase(Locale.ROOT));
            pos++;
        }

        // 解析日期与周班期
        if (pos >= tokens.length) {
            throw new IllegalArgumentException("缺少日期段");
        }
        String dateToken = tokens[pos].toUpperCase(Locale.ROOT);
        Matcher rangeM = RANGE_DATE_PATTERN.matcher(dateToken);
        Matcher singleM = SINGLE_DATE_PATTERN.matcher(dateToken);
        if (rangeM.matches()) {
            fl.setStartDate(parseSeasonDate(rangeM.group(1), season));
            fl.setEndDate(parseSeasonDate(rangeM.group(2), season));
            pos++;
            if (pos >= tokens.length) {
                throw new IllegalArgumentException("缺少 7 位周班期");
            }
            fl.setFltWeek(parsePositionalWeek(tokens[pos]));
            pos++;
        } else if (singleM.matches()) {
            LocalDate d = parseSeasonDate(dateToken, season);
            fl.setStartDate(d);
            fl.setEndDate(d);
            fl.setFltWeek(String.valueOf(d.getDayOfWeek().getValue()));
            pos++;
        } else {
            throw new IllegalArgumentException("日期格式错误: " + dateToken);
        }

        // 解析座位数与机型（如 00077X 或 280359）
        if (pos >= tokens.length) {
            throw new IllegalArgumentException("缺少机型字段");
        }
        Matcher eqM = EQUIP_PATTERN.matcher(tokens[pos].toUpperCase(Locale.ROOT));
        if (!eqM.matches()) {
            throw new IllegalArgumentException("座位数/机型格式错误: " + tokens[pos]);
        }
        fl.setSeatNum(eqM.group(1));
        fl.setFltAcType(eqM.group(2));
        pos++;

        // 解析到港站+时刻（若有到港航班号）
        if (StringUtils.hasText(fl.getFirstFltNo())) {
            if (pos >= tokens.length) {
                throw new IllegalArgumentException("缺少到港航站与时刻");
            }
            Matcher arrM = ARR_TOKEN_PATTERN.matcher(tokens[pos].toUpperCase(Locale.ROOT));
            if (!arrM.matches()) {
                throw new IllegalArgumentException("到港航站时刻格式错误: " + tokens[pos]);
            }
            fl.setPreAirports(splitAirportChain(arrM.group(1)));
            fl.setArrTimeUtc(parseHHmm(arrM.group(2)));
            pos++;
        }

        // 解析离港时刻+过夜+后站（若有离港航班号）
        if (StringUtils.hasText(fl.getSecondFltNo())) {
            if (pos >= tokens.length) {
                throw new IllegalArgumentException("缺少离港时刻与后站");
            }
            Matcher depM = DEP_TOKEN_PATTERN.matcher(tokens[pos].toUpperCase(Locale.ROOT));
            if (!depM.matches()) {
                throw new IllegalArgumentException("离港时刻后站格式错误: " + tokens[pos]);
            }
            fl.setDepTimeUtc(parseHHmm(depM.group(1)));
            if (depM.group(2) != null) {
                fl.setOverDay(Integer.parseInt(depM.group(2)));
            }
            fl.setNextAirports(splitAirportChain(depM.group(3)));
            pos++;
        }

        // 解析尾部服务类型（如 FF / F / JJ）
        if (pos < tokens.length) {
            String svc = tokens[pos].toUpperCase(Locale.ROOT);
            if (StringUtils.hasText(fl.getFirstFltNo()) && StringUtils.hasText(fl.getSecondFltNo()) && svc.length() >= 2) {
                fl.setFirstFltType(svc.substring(0, 1));
                fl.setSecondFltType(svc.substring(1, 2));
            } else if (StringUtils.hasText(fl.getFirstFltNo()) && svc.length() >= 1) {
                fl.setFirstFltType(svc.substring(0, 1));
            } else if (StringUtils.hasText(fl.getSecondFltNo()) && svc.length() >= 1) {
                fl.setSecondFltType(svc.substring(0, 1));
            }
        }
        return fl;
    }

    private List<String> preprocessLines(String raw) {
        String cleaned = raw.replace("\uFEFF", "")
                .replaceAll("(?is)<p[^>]*>.*?</p>", "\n")
                .replace("\r\n", "\n")
                .replace('\r', '\n');
        List<String> result = new ArrayList<>();
        for (String line : cleaned.split("\n")) {
            String t = line.trim();
            if (t.isEmpty() || t.startsWith("/")) {
                continue;
            }
            result.add(line);
        }
        return result;
    }

    private boolean isDateToken(String token) {
        String u = token.toUpperCase(Locale.ROOT);
        return RANGE_DATE_PATTERN.matcher(u).matches() || SINGLE_DATE_PATTERN.matcher(u).matches();
    }

    private LocalDate parseSeasonDate(String ddMMM, String season) {
        Matcher m = SINGLE_DATE_PATTERN.matcher(ddMMM);
        if (!m.matches()) {
            throw new IllegalArgumentException("日期格式错误（应为 ddMMM）: " + ddMMM);
        }
        int day = Integer.parseInt(m.group(1));
        Month month = MONTH_MAP.get(m.group(2));
        if (month == null) {
            throw new IllegalArgumentException("无法识别英文月份: " + m.group(2));
        }
        int baseYear = 2000 + Integer.parseInt(season.substring(1));
        // 冬春航季（Wyy）1~6 月跨入次年
        int year = (season.startsWith("W") && month.getValue() <= 6) ? baseYear + 1 : baseYear;
        return LocalDate.of(year, month, day);
    }

    private String parsePositionalWeek(String week7) {
        if (!week7.matches("^[0-7]{7}$")) {
            throw new IllegalArgumentException("7 位位置周班期格式错误: " + week7);
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 7; i++) {
            char c = week7.charAt(i);
            char expected = (char) ('1' + i);
            if (c == '0') {
                continue;
            }
            if (c != expected) {
                throw new IllegalArgumentException("第 " + (i + 1) + " 位班期应为 '0' 或 '" + expected + "': " + week7);
            }
            sb.append(c);
        }
        if (sb.isEmpty()) {
            throw new IllegalArgumentException("周班期不能全为 0");
        }
        return sb.toString();
    }

    private String splitAirportChain(String chain) {
        if (chain.length() <= 3) {
            return chain;
        }
        List<String> parts = new ArrayList<>();
        for (int i = 0; i < chain.length(); i += 3) {
            parts.add(chain.substring(i, Math.min(i + 3, chain.length())));
        }
        return String.join("-", parts);
    }

    private LocalTime parseHHmm(String hhmm) {
        int h = Integer.parseInt(hhmm.substring(0, 2));
        int m = Integer.parseInt(hhmm.substring(2, 4));
        return LocalTime.of(h, m);
    }
}
