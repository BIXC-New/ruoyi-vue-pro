package cn.iocoder.yudao.module.infra.framework.monitor.config;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import jakarta.servlet.Filter;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringJUnitWebConfig(classes = {RemoteDiagnosticsSecurityConfiguration.class, RemoteDiagnosticsSecurityConfigurationTest.Fixture.class})
class RemoteDiagnosticsSecurityConfigurationTest {

    @Autowired
    private WebApplicationContext web;
    @Autowired
    private Filter springSecurityFilterChain;

    @Test
    void healthRemainsReadableAndDiagnosticsAreDeniedBeforeBroadBusinessRules() throws Exception {
        var mvc = MockMvcBuilders.webAppContextSetup(web).addFilters(springSecurityFilterChain).build();
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
        mvc.perform(head("/actuator/health")).andExpect(status().isOk());
        for (String path : new String[]{"/actuator", "/actuator/env", "/actuator/health/readiness", "/druid/",
                "/v3/api-docs", "/swagger-ui/index.html", "/doc.html", "/webjars/anything.js"}) {
            mvc.perform(get(path)).andExpect(status().isForbidden());
        }
        mvc.perform(post("/actuator/health")).andExpect(status().isForbidden());
        mvc.perform(get("/storefront-fixture")).andExpect(status().isOk());
    }

    @EnableWebMvc
    @EnableWebSecurity
    static class Fixture {
        @Bean
        @Order(2)
        SecurityFilterChain app(HttpSecurity http) throws Exception {
            return http.authorizeHttpRequests(c -> c.anyRequest().permitAll()).build();
        }

        @Bean
        Routes routes() {
            return new Routes();
        }
    }

    @RestController
    static class Routes {
        @RequestMapping({"/actuator/**", "/druid/**", "/v3/api-docs", "/swagger-ui/**", "/doc.html",
                "/webjars/**", "/storefront-fixture"})
        String route() {
            return "fixture";
        }
    }
}
