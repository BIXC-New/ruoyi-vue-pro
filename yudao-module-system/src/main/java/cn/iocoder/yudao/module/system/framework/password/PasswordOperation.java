package cn.iocoder.yudao.module.system.framework.password;

import java.util.Arrays;

/** 固定用途，不从客户端传入的 terminal、算法或 URL 动态决定安全策略。 */
public enum PasswordOperation {
    ADMIN_LOGIN(true, "POST", "/system/auth/login", "username"),
    ADMIN_REGISTER(true, "POST", "/system/auth/register", "username"),
    ADMIN_RESET(true, "POST", "/system/auth/reset-password", "mobile"),
    ADMIN_CHANGE(true, "PUT", "/system/user/profile/update-password", null),
    MEMBER_LOGIN(false, "POST", "/member/auth/login", "mobile"),
    MEMBER_REGISTER(false, "POST", "/member/auth/register", "mobile"),
    MEMBER_RESET(false, "PUT", "/member/user/reset-password", "mobile"),
    MEMBER_CHANGE(false, "PUT", "/member/user/update-password", null);

    final boolean admin;
    final String method;
    final String path;
    final String accountField;

    PasswordOperation(boolean admin, String method, String path, String accountField) {
        this.admin = admin;
        this.method = method;
        this.path = path;
        this.accountField = accountField;
    }

    static PasswordOperation resolve(boolean admin, String path) {
        return Arrays.stream(values()).filter(op -> op.admin == admin && op.path.equals(path))
                .findFirst().orElseThrow(PasswordEnvelope::invalid);
    }
}
