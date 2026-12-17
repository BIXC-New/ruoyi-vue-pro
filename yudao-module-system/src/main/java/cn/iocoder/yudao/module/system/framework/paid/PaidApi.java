package cn.iocoder.yudao.module.system.framework.paid;

import java.lang.annotation.*;

/** 将实际控制器方法纳入收费资源入口限流，同一资源的多个入口共享 IP 配额。 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface PaidApi {
    Resource value();

    enum Resource { SMS, TRACKING, LOCAL_DELIVERY, ADDRESS_SUGGESTION }
}
