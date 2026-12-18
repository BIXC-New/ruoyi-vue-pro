package cn.iocoder.yudao.module.system.framework.captcha.core;

import cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils;
import cn.iocoder.yudao.module.system.enums.sms.SmsSceneEnum;

import static cn.iocoder.yudao.framework.common.exception.enums.GlobalErrorCodeConstants.BAD_REQUEST;
import static cn.iocoder.yudao.framework.common.exception.enums.GlobalErrorCodeConstants.FORBIDDEN;
import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;

/**
 * 登录挑战仅供未登录请求使用。PermitAll 允许匿名访问，但不会跳过令牌校验。
 * 只认框架校验后的用户，不能以 Authorization 头或刷新 Cookie 的存在判定登录。
 */
public final class LoginChallengePolicy {

    private LoginChallengePolicy() {
    }

    public static void requireGuest() {
        if (SecurityFrameworkUtils.getLoginUser() != null) {
            throw exception(FORBIDDEN);
        }
    }

    /** 管理员仅可申请登录或找回密码短信，不开放注册。 */
    public static void checkAdminSms(Integer scene) {
        if (SmsSceneEnum.ADMIN_MEMBER_LOGIN.getScene().equals(scene)) {
            requireGuest();
        } else if (!SmsSceneEnum.ADMIN_MEMBER_RESET_PASSWORD.getScene().equals(scene)) {
            throw exception(BAD_REQUEST);
        }
    }

    /** 共用的短信枚举包含后台场景；发送和校验入口均只允许本端用途。 */
    public static void checkMemberSms(Integer scene) {
        SmsSceneEnum purpose = SmsSceneEnum.getCodeByScene(scene);
        if (purpose == null) {
            throw exception(BAD_REQUEST);
        }
        switch (purpose) {
            case MEMBER_LOGIN -> requireGuest();
            case MEMBER_UPDATE_MOBILE, MEMBER_VERIFY_OLD_MOBILE, MEMBER_UPDATE_PASSWORD -> {
                if (SecurityFrameworkUtils.getLoginUserId() == null) {
                    throw exception(FORBIDDEN);
                }
            }
            case MEMBER_REGISTER, MEMBER_RESET_PASSWORD -> { /* 保留原注册及密码找回校验。 */ }
            default -> throw exception(BAD_REQUEST);
        }
    }
}
