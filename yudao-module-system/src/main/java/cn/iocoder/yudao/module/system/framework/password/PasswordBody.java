package cn.iocoder.yudao.module.system.framework.password;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** 由匹配后的控制器指定用途，避免对原始 URI 做安全判断。 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface PasswordBody {
    PasswordOperation value();
}
