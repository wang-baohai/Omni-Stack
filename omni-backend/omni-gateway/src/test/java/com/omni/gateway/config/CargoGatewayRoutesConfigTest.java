package com.omni.gateway.config;

import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import java.io.InputStream;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 航空货运三服务（flight / pricing / booking）网关路由与内部接口阻断配置单测
 */
class CargoGatewayRoutesConfigTest {

    @Test
    @SuppressWarnings("unchecked")
    void cargoServiceRoutesAndInternalBlocksShouldBeConfigured() {
        Yaml yaml = new Yaml();
        InputStream in = getClass().getClassLoader().getResourceAsStream("application.yml");
        assertThat(in).isNotNull();

        Map<String, Object> root = yaml.load(in);
        Map<String, Object> spring = (Map<String, Object>) root.get("spring");
        Map<String, Object> cloud = (Map<String, Object>) spring.get("cloud");
        Map<String, Object> gateway = (Map<String, Object>) cloud.get("gateway");
        Map<String, Object> server = (Map<String, Object>) gateway.get("server");
        Map<String, Object> webflux = (Map<String, Object>) server.get("webflux");
        List<Map<String, Object>> routes = (List<Map<String, Object>>) webflux.get("routes");

        Map<String, Map<String, Object>> byId = routes.stream()
                .collect(Collectors.toMap(r -> String.valueOf(r.get("id")), Function.identity()));

        assertServiceRoute(byId, "omni-flight", "lb://omni-flight", "Path=/api/flight/**");
        assertServiceRoute(byId, "omni-pricing", "lb://omni-pricing", "Path=/api/pricing/**");
        assertServiceRoute(byId, "omni-booking", "lb://omni-booking", "Path=/api/booking/**");

        assertBlockRoute(byId, "block-internal-flight", "Path=/omni-flight/internal/**,/omni-flight/api/internal/**");
        assertBlockRoute(byId, "block-internal-pricing", "Path=/omni-pricing/internal/**,/omni-pricing/api/internal/**");
        assertBlockRoute(byId, "block-internal-booking", "Path=/omni-booking/internal/**,/omni-booking/api/internal/**");
    }

    @SuppressWarnings("unchecked")
    private void assertServiceRoute(Map<String, Map<String, Object>> byId,
                                    String id,
                                    String expectedUri,
                                    String expectedPredicate) {
        Map<String, Object> route = byId.get(id);
        assertThat(route).as("route %s should exist", id).isNotNull();
        assertThat(route.get("uri")).isEqualTo(expectedUri);
        List<String> predicates = (List<String>) route.get("predicates");
        assertThat(predicates).contains(expectedPredicate);
    }

    @SuppressWarnings("unchecked")
    private void assertBlockRoute(Map<String, Map<String, Object>> byId,
                                  String id,
                                  String expectedPredicate) {
        Map<String, Object> route = byId.get(id);
        assertThat(route).as("block route %s should exist", id).isNotNull();
        assertThat(route.get("uri")).isEqualTo("no://op");
        List<String> predicates = (List<String>) route.get("predicates");
        assertThat(predicates).contains(expectedPredicate);
        List<String> filters = (List<String>) route.get("filters");
        assertThat(filters).contains("SetStatus=404");
    }
}
