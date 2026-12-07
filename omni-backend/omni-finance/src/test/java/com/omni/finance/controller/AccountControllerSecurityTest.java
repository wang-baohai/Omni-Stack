package com.omni.finance.controller;

import com.omni.common.core.operlog.OperLog;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.prepost.PreAuthorize;

import java.lang.reflect.Method;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * WP-MDM-05-S01：会计科目控制器权限与操作日志契约单测。
 */
class AccountControllerSecurityTest {

    @Test
    void allEndpointsDeclareRequiredPreAuthorizeAndOperLogOnWrites() throws Exception {
        Method list = AccountController.class.getMethod("list", String.class, String.class);
        Method create = AccountController.class.getMethod("create",
                com.omni.finance.dto.AccountDtos.CreateAccountRequest.class);
        Method updateStatus = AccountController.class.getMethod("updateStatus", Long.class,
                com.omni.finance.dto.AccountDtos.UpdateStatusRequest.class);

        assertThat(list.getAnnotation(PreAuthorize.class).value()).contains("finance:account:list");
        for (Method write : new Method[]{create, updateStatus}) {
            assertThat(write.getAnnotation(PreAuthorize.class).value()).contains("finance:account:manage");
            assertThat(write.getAnnotation(OperLog.class)).isNotNull();
        }
    }
}
