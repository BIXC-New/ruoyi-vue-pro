package cn.iocoder.yudao.module.member.controller.app.auth;

import cn.iocoder.yudao.module.system.framework.paid.PaidApi;
import cn.hutool.core.util.StrUtil;
import cn.iocoder.yudao.framework.common.enums.UserTypeEnum;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.security.config.SecurityProperties;
import cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils;
import cn.iocoder.yudao.module.member.controller.app.auth.vo.*;
import cn.iocoder.yudao.module.member.convert.auth.AuthConvert;
import cn.iocoder.yudao.module.member.service.auth.MemberAuthService;
import cn.iocoder.yudao.module.system.api.social.SocialClientApi;
import cn.iocoder.yudao.module.system.api.social.dto.SocialWxJsapiSignatureRespDTO;
import cn.iocoder.yudao.framework.apilog.core.annotation.ApiAccessLog;
import cn.iocoder.yudao.module.system.framework.captcha.core.LoginChallengePolicy;
import cn.iocoder.yudao.module.system.framework.password.PasswordBody;
import cn.iocoder.yudao.module.system.framework.password.PasswordOperation;
import cn.iocoder.yudao.module.system.framework.browser.BrowserAuthPolicy;
import jakarta.servlet.http.HttpServletResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.Parameters;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.extern.slf4j.Slf4j;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import jakarta.annotation.Resource;
import jakarta.annotation.security.PermitAll;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

import static cn.iocoder.yudao.framework.web.core.util.MallAppWechatCompatibility.requireLegacy;
import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;
import static cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils.getLoginUserId;

@Tag(name = "用户 APP - 认证", description = "处理会员注册、登录、会话和第三方授权。")
@RestController
@RequestMapping("/member/auth")
@Validated
@Slf4j
public class AppAuthController {

    @Resource
    private MemberAuthService authService;

    @Resource
    private SocialClientApi socialClientApi;

    @Resource
    private SecurityProperties securityProperties;

    @Resource
    private BrowserAuthPolicy browserAuthPolicy;

    @PostMapping("/register")
    @PasswordBody(PasswordOperation.MEMBER_REGISTER)
    @ApiAccessLog(requestEnable = false, responseEnable = false)
    @Operation(summary = "使用手机验证码注册", description = "使用注册场景的手机验证码创建会员并返回会话信息；注册不以达到购买年龄为前提。")
    @PermitAll
    public CommonResult<AppAuthLoginRespVO> register(@RequestBody @Valid AppAuthRegisterReqVO reqVO) {
        return success(authService.register(reqVO));
    }

    @PostMapping("/login")
    @PasswordBody(PasswordOperation.MEMBER_LOGIN)
    @ApiAccessLog(requestEnable = false, responseEnable = false)
    @Operation(summary = "使用手机 + 密码登录", description = "校验会员人机凭证和密码，成功后建立会话；连续输错按租户及账号暂时限制密码登录，锁定期间不延长。")
    @PermitAll
    public CommonResult<AppAuthLoginRespVO> login(@RequestBody @Valid AppAuthLoginReqVO reqVO) {
        requireLegacy(isWechat(reqVO.getSocialType()));
        return success(authService.login(reqVO));
    }

    @PostMapping("/logout")
    @Operation(summary = "登出系统", description = "使当前登录会话退出，不注销会员账户。")
    @PermitAll
    public CommonResult<Boolean> logout(HttpServletRequest request, HttpServletResponse response) {
        browserAuthPolicy.logout(request, response);
        String token = SecurityFrameworkUtils.obtainAuthorization(request,
                securityProperties.getTokenHeader(), securityProperties.getTokenParameter());
        if (StrUtil.isNotBlank(token)) {
            authService.logout(token);
        }
        return success(true);
    }

    @PostMapping(value = "/refresh-token", consumes = "application/json")
    @ApiAccessLog(requestEnable = false, responseEnable = false)
    @Operation(summary = "刷新令牌", description = "使用有效的刷新凭据续期会话；不接受其他账户的会话凭据。")
    @Parameter(name = "refreshToken", description = "刷新令牌", required = true)
    @PermitAll
    public CommonResult<AppAuthLoginRespVO> refreshToken(@RequestBody RefreshTokenRequest input, HttpServletRequest request) {
        return success(authService.refreshToken(browserAuthPolicy.refreshInput(request, input.refreshToken())));
    }

    // ========== 短信登录相关 ==========

    @PostMapping("/sms-login")
    @Operation(summary = "使用手机 + 验证码登录", description = "验证短信登录凭据后建立会员会话，不以达到购买年龄为前提。")
    @PermitAll
    public CommonResult<AppAuthLoginRespVO> smsLogin(@RequestBody @Valid AppAuthSmsLoginReqVO reqVO) {
        requireLegacy(isWechat(reqVO.getSocialType()));
        return success(authService.smsLogin(reqVO));
    }

    @PaidApi(PaidApi.Resource.SMS)
    @PostMapping("/send-sms-code")
    @Operation(summary = "发送手机验证码", description = "仅未登录请求可申请登录短信（1），修改手机或密码（2、3）须已登录；找回密码和注册（4、5）沿用原校验。")
    @PermitAll
    public CommonResult<Boolean> sendSmsCode(@RequestBody @Valid AppAuthSmsSendReqVO reqVO) {
        LoginChallengePolicy.checkMemberSms(reqVO.getScene());
        authService.sendSmsCode(getLoginUserId(), reqVO);
        return success(true);
    }

    @PostMapping("/validate-sms-code")
    @Operation(summary = "校验手机验证码", description = "只校验本端场景，登录短信（1）仅限未登录请求，修改手机或密码（2、3）须已登录；不创建会话。")
    @PermitAll
    public CommonResult<Boolean> validateSmsCode(@RequestBody @Valid AppAuthSmsValidateReqVO reqVO) {
        LoginChallengePolicy.checkMemberSms(reqVO.getScene());
        authService.validateSmsCode(getLoginUserId(), reqVO);
        return success(true);
    }

    // ========== 社交登录相关 ==========

    @GetMapping("/social-auth-redirect")
    @Operation(summary = "社交授权的跳转", description = "生成跳往指定社交平台的授权地址；客户端需按授权流程处理回跳。")
    @Parameters({
            @Parameter(name = "type", description = "社交类型", required = true),
            @Parameter(name = "redirectUri", description = "回调路径")
    })
    @PermitAll
    public CommonResult<String> socialAuthRedirect(@RequestParam("type") Integer type,
                                                   @RequestParam("redirectUri") String redirectUri) {
        requireLegacy(isWechat(type));
        return CommonResult.success(authService.getSocialAuthorizeUrl(type, redirectUri));
    }

    @PostMapping("/social-login")
    @Operation(summary = "社交快捷登录，使用 code 授权码", description = "使用合法的第三方授权凭据登录已绑定的会员账户。")
    @PermitAll
    public CommonResult<AppAuthLoginRespVO> socialLogin(@RequestBody @Valid AppAuthSocialLoginReqVO reqVO) {
        requireLegacy(isWechat(reqVO.getType()));
        return success(authService.socialLogin(reqVO));
    }

    @PostMapping("/weixin-mini-app-login")
    @Operation(summary = "微信小程序的一键登录", description = "使用微信小程序提供的授权结果完成会员登录；购买资格在下单环节单独校验。")
    @PermitAll
    public CommonResult<AppAuthLoginRespVO> weixinMiniAppLogin(@RequestBody @Valid AppAuthWeixinMiniAppLoginReqVO reqVO) {
        requireLegacy(true);
        return success(authService.weixinMiniAppLogin(reqVO));
    }

    @PostMapping("/create-weixin-jsapi-signature")
    @Operation(summary = "创建微信 JS SDK 初始化所需的签名",
            description = "为指定页面地址生成微信网页接口的初始化签名，不用于会员登录。")
    @PermitAll
    public CommonResult<SocialWxJsapiSignatureRespDTO> createWeixinMpJsapiSignature(@Parameter(description = "用于微信网页签名的页面地址") @RequestParam("url") String url) {
        requireLegacy(true);
        SocialWxJsapiSignatureRespDTO signature = socialClientApi.createWxMpJsapiSignature(
                UserTypeEnum.MEMBER.getValue(), url);
        return success(AuthConvert.INSTANCE.convert(signature));
    }

    public record RefreshTokenRequest(String refreshToken) {}


    private static boolean isWechat(Integer type) {
        return type != null && java.util.Arrays.stream(cn.iocoder.yudao.module.system.enums.social.SocialTypeEnum.values())
                .anyMatch(platform -> platform.name().startsWith("WECHAT_") && type.equals(platform.getType()));
    }
}
