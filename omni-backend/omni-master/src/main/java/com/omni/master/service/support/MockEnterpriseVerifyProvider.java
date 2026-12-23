package com.omni.master.service.support;

import com.omni.common.core.partner.EnterpriseProfile;
import com.omni.common.core.partner.EnterpriseVerifyProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 本地 Mock 工商核验提供方：零外网依赖、返回合法 18 位统一社会信用代码（不含 I/O/Z/S/V），
 * 并作为未启用外部提供方（非 qichacha / tianyancha）时的默认兜底 Bean。
 *
 * @author Omni-Stack Team
 */
@Component
@ConditionalOnExpression("'${omni.master.enterprise-verify.provider:mock}' != 'qichacha' "
        + "and '${omni.master.enterprise-verify.provider:mock}' != 'tianyancha'")
public class MockEnterpriseVerifyProvider implements EnterpriseVerifyProvider {

    /** {@inheritDoc} */
    @Override
    public List<EnterpriseProfile> searchSuggestions(String keyword) {
        if (keyword == null || keyword.isBlank()) {
            return List.of();
        }
        String base = keyword.trim();
        List<EnterpriseProfile> profiles = new ArrayList<>(3);
        profiles.add(profile(base + "科技有限公司", "91330100MA2H0A1B2C"));
        profiles.add(profile(base + "控股集团有限公司", "91330100MA2H0D3E4F"));
        profiles.add(profile(base + "供应链有限公司", "91330100MA2H0G5H6J"));
        return List.copyOf(profiles);
    }

    /** {@inheritDoc} */
    @Override
    public EnterpriseProfile verifyByCreditCode(String creditCode) {
        if (creditCode == null || creditCode.isBlank()) {
            return null;
        }
        String normalized = creditCode.replaceAll("\\s+", "").toUpperCase(Locale.ROOT);
        if (normalized.length() < 15 || normalized.length() > 18) {
            return null;
        }
        String tail = normalized.substring(normalized.length() - 4);
        return new EnterpriseProfile("示例企业（" + tail + "）", normalized, "张示例",
                "ACTIVE", "浙江省杭州市示例路 1 号", "DOMESTIC", LocalDateTime.now());
    }

    private EnterpriseProfile profile(String name, String creditCode) {
        return new EnterpriseProfile(name, creditCode, "张示例", "ACTIVE",
                "浙江省杭州市示例路 1 号", "DOMESTIC", LocalDateTime.now());
    }
}
