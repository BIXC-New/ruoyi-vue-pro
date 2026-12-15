package cn.iocoder.yudao.module.infra.framework.monitor.config;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.PropertySource;

import java.util.LinkedHashMap;
import java.util.Map;

/** Evaluate profile intent after ConfigData, and keep remote diagnostics closed by default. */
public final class DiagnosticsEnvironmentPostProcessor implements EnvironmentPostProcessor, Ordered {

    public static final String LOCAL = "yudao.diagnostics.local-enabled";

    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE;
    }

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        boolean local = explicitlyLocal(environment);
        Map<String, Object> overrides = new LinkedHashMap<>();
        overrides.put(LOCAL, local);
        if (!local) {
            overrides.put("management.endpoints.web.base-path", "/actuator");
            overrides.put("management.endpoints.web.discovery.enabled", false);
            overrides.put("management.endpoints.web.exposure.include", "health");
            overrides.put("management.endpoints.web.exposure.exclude", "");
            overrides.put("management.endpoints.jmx.exposure.exclude", "*");
            overrides.put("management.endpoints.access.default", "none");
            overrides.put("management.endpoints.access.max-permitted", "read-only");
            overrides.put("management.endpoint.health.access", "read-only");
            overrides.put("management.endpoint.health.show-details", "never");
            overrides.put("management.endpoint.health.show-components", "never");
            overrides.put("management.endpoint.health.probes.enabled", false);
            overrides.put("springdoc.api-docs.enabled", false);
            overrides.put("springdoc.swagger-ui.enabled", false);
            overrides.put("knife4j.enable", false);
            overrides.put("knife4j.production", true);
            overrides.put("spring.datasource.druid.stat-view-servlet.enabled", false);
            overrides.put("spring.datasource.druid.web-stat-filter.enabled", false);
            overrides.put("spring.boot.admin.client.enabled", false);
            overrides.put("spring.boot.admin.server.enabled", false);
        }
        environment.getPropertySources().addFirst(new MapPropertySource("diagnosticsPolicy", overrides));
    }

    static boolean explicitlyLocal(ConfigurableEnvironment environment) {
        if (environment.getActiveProfiles().length != 1 || !"local".equals(environment.getActiveProfiles()[0])) {
            return false;
        }
        // ConfigData falls back to active=local; never interpret that as local operator consent.
        for (String source : new String[]{"commandLineArgs", "systemProperties", "systemEnvironment"}) {
            PropertySource<?> propertySource = environment.getPropertySources().get(source);
            if (propertySource != null) {
                Object explicit = propertySource.getProperty("spring.profiles.active");
                if (explicit != null) {
                    return "local".equals(explicit.toString().trim());
                }
            }
        }
        return false;
    }
}
