package com.omni.flight;

import com.omni.common.archunit.OmniArchitectureRules;
import com.omni.common.archunit.ServiceArchOptions;
import org.junit.jupiter.api.Test;

/**
 * omni-flight 机械式架构护栏校验（WP-H02-S02）。
 */
class ArchitectureGuardTest {

    @Test
    void compliesWithOmniArchitectureRules() {
        OmniArchitectureRules.verifyServiceArchitecture(
                "com.omni.flight",
                ServiceArchOptions.servletService().build());
    }
}