package com.omni.common.archunit;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.Serializable;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * ArchUnit 护栏负向自测（WP-H02-S02）：验证 5 类典型违规必被机械拦截且输出明确修复指引。
 */
class ArchUnitNegativeGuardTest {

    @Test
    void fieldAutowiredIsBlocked() {
        JavaClasses classes = new ClassFileImporter().importClasses(BadAutowiredSample.class);
        AssertionError err = assertThrows(AssertionError.class,
                () -> OmniArchitectureRules.noFieldAutowired().check(classes));
        assertTrue(err.getMessage().contains("@RequiredArgsConstructor"));
    }

    @Test
    void systemOutIsBlocked() {
        JavaClasses classes = new ClassFileImporter().importClasses(BadStdoutSample.class);
        AssertionError err = assertThrows(AssertionError.class,
                () -> OmniArchitectureRules.noStandardStreams().check(classes));
        assertTrue(err.getMessage().contains("@Slf4j"));
    }

    @Test
    void serializableWithoutSerialVersionUidIsBlocked() {
        JavaClasses classes = new ClassFileImporter().importClasses(BadSerializableSample.class);
        AssertionError err = assertThrows(AssertionError.class,
                () -> OmniArchitectureRules.serializableMustDeclareSerialVersionUid().check(classes));
        assertTrue(err.getMessage().contains("serialVersionUID"));
    }

    @Test
    void controllerWriteWithoutPreAuthorizeIsBlocked() {
        JavaClasses classes = new ClassFileImporter().importClasses(BadWriteController.class);
        AssertionError err = assertThrows(AssertionError.class,
                () -> OmniArchitectureRules.writeEndpointsRequirePreAuthorize(Set.of()).check(classes));
        assertTrue(err.getMessage().contains("@PreAuthorize"));
    }

    @Test
    void controllerReturningRawObjectIsBlocked() {
        JavaClasses classes = new ClassFileImporter().importClasses(BadReturnController.class);
        AssertionError err = assertThrows(AssertionError.class,
                () -> OmniArchitectureRules.controllersReturnStandardEnvelope().check(classes));
        assertTrue(err.getMessage().contains("R<T>"));
    }

    @Test
    void compliantSamplePassesAllRules() {
        JavaClasses classes = new ClassFileImporter().importClasses(GoodController.class, GoodSerializable.class);
        assertDoesNotThrow(() -> OmniArchitectureRules.verifyImportedClasses(
                classes, ServiceArchOptions.servletService().build()));
    }

    static class BadAutowiredSample {
        @Autowired
        private String badField;
    }

    static class BadStdoutSample {
        void logBadly() {
            System.out.println("forbidden");
        }
    }

    static class BadSerializableSample implements Serializable {
        private String name;
    }

    @RestController
    static class BadWriteController {
        @PostMapping("/api/bad/create")
        public void create() {
        }
    }

    @RestController
    static class BadReturnController {
        @GetMapping("/api/bad/raw")
        public Integer rawNumber() {
            return 1;
        }
    }

    @RestController
    static class GoodController {
        @PostMapping("/api/good/create")
        @PreAuthorize("hasAuthority('good:create')")
        public void create() {
        }
    }

    static class GoodSerializable implements Serializable {
        private static final long serialVersionUID = 1L;
        private String name;
    }
}
