package cn.iocoder.yudao.module.infra.framework.monitor.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = DiagnosticsEnvironmentPostProcessor.LOCAL, havingValue = "false", matchIfMissing = true)
public class RemoteDiagnosticsSecurityConfiguration {

    @Bean("remoteDiagnosticsSecurityFilterChain")
    @Order(0)
    SecurityFilterChain remoteDiagnosticsSecurityFilterChain(HttpSecurity http) throws Exception {
        return http.securityMatcher("/actuator", "/actuator/**", "/druid", "/druid/**",
                        "/v3/api-docs", "/v3/api-docs.yaml", "/v3/api-docs/**", "/swagger-ui.html", "/swagger-ui/**", "/doc.html",
                        "/webjars/**")
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.GET, "/actuator/health").permitAll()
                        .requestMatchers(HttpMethod.HEAD, "/actuator/health").permitAll()
                        .anyRequest().denyAll())
                .build();
    }
}
