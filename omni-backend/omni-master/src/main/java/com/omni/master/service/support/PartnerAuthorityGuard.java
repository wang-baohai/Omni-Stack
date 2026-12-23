package com.omni.master.service.support;

import com.omni.common.core.result.BusinessException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * 客商字段级权限校验（后端服务层显式校权，不依赖前端置灰）。
 *
 * @author Omni-Stack Team
 */
public final class PartnerAuthorityGuard {

    /** 工具类禁止实例化。 */
    private PartnerAuthorityGuard() {
    }

    /**
     * 判断当前登录用户是否具备指定权限码。
     *
     * @param authority 权限码
     * @return 是否具备
     */
    public static boolean has(String authority) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication != null && authentication.isAuthenticated()
                && authentication.getAuthorities().stream()
                .anyMatch(item -> authority.equals(item.getAuthority()));
    }

    /**
     * 强制要求具备指定权限码。
     *
     * @param authority 权限码
     * @param message   拒绝提示
     */
    public static void require(String authority, String message) {
        if (!has(authority)) {
            throw new BusinessException(403, message);
        }
    }
}
