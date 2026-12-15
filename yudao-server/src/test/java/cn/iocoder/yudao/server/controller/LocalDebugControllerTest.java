package cn.iocoder.yudao.server.controller;

import cn.iocoder.yudao.framework.apilog.core.annotation.ApiAccessLog;
import cn.iocoder.yudao.module.infra.framework.monitor.config.DiagnosticsEnvironmentPostProcessor;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.io.support.SpringFactoriesLoader;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockServletContext;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.webAppContextSetup;

class LocalDebugControllerTest {

    @Test
    void implicitAndMixedProfilesNeverRegisterDebugRoute() throws Exception {
        for (String profile : new String[]{"", "dev", "prod", "pro", "local,dev", "prod,local", "local,pro"}) {
            try (var context = context(profile)) {
                assertTrue(context.getBeansOfType(LocalDebugController.class).isEmpty(), profile);
                var mvc = webAppContextSetup(context).build();
                mvc.perform(get("/test")).andExpect(status().isNotFound());
                mvc.perform(get("/admin-api/bpm/local-fixture"))
                        .andExpect(handler().handlerType(DefaultController.class)).andExpect(status().isOk());
            }
        }
    }

    @Test
    void explicitLocalRespondsWithoutReadingOrEchoingRequestData() throws Exception {
        try (var context = context("local")) {
            assertEquals(1, context.getBeansOfType(LocalDebugController.class).size());
            String fixture = "synthetic-marker";
            webAppContextSetup(context).build()
                    .perform(post("/test").param("sample", fixture).header("X-Fixture", fixture)
                            .contentType(MediaType.TEXT_PLAIN).content(fixture))
                    .andExpect(handler().handlerType(LocalDebugController.class))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data").value(true))
                    .andExpect(content().string(not(containsString(fixture))));
            var method = LocalDebugController.class.getDeclaredMethod("test");
            assertEquals(0, method.getParameterCount());
            assertFalse(method.getAnnotation(ApiAccessLog.class).enable());
        }
    }

    @Test
    void diagnosticsProfileResolverIsRegisteredForStartup() {
        var sources = SpringFactoriesLoader.loadFactoryNames(
                org.springframework.boot.env.EnvironmentPostProcessor.class, getClass().getClassLoader());
        assertTrue(sources.contains(DiagnosticsEnvironmentPostProcessor.class.getName()));
    }

    private static AnnotationConfigWebApplicationContext context(String profile) {
        var context = new AnnotationConfigWebApplicationContext();
        context.setServletContext(new MockServletContext());
        var env = context.getEnvironment();
        env.getPropertySources().remove("systemProperties");
        env.getPropertySources().remove("systemEnvironment");
        // Even an attempted YAML override cannot opt in to diagnostics without an explicit local profile.
        env.getPropertySources().addLast(new MapPropertySource("configDataFixture",
                Map.of("spring.profiles.active", "local", DiagnosticsEnvironmentPostProcessor.LOCAL, "true")));
        if (!profile.isEmpty()) {
            env.getPropertySources().addFirst(new MapPropertySource("commandLineArgs", Map.of("spring.profiles.active", profile)));
        }
        env.setActiveProfiles(profile.isEmpty() ? new String[]{"local"} : profile.split(","));
        new DiagnosticsEnvironmentPostProcessor().postProcessEnvironment(env, new SpringApplication());
        context.register(Mvc.class, LocalDebugController.class, DefaultController.class);
        context.refresh();
        return context;
    }

    @EnableWebMvc
    static class Mvc {}
}
