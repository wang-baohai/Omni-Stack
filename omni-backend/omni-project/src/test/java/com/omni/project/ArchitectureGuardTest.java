package com.omni.project;

import com.omni.common.archunit.OmniArchitectureRules;
import com.omni.common.archunit.ServiceArchOptions;
import org.junit.jupiter.api.Test;

/**
 * omni-project 机械式架构护栏校验（WP-H02-S02）。
 */
class ArchitectureGuardTest {

    @Test
    void compliesWithOmniArchitectureRules() {
        OmniArchitectureRules.verifyServiceArchitecture(
                "com.omni.project",
                ServiceArchOptions.servletService().build());
    }
}