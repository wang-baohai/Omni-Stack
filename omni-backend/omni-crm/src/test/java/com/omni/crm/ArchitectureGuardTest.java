package com.omni.crm;

import com.omni.common.archunit.OmniArchitectureRules;
import com.omni.common.archunit.ServiceArchOptions;
import org.junit.jupiter.api.Test;

/**
 * omni-crm 机械式架构护栏校验（WP-H02-S02）。
 */
class ArchitectureGuardTest {

    @Test
    void compliesWithOmniArchitectureRules() {
        OmniArchitectureRules.verifyServiceArchitecture(
                "com.omni.crm",
                ServiceArchOptions.servletService().build());
    }
}