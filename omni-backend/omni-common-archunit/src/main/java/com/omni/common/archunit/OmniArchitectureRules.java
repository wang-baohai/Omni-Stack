package com.omni.common.archunit;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaField;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.domain.JavaModifier;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;

import java.io.Serializable;
import java.util.Set;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.fields;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.GeneralCodingRules.NO_CLASSES_SHOULD_ACCESS_STANDARD_STREAMS;

/**
 * Omni-Stack 统一后端机械式架构护栏规则集（WP-H02-S02）。
 * <p>
 * 将 {@code AGENTS.md} 与 {@code docs/backend-patterns.md} 中的硬约束代码化，
 * 每条规则失败时均输出明确的修复指引，供人工与 AI Agent 确定性纠偏。</p>
 */
public final class OmniArchitectureRules {

    private static final String AUTOWIRED = "org.springframework.beans.factory.annotation.Autowired";
    private static final String REST_CONTROLLER = "org.springframework.web.bind.annotation.RestController";
    private static final String PRE_AUTHORIZE = "org.springframework.security.access.prepost.PreAuthorize";
    private static final String OPER_LOG = "com.omni.common.operlog.annotation.OperLog";
    private static final String RESULT_R = "com.omni.common.core.result.R";

    private static final Set<String> WRITE_MAPPING_ANNOTATIONS = Set.of(
            "org.springframework.web.bind.annotation.PostMapping",
            "org.springframework.web.bind.annotation.PutMapping",
            "org.springframework.web.bind.annotation.DeleteMapping",
            "org.springframework.web.bind.annotation.PatchMapping"
    );

    private static final Set<String> ALLOWED_CONTROLLER_RETURN_TYPES = Set.of(
            RESULT_R,
            "org.springframework.http.ResponseEntity",
            "org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody",
            "void",
            "java.lang.Void",
            "java.lang.String",
            "reactor.core.publisher.Mono",
            "reactor.core.publisher.Flux"
    );

    private OmniArchitectureRules() {
    }

    /**
     * 规则 1：禁止字段级 {@code @Autowired} 注入。
     *
     * @return ArchRule
     */
    public static ArchRule noFieldAutowired() {
        return fields()
                .should().notBeAnnotatedWith(AUTOWIRED)
                .allowEmptyShould(true)
                .because("AGENTS.md 硬约束：禁止 @Autowired 字段注入，请改用 @RequiredArgsConstructor + private final 字段构造器注入。");
    }

    /**
     * 规则 2：禁止访问 {@code System.out} / {@code System.err} / {@code printStackTrace()}。
     *
     * @return ArchRule
     */
    public static ArchRule noStandardStreams() {
        return NO_CLASSES_SHOULD_ACCESS_STANDARD_STREAMS
                .allowEmptyShould(true)
                .because("AGENTS.md 硬约束：禁止标准输出流或直接打印堆栈，请改用 @Slf4j 参数化日志。");
    }

    /**
     * 规则 3：所有实现 {@link Serializable} 的非枚举、非匿名实体/DTO 必须声明 {@code serialVersionUID}。
     *
     * @return ArchRule
     */
    public static ArchRule serializableMustDeclareSerialVersionUid() {
        return classes()
                .that().implement(Serializable.class)
                .and(new DescribedPredicate<>("non-enum, non-interface, non-anonymous classes") {
                    @Override
                    public boolean test(JavaClass javaClass) {
                        return !javaClass.isInterface()
                                && !javaClass.isEnum()
                                && !javaClass.isAnonymousClass()
                                && !javaClass.isRecord();
                    }
                })
                .should(new ArchCondition<>("declare static final long serialVersionUID") {
                    @Override
                    public void check(JavaClass item, ConditionEvents events) {
                        boolean hasSerialVersionUid = item.getFields().stream()
                                .anyMatch(OmniArchitectureRules::isSerialVersionUidField);
                        if (!hasSerialVersionUid) {
                            events.add(SimpleConditionEvent.violated(item,
                                    item.getName() + " 实现了 Serializable 但缺少 private static final long serialVersionUID 字段。"));
                        }
                    }
                })
                .allowEmptyShould(true)
                .because("AGENTS.md 硬约束：所有 Serializable 类必须显式声明 serialVersionUID。");
    }

    /**
     * 规则 4：常规业务 {@code @RestController} 公开接口必须返回 {@code R<T>}（协议/文件下载/流式/响应式例外除外）。
     *
     * @return ArchRule
     */
    public static ArchRule controllersReturnStandardEnvelope() {
        return methods()
                .that().areDeclaredInClassesThat().areAnnotatedWith(REST_CONTROLLER)
                .and().arePublic()
                .and(new DescribedPredicate<>("annotated with Spring HTTP mapping") {
                    @Override
                    public boolean test(JavaMethod method) {
                        return method.getAnnotations().stream()
                                .anyMatch(a -> a.getRawType().getName().startsWith("org.springframework.web.bind.annotation.")
                                        && a.getRawType().getSimpleName().endsWith("Mapping"));
                    }
                })
                .should(new ArchCondition<>("return R<T> or whitelisted transport type") {
                    @Override
                    public void check(JavaMethod method, ConditionEvents events) {
                        String returnType = method.getRawReturnType().getName();
                        if (!ALLOWED_CONTROLLER_RETURN_TYPES.contains(returnType)) {
                            events.add(SimpleConditionEvent.violated(method,
                                    method.getFullName() + " 返回类型 " + returnType
                                            + " 不符合统一响应契约，请包装为 R<T> 或 R<PageResult<T>>。"));
                        }
                    }
                })
                .allowEmptyShould(true)
                .because("AGENTS.md & docs/api-contract.md 契约：业务控制器端点统一返回 R<T> / R<PageResult<T>>。");
    }

    /**
     * 规则 5：外部业务 Controller 写端点必须声明 {@code @PreAuthorize}（排除内部接口、明确声明的公开/行权控制器）。
     *
     * @param excludedSimpleNames 允许无类/方法级 @PreAuthorize 的控制器简单类名（如公开登录、MyJobController）
     * @return ArchRule
     */
    public static ArchRule writeEndpointsRequirePreAuthorize(Set<String> excludedSimpleNames) {
        return methods()
                .that().areDeclaredInClassesThat().areAnnotatedWith(REST_CONTROLLER)
                .and().arePublic()
                .and(new DescribedPredicate<>("external write mapping endpoint") {
                    @Override
                    public boolean test(JavaMethod method) {
                        JavaClass owner = method.getOwner();
                        String simpleName = owner.getSimpleName();
                        if (simpleName.contains("Internal") || excludedSimpleNames.contains(simpleName)) {
                            return false;
                        }
                        return method.getAnnotations().stream()
                                .anyMatch(a -> WRITE_MAPPING_ANNOTATIONS.contains(a.getRawType().getName()));
                    }
                })
                .should(new ArchCondition<>("declare @PreAuthorize on method or controller class") {
                    @Override
                    public void check(JavaMethod method, ConditionEvents events) {
                        boolean methodHas = method.isAnnotatedWith(PRE_AUTHORIZE);
                        boolean classHas = method.getOwner().isAnnotatedWith(PRE_AUTHORIZE);
                        if (!methodHas && !classHas) {
                            events.add(SimpleConditionEvent.violated(method,
                                    method.getFullName() + " 为外部写端点但缺少 @PreAuthorize(\"resource:action\") 权限声明。"));
                        }
                    }
                })
                .allowEmptyShould(true)
                .because("AGENTS.md 硬约束：外部 Controller 写操作必须声明 @PreAuthorize(\"resource:action\")。");
    }

    /**
     * 规则 6：非 {@code omni-workflow} 服务禁止依赖 Flowable 或 {@code omni-common-workflow}。
     *
     * @return ArchRule
     */
    public static ArchRule noFlowableOutsideWorkflow() {
        return noClasses()
                .should().dependOnClassesThat().resideInAnyPackage("org.flowable..", "com.omni.common.workflow..")
                .allowEmptyShould(true)
                .because("AGENTS.md 硬约束：审批引擎运行时仅保留在 omni-workflow，其他业务服务禁止引入 Flowable 或 omni-common-workflow。");
    }

    /**
     * 规则 7：{@code omni-auth} 禁止引入 {@code omni-common-operlog} 或使用 {@code @OperLog}。
     *
     * @return ArchRule
     */
    public static ArchRule authMustNotUseOperLog() {
        return noClasses()
                .should().dependOnClassesThat().resideInAPackage("com.omni.common.operlog..")
                .andShould().notBeAnnotatedWith(OPER_LOG)
                .allowEmptyShould(true)
                .because("AGENTS.md 硬约束：omni-auth 认证行为由 sys_audit_log 留存，禁止引入 omni-common-operlog 或 @OperLog。");
    }

    /**
     * 规则 8：WebFlux 网关禁止依赖阻塞式 Redis 公共库或 Servlet API。
     *
     * @return ArchRule
     */
    public static ArchRule gatewayMustStayReactive() {
        return noClasses()
                .should().dependOnClassesThat().resideInAnyPackage("com.omni.common.redis.util..", "jakarta.servlet..")
                .allowEmptyShould(true)
                .because("AGENTS.md 硬约束：WebFlux 网关仅能依赖 omni-common-redis-reactive，禁止引入阻塞 Redis 或 Servlet API。");
    }

    /**
     * 规则 9：Servlet 业务服务禁止混入响应式 Redis 公共库或 Gateway WebFlux 过滤器。
     *
     * @return ArchRule
     */
    public static ArchRule servletServiceMustNotMixReactiveGateway() {
        return noClasses()
                .should().dependOnClassesThat().resideInAnyPackage(
                        "com.omni.common.redis.reactive..",
                        "org.springframework.cloud.gateway.filter..")
                .allowEmptyShould(true)
                .because("AGENTS.md 硬约束：Servlet 阻塞服务不可与响应式 Redis/Gateway 过滤器混用。");
    }

    /**
     * 对指定服务包执行完整架构护栏校验。
     *
     * @param basePackage 服务根包名（如 {@code com.omni.crm}）
     * @param options     服务角色配置
     */
    public static void verifyServiceArchitecture(String basePackage, ServiceArchOptions options) {
        JavaClasses classes = new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages(basePackage);
        verifyImportedClasses(classes, options);
    }

    /**
     * 对已导入类集合执行完整架构护栏校验（便于单测与负例自测复用）。
     *
     * @param classes 已导入的字节码类集合
     * @param options 服务角色配置
     */
    public static void verifyImportedClasses(JavaClasses classes, ServiceArchOptions options) {
        noFieldAutowired().check(classes);
        noStandardStreams().check(classes);
        serializableMustDeclareSerialVersionUid().check(classes);

        if (options.isCheckControllerReturnR()) {
            controllersReturnStandardEnvelope().check(classes);
        }
        if (options.isCheckWritePreAuthorize()) {
            writeEndpointsRequirePreAuthorize(options.getPublicOrRowOwnedControllers()).check(classes);
        }
        if (!options.isWorkflowService()) {
            noFlowableOutsideWorkflow().check(classes);
        }
        if (options.isAuthService()) {
            authMustNotUseOperLog().check(classes);
        }
        if (options.isReactiveGateway()) {
            gatewayMustStayReactive().check(classes);
        } else {
            servletServiceMustNotMixReactiveGateway().check(classes);
        }
    }

    private static boolean isSerialVersionUidField(JavaField field) {
        return "serialVersionUID".equals(field.getName())
                && field.getModifiers().contains(JavaModifier.STATIC)
                && field.getModifiers().contains(JavaModifier.FINAL)
                && "long".equals(field.getRawType().getName());
    }
}
