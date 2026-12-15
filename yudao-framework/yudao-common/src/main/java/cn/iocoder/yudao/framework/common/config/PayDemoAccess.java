package cn.iocoder.yudao.framework.common.config;

import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.core.env.Environment;
import org.springframework.core.type.AnnotatedTypeMetadata;

/** Sample payment endpoints and menus are opt-in for local development only. */
public final class PayDemoAccess implements Condition {

    public static final String ENABLED_PROPERTY = "yudao.pay.demo.enabled";

    public static boolean enabled(Environment environment) {
        String[] profiles = environment.getActiveProfiles();
        return profiles.length == 1 && "local".equals(profiles[0])
                && "true".equalsIgnoreCase(environment.getProperty(ENABLED_PROPERTY));
    }

    @Override
    public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
        return enabled(context.getEnvironment());
    }
}
