package com.omni.master.service.support;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.common.core.partner.EnterpriseProfile;
import com.omni.common.core.partner.EnterpriseVerifyProvider;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.net.InetAddress;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 可配置 HTTP 工商核验提供方（provider=qichacha|tianyancha）。
 * <p>核验结果缓存于 Redis 24 小时（{@code md:ent-verify:{creditCode}}），
 * 使用共享 {@link HttpClient}、通过 {@code X-Api-Key} 请求头传递密钥并校验目标地址防 SSRF，
 * 外部接口超时或异常时降级返回缓存或 null，不阻断建档流程。</p>
 *
 * @author Omni-Stack Team
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnExpression("'${omni.master.enterprise-verify.provider:mock}' == 'qichacha' "
        + "or '${omni.master.enterprise-verify.provider:mock}' == 'tianyancha'")
public class HttpEnterpriseVerifyProvider implements EnterpriseVerifyProvider {

    private static final Duration CACHE_TTL = Duration.ofHours(24);
    private static final String CACHE_PREFIX = "md:ent-verify:";

    private final ObjectMapper objectMapper;
    private final StringRedisTemplate redisTemplate;

    /** 复用共享 HttpClient 实例，避免每次请求泄漏连接池与线程。 */
    private volatile HttpClient sharedHttpClient;

    /** 外部工商核验接口基址。 */
    @Value("${omni.master.enterprise-verify.url:}")
    private String url;

    /** 外部工商核验 AppKey。 */
    @Value("${omni.master.enterprise-verify.app-key:}")
    private String appKey;

    /** 外部调用超时（毫秒）。 */
    @Value("${omni.master.enterprise-verify.timeout-ms:2000}")
    private long timeoutMs = 2000;

    /** {@inheritDoc} */
    @Override
    public List<EnterpriseProfile> searchSuggestions(String keyword) {
        if (keyword == null || keyword.isBlank() || !StringUtils.hasText(url)) {
            return List.of();
        }
        try {
            String base = normalizeBaseUrl(url);
            String body = get(base + "/enterprise/suggest?keyword="
                    + URLEncoder.encode(keyword.trim(), StandardCharsets.UTF_8));
            JsonNode root = objectMapper.readTree(body);
            JsonNode items = root.isArray() ? root : root.path("data");
            List<EnterpriseProfile> profiles = new ArrayList<>();
            if (items.isArray()) {
                for (JsonNode item : items) {
                    EnterpriseProfile profile = toProfile(item);
                    if (profile != null) {
                        profiles.add(profile);
                    }
                }
            }
            return List.copyOf(profiles);
        } catch (Exception exception) {
            log.warn("工商核验联想调用失败，按降级语义返回空列表: keyword={}, message={}",
                    keyword, exception.getMessage());
            return List.of();
        }
    }

    /** {@inheritDoc} */
    @Override
    public EnterpriseProfile verifyByCreditCode(String creditCode) {
        if (creditCode == null || creditCode.isBlank()) {
            return null;
        }
        String normalized = creditCode.replaceAll("\\s+", "").toUpperCase(Locale.ROOT);
        String cacheKey = CACHE_PREFIX + normalized;
        String cached = readCache(cacheKey);
        if (StringUtils.hasText(cached)) {
            try {
                return objectMapper.readValue(cached, EnterpriseProfile.class);
            } catch (Exception exception) {
                log.warn("工商核验缓存解析失败，忽略缓存: creditCode={}", normalized);
            }
        }
        if (!StringUtils.hasText(url)) {
            return null;
        }
        try {
            String base = normalizeBaseUrl(url);
            String body = get(base + "/enterprise/verify?creditCode="
                    + URLEncoder.encode(normalized, StandardCharsets.UTF_8));
            JsonNode root = objectMapper.readTree(body);
            JsonNode data = root.has("data") ? root.path("data") : root;
            EnterpriseProfile profile = toProfile(data);
            if (profile != null) {
                writeCache(cacheKey, profile);
            }
            return profile;
        } catch (Exception exception) {
            log.warn("工商核验调用失败，按降级语义返回 null: creditCode={}, message={}",
                    normalized, exception.getMessage());
            return null;
        }
    }

    private String get(String targetUrl) throws Exception {
        URI uri = URI.create(targetUrl);
        validateOutboundUri(uri);
        HttpRequest.Builder builder = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofMillis(timeoutMs))
                .GET();
        if (StringUtils.hasText(appKey)) {
            builder.header("X-Api-Key", appKey);
        }
        HttpResponse<String> response = httpClient().send(builder.build(), HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() >= 400) {
            throw new IllegalStateException("HTTP " + response.statusCode());
        }
        return response.body();
    }

    private HttpClient httpClient() {
        HttpClient current = sharedHttpClient;
        if (current == null) {
            synchronized (this) {
                current = sharedHttpClient;
                if (current == null) {
                    current = HttpClient.newBuilder()
                            .connectTimeout(Duration.ofMillis(Math.max(500L, timeoutMs)))
                            .followRedirects(HttpClient.Redirect.NEVER)
                            .build();
                    sharedHttpClient = current;
                }
            }
        }
        return current;
    }

    private String normalizeBaseUrl(String rawUrl) {
        String trimmed = rawUrl.trim();
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed;
    }

    private void validateOutboundUri(URI uri) throws Exception {
        String scheme = uri.getScheme();
        if (!"https".equalsIgnoreCase(scheme) && !"http".equalsIgnoreCase(scheme)) {
            throw new IllegalArgumentException("仅允许 http/https 协议的工商核验接口");
        }
        String host = uri.getHost();
        if (!StringUtils.hasText(host)) {
            throw new IllegalArgumentException("工商核验接口主机无效");
        }
        InetAddress address = InetAddress.getByName(host);
        if (address.isAnyLocalAddress() || address.isLoopbackAddress()
                || address.isLinkLocalAddress() || address.isSiteLocalAddress()
                || address.isMulticastAddress()) {
            throw new IllegalArgumentException("拒绝访问内网或回环地址的工商核验接口");
        }
    }

    private EnterpriseProfile toProfile(JsonNode data) {
        if (data == null || data.isMissingNode() || data.isNull()) {
            return null;
        }
        String name = text(data, "name");
        String code = text(data, "creditCode");
        if (!StringUtils.hasText(name) || !StringUtils.hasText(code)) {
            return null;
        }
        return new EnterpriseProfile(name, code.toUpperCase(Locale.ROOT),
                text(data, "legalRepresentative"), text(data, "enterpriseStatus") == null
                ? "ACTIVE" : text(data, "enterpriseStatus"),
                text(data, "registeredAddress"), text(data, "domicileType") == null
                ? "DOMESTIC" : text(data, "domicileType"), LocalDateTime.now());
    }

    private String text(JsonNode data, String field) {
        JsonNode node = data.path(field);
        if (node.isMissingNode() || node.isNull()) {
            return null;
        }
        String value = node.asText();
        return StringUtils.hasText(value) ? value.trim() : null;
    }

    private String readCache(String key) {
        try {
            return redisTemplate.opsForValue().get(key);
        } catch (Exception exception) {
            log.warn("工商核验缓存读取失败: key={}, message={}", key, exception.getMessage());
            return null;
        }
    }

    private void writeCache(String key, EnterpriseProfile profile) {
        try {
            redisTemplate.opsForValue().set(key, objectMapper.writeValueAsString(profile), CACHE_TTL);
        } catch (Exception exception) {
            log.warn("工商核验缓存写入失败: key={}, message={}", key, exception.getMessage());
        }
    }
}
