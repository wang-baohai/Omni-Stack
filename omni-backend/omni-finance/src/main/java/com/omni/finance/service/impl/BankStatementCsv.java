package com.omni.finance.service.impl;

import com.omni.common.core.result.BusinessException;
import com.omni.finance.dto.BankDtos;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** 标准化银行文件的行、控制总额和摘要。 */
final class BankStatementCsv {
    private static final List<String> LEGACY_HEADER = List.of(
            "externalKey", "direction", "amount", "currency", "txnDate", "counterparty", "legalEntityCode");

    private BankStatementCsv() {
    }

    static Statement read(BankDtos.ImportCmd input, String currency, String accountReference) {
        boolean controlled = accountReference != null;
        BigDecimal opening = parseBalance(input.getOpeningBalance());
        BigDecimal closing = parseBalance(input.getClosingBalance());
        if ((opening == null) != (closing == null) || controlled && opening == null) {
            throw new BusinessException(400, "请同时提供来源文件的期初和期末余额");
        }

        String csv = input.getCsv();
        String[] records = (csv.startsWith("\uFEFF") ? csv.substring(1) : csv).split("\\R", -1);
        List<Row> rows = new ArrayList<>();
        Set<String> keys = new HashSet<>();
        BigDecimal movement = BigDecimal.ZERO;
        boolean first = true;
        for (int i = 0; i < records.length; i++) {
            if (records[i].isBlank()) {
                continue;
            }
            int number = i + 1;
            List<String> fields = parseFields(records[i], number);
            if (first && isHeader(fields, controlled)) {
                first = false;
                continue;
            }
            first = false;
            Row row = row(fields, number, input.getLegalEntityCode(), currency, accountReference);
            if (!keys.add(row.externalKey().toLowerCase(Locale.ROOT))) {
                throw invalidRow(number, "文件内存在重复流水号");
            }
            movement = "IN".equals(row.direction()) ? movement.add(row.amount()) : movement.subtract(row.amount());
            rows.add(row);
        }
        if (rows.isEmpty()) {
            throw new BusinessException(400, "银行文件没有可导入的流水");
        }
        if (opening != null && opening.add(movement).compareTo(closing) != 0) {
            throw new BusinessException(409, "银行文件期初加净收付与期末余额不符");
        }
        MessageDigest payload = digest();
        field(payload, input.getLegalEntityCode());
        field(payload, input.getAccountCode());
        field(payload, accountReference == null ? "" : accountReference);
        field(payload, opening == null ? "" : opening.toPlainString());
        field(payload, closing == null ? "" : closing.toPlainString());
        for (Row row : rows) {
            field(payload, row.externalKey());
            field(payload, row.direction());
            field(payload, row.amount().toPlainString());
            field(payload, row.currencyCode());
            field(payload, row.txnDate().toString());
            field(payload, row.counterparty());
        }
        return new Statement(rows, opening, closing, HexFormat.of().formatHex(payload.digest()),
                HexFormat.of().formatHex(digest().digest(csv.getBytes(StandardCharsets.UTF_8))));
    }

    private static boolean isHeader(List<String> fields, boolean controlled) {
        return controlled ? fields.size() == 8 && fields.subList(0, 7).equals(LEGACY_HEADER)
                && "accountReference".equals(fields.get(7)) : LEGACY_HEADER.equals(fields);
    }

    private static Row row(List<String> fields, int number, String entity, String currency, String accountReference) {
        boolean controlled = accountReference != null;
        if (fields.size() != (controlled ? 8 : 7)) {
            throw invalidRow(number, "字段数与导入格式不一致");
        }
        String externalKey = fields.get(0);
        String direction = fields.get(1).toUpperCase(Locale.ROOT);
        String currencyCode = fields.get(3).toUpperCase(Locale.ROOT);
        String rowEntity = fields.get(6);
        if (externalKey.isBlank() || externalKey.length() > 128 || fields.get(5).length() > 200
                || !"IN".equals(direction) && !"OUT".equals(direction)) {
            throw invalidRow(number, "流水号、方向或摘要无效");
        }
        if (!currency.equals(currencyCode) || (!rowEntity.isEmpty() || controlled) && !entity.equals(rowEntity)
                || controlled && !accountReference.equals(fields.get(7))) {
            throw new BusinessException(409, "银行文件第 " + number + " 行的账户、法人或币种不符");
        }
        try {
            BigDecimal amount = parseMoney(fields.get(2), controlled ? RoundingMode.UNNECESSARY : RoundingMode.HALF_UP);
            LocalDate date = LocalDate.parse(fields.get(4));
            if (amount.signum() <= 0) {
                throw invalidRow(number, "收付金额须为正");
            }
            return new Row(number, externalKey, direction, amount, currencyCode, date, fields.get(5));
        } catch (ArithmeticException | NumberFormatException | DateTimeParseException exception) {
            throw invalidRow(number, "金额或日期格式无效");
        }
    }

    private static BigDecimal parseBalance(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return parseMoney(value.strip(), RoundingMode.UNNECESSARY);
        } catch (ArithmeticException | NumberFormatException exception) {
            throw new BusinessException(400, "银行文件控制余额须为精确到分的金额");
        }
    }

    private static BigDecimal parseMoney(String text, RoundingMode rounding) {
        if (!text.matches("-?\\d{1,17}(?:\\.\\d{1,8})?")) {
            throw new NumberFormatException("金额精度无效");
        }
        BigDecimal value = new BigDecimal(text).setScale(2, rounding);
        if (value.precision() > 19) {
            throw new NumberFormatException("金额超出账簿精度");
        }
        return value;
    }

    private static List<String> parseFields(String raw, int row) {
        List<String> fields = new ArrayList<>();
        int offset = 0;
        while (true) {
            int end;
            if (offset < raw.length() && raw.charAt(offset) == '"') {
                StringBuilder quoted = new StringBuilder();
                int start = offset + 1;
                while (true) {
                    int quote = raw.indexOf('"', start);
                    if (quote < 0) {
                        throw invalidRow(row, "引号未结束");
                    }
                    quoted.append(raw, start, quote);
                    end = quote + 1;
                    if (end == raw.length() || raw.charAt(end) != '"') {
                        break;
                    }
                    quoted.append('"');
                    start = end + 1;
                }
                while (end < raw.length() && Character.isWhitespace(raw.charAt(end))) {
                    end++;
                }
                if (end < raw.length() && raw.charAt(end) != ',') {
                    throw invalidRow(row, "字段分隔符无效");
                }
                fields.add(quoted.toString().strip());
            } else {
                end = raw.indexOf(',', offset);
                if (end == -1) {
                    end = raw.length();
                }
                String value = raw.substring(offset, end).strip();
                if (value.indexOf('"') >= 0) {
                    throw invalidRow(row, "字段引号无效");
                }
                fields.add(value);
            }
            if (end == raw.length()) {
                return fields;
            }
            offset = end + 1;
        }
    }

    private static BusinessException invalidRow(int row, String reason) {
        return new BusinessException(400, "银行文件第 " + row + " 行" + reason);
    }

    private static MessageDigest digest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 不可用", exception);
        }
    }

    private static void field(MessageDigest digest, String value) {
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        digest.update(Integer.toString(bytes.length).getBytes(StandardCharsets.US_ASCII));
        digest.update((byte) ':');
        digest.update(bytes);
    }

    record Statement(List<Row> rows, BigDecimal opening, BigDecimal closing, String payloadSha256, String fileSha256) {
    }

    record Row(int number, String externalKey, String direction, BigDecimal amount,
               String currencyCode, LocalDate txnDate, String counterparty) {
    }
}
