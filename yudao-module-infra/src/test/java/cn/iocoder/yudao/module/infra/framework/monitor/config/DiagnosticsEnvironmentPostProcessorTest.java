package cn.iocoder.yudao.module.infra.framework.monitor.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class DiagnosticsEnvironmentPostProcessorTest {
    @Test
    void implicitLocalDoesNotEnableDiagnosticsAndRemoteOverridesCannotReenableThem() {
        var env = fixture(new String[]{"local"}, null);
        apply(env);
        assertFalse(env.getProperty("yudao.diagnostics.local-enabled", Boolean.class, true));
        assertEquals("health", env.getProperty("management.endpoints.web.exposure.include"));
        assertEquals("never", env.getProperty("management.endpoint.health.show-details"));
        for (String option : new String[]{"springdoc.api-docs.enabled", "springdoc.swagger-ui.enabled",
                "knife4j.enable", "spring.datasource.druid.stat-view-servlet.enabled",
                "spring.datasource.druid.web-stat-filter.enabled", "spring.boot.admin.client.enabled",
                "spring.boot.admin.server.enabled"}) {
            assertEquals("false", env.getProperty(option), option);
        }
        assertEquals("*", env.getProperty("management.endpoints.jmx.exposure.exclude"));
    }

    @Test
    void onlyExplicitAndExclusiveLocalPreservesDevelopmentSettings() {
        var local = fixture(new String[]{"local"}, "local");
        apply(local);
        assertEquals("true", local.getProperty("yudao.diagnostics.local-enabled"));
        assertEquals("*", local.getProperty("management.endpoints.web.exposure.include"));
        assertEquals("true", local.getProperty("springdoc.api-docs.enabled"));
        for (String other : new String[]{"dev", "prod", "pro"}) {
            for (String[] profiles : new String[][]{{"local", other}, {other, "local"}, {other}}) {
                var env = fixture(profiles, String.join(",", profiles));
                apply(env);
                assertEquals("false", env.getProperty("yudao.diagnostics.local-enabled"));
                assertEquals("health", env.getProperty("management.endpoints.web.exposure.include"));
            }
        }
    }

    private static StandardEnvironment fixture(String[] profiles, String explicit) {
        var env = new StandardEnvironment();
        env.getPropertySources().remove("systemProperties");
        env.getPropertySources().remove("systemEnvironment");
        env.setActiveProfiles(profiles);
        env.getPropertySources().addLast(new MapPropertySource("simulatedConfigData", Map.of(
                "management.endpoints.web.exposure.include", "*", "yudao.diagnostics.local-enabled", true,
                "springdoc.api-docs.enabled", true, "spring.boot.admin.server.enabled", true)));
        if (explicit != null) {
            env.getPropertySources().addFirst(new MapPropertySource("commandLineArgs", Map.of("spring.profiles.active", explicit)));
        }
        return env;
    }

    private static void apply(StandardEnvironment env) {
        new DiagnosticsEnvironmentPostProcessor().postProcessEnvironment(env, new SpringApplication());
    }
}
