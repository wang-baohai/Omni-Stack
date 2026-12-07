package com.omni.common.service.internal;

import com.omni.common.core.result.BusinessException;
import com.omni.common.service.identity.ServiceRequestIdentity;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;

/** 绑定接收端、项目及期间的短时用户委托。 */
public final class ProjectProfitDelegation {

    /** 内部用户委托请求头，由受信任调用方持有。 */
    public static final String HEADER = "X-Project-Profit-Delegation";

    /** 用于项目付款范围核对的内部委托请求头。 */
    public static final String PAYMENT_HEADER = "X-Project-Payment-Delegation";

    /** 用于单据行项目归属核对的内部委托请求头。 */
    public static final String ORDER_HEADER = "X-Project-Order-Delegation";

    private static final String VERSION = "omni.project-profit.v1";
    private static final String HMAC = "HmacSHA256";
    private static final long TTL_SECONDS = 60;
    private static final Base64.Encoder ENCODER = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder DECODER = Base64.getUrlDecoder();

    private ProjectProfitDelegation() {
    }

    /** 接收该次委托的服务。 */
    public enum Audience {
        FINANCE, PROJECT, PROJECT_PAYMENT, PROJECT_ORDER
    }

    /**
     * 为已认证用户签发指定用途的项目查询委托。
     *
     * @param secret 既有网关签名信任域密钥
     * @param audience 接收用途
     * @param identity 已验证的用户身份
     * @param projectId 允许查询的项目
     * @param period 允许查询的期间
     * @return 短时委托签名
     */
    public static String issue(String secret, Audience audience, ServiceRequestIdentity identity,
                               Long projectId, String period) {
        if (!positive(identity.userId()) || !positive(identity.tenantId())
                || identity.username() == null || identity.username().isBlank()
                || !positive(projectId) || period == null || !period.matches("[0-9]{4}-[0-9]{2}")) {
            throw denied();
        }
        String payload = String.join("|", VERSION, audience.name(), identity.tenantId().toString(),
                identity.userId().toString(), encode(identity.username()), projectId.toString(), period,
                Long.toString(Instant.now().getEpochSecond()));
        String encoded = encode(payload);
        return encoded + "." + ENCODER.encodeToString(sign(secret, encoded));
    }

    /**
     * 验证委托的签名、时效和请求范围，返回可用于本地数据范围校验的身份。
     *
     * @param secret 既有网关签名信任域密钥
     * @param audience 当前服务
     * @param assertion 内部调用携带的签名
     * @param tenantId 当前请求租户
     * @param projectId 当前请求项目
     * @param period 当前请求期间
     * @return 已验证的用户身份
     */
    public static ServiceRequestIdentity verify(String secret, Audience audience, String assertion,
                                                 Long tenantId, Long projectId, String period) {
        if (assertion == null || assertion.isBlank() || assertion.length() > 2048) {
            throw denied();
        }
        String[] parts = assertion.split("\\.", -1);
        if (parts.length != 2 || parts[0].isEmpty() || parts[1].isEmpty()) {
            throw denied();
        }
        try {
            if (!MessageDigest.isEqual(sign(secret, parts[0]), DECODER.decode(parts[1]))) {
                throw denied();
            }
            String[] fields = decode(parts[0]).split("\\|", -1);
            if (fields.length != 8 || !VERSION.equals(fields[0]) || !audience.name().equals(fields[1])
                    || !String.valueOf(tenantId).equals(fields[2])
                    || !String.valueOf(projectId).equals(fields[5]) || !fields[6].equals(period)) {
                throw denied();
            }
            long issuedAt = Long.parseLong(fields[7]);
            long now = Instant.now().getEpochSecond();
            long userId = Long.parseLong(fields[3]);
            String username = decode(fields[4]);
            if (issuedAt < now - TTL_SECONDS || issuedAt > now + 5 || userId <= 0 || username.isBlank()
                    || !positive(tenantId) || !positive(projectId)) {
                throw denied();
            }
            return new ServiceRequestIdentity(userId, tenantId, username);
        } catch (IllegalArgumentException exception) {
            throw denied();
        }
    }

    private static byte[] sign(String secret, String value) {
        byte[] key = secret == null ? new byte[0] : secret.strip().getBytes(StandardCharsets.UTF_8);
        if (key.length < 32) {
            throw new BusinessException(503, "项目盈利委托服务暂不可用");
        }
        try {
            Mac mac = Mac.getInstance(HMAC);
            mac.init(new SecretKeySpec(key, HMAC));
            return mac.doFinal(value.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException exception) {
            throw new BusinessException(503, "项目盈利委托服务暂不可用");
        }
    }

    private static String encode(String value) {
        return ENCODER.encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }

    private static String decode(String value) {
        return new String(DECODER.decode(value), StandardCharsets.UTF_8);
    }

    private static boolean positive(Long value) {
        return value != null && value > 0;
    }

    private static BusinessException denied() {
        return new BusinessException(403, "缺少有效的项目盈利委托");
    }
}
