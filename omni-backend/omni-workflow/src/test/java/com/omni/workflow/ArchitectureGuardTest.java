package com.omni.workflow;

import com.omni.common.archunit.OmniArchitectureRules;
import com.omni.common.archunit.ServiceArchOptions;
import org.junit.jupiter.api.Test;

/**
 * omni-workflow 机械式架构护栏校验（WP-H02-S02）。
 */
class ArchitectureGuardTest {

    @Test
    void compliesWithOmniArchitectureRules() {
        OmniArchitectureRules.verifyServiceArchitecture(
                "com.omni.workflow",
                ServiceArchOptions.servletService().workflowService(true).build());
    }
}