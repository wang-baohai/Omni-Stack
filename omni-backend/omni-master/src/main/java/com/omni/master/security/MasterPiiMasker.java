package com.omni.master.security;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.util.StringUtils;

/**
 * 客商敏感信息脱敏工具。
 *
 * @author Omni-Stack Team
 */
public final class MasterPiiMasker {

    private MasterPiiMasker() {
    }

    /**
     * 判断当前用户是否具备查看客商敏感信息的权限。
     *
     * @return 具备 master:pii:view 返回 true
     */
    public static boolean canViewPii() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication != null && authentication.isAuthenticated()
                && authentication.getAuthorities().stream()
                .anyMatch(a -> "master:pii:view".equals(a.getAuthority()) || "ROLE_INTERNAL_SERVICE".equals(a.getAuthority()));
    }

    public static String maskTaxNo(String taxNo) {
        if (!StringUtils.hasText(taxNo)) return taxNo;
        if (taxNo.length() <= 8) return "****";
        return taxNo.substring(0, 4) + "****" + taxNo.substring(taxNo.length() - 4);
    }

    public static String maskPhone(String phone) {
        if (!StringUtils.hasText(phone)) return phone;
        if (phone.length() <= 6) return "****";
        return phone.substring(0, 3) + "****" + phone.substring(phone.length() - 4);
    }

    public static String maskBankAccount(String account) {
        if (!StringUtils.hasText(account)) return account;
        if (account.length() <= 8) return "****";
        return account.substring(0, 4) + "****" + account.substring(account.length() - 4);
    }

    public static String maskEmail(String email) {
        if (!StringUtils.hasText(email)) return email;
        int at = email.indexOf('@');
        if (at <= 1) return "****" + (at >= 0 ? email.substring(at) : "");
        return email.charAt(0) + "****" + email.substring(at);
    }

    /**
     * 递归脱敏 JSON 字段。
     */
    public static String maskJson(ObjectMapper mapper, String json) {
        if (!StringUtils.hasText(json)) return json;
        try {
            JsonNode root = mapper.readTree(json);
            maskNode(root);
            return mapper.writeValueAsString(root);
        } catch (Exception e) {
            return json;
        }
    }

    private static void maskNode(JsonNode node) {
        if (node.isObject()) {
            ObjectNode obj = (ObjectNode) node;
            
            // Diff Log Format
            if (obj.has("fieldName") && obj.has("oldValue") && obj.has("newValue")) {
                String fieldName = obj.get("fieldName").asText();
                if (isSensitiveField(fieldName)) {
                    if (obj.hasNonNull("oldValue")) {
                        obj.put("oldValue", maskValue(fieldName, obj.get("oldValue").asText()));
                    }
                    if (obj.hasNonNull("newValue")) {
                        obj.put("newValue", maskValue(fieldName, obj.get("newValue").asText()));
                    }
                }
            }
            
            // Regular JSON Object
            obj.fieldNames().forEachRemaining(field -> {
                JsonNode child = obj.get(field);
                if (child.isTextual() && isSensitiveField(field)) {
                    obj.put(field, maskValue(field, child.asText()));
                } else if (child.isObject() || child.isArray()) {
                    maskNode(child);
                }
            });
        } else if (node.isArray()) {
            node.forEach(MasterPiiMasker::maskNode);
        }
    }
    
    private static boolean isSensitiveField(String fieldName) {
        return "taxNo".equals(fieldName) || "creditCode".equals(fieldName)
                || "registeredPhone".equals(fieldName) || "bankAccountNo".equals(fieldName)
                || "accountNo".equals(fieldName) || "invoiceEmail".equals(fieldName);
    }
    
    private static String maskValue(String fieldName, String value) {
        if ("taxNo".equals(fieldName) || "creditCode".equals(fieldName)) return maskTaxNo(value);
        if ("registeredPhone".equals(fieldName)) return maskPhone(value);
        if ("bankAccountNo".equals(fieldName) || "accountNo".equals(fieldName)) return maskBankAccount(value);
        if ("invoiceEmail".equals(fieldName)) return maskEmail(value);
        return value;
    }
}