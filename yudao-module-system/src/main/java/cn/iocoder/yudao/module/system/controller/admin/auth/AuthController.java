package cn.iocoder.yudao.module.system.controller.admin.auth;

import cn.iocoder.yudao.module.system.framework.paid.PaidApi;
import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import cn.iocoder.yudao.framework.apilog.core.annotation.ApiAccessLog;
import cn.iocoder.yudao.module.system.framework.captcha.core.LoginChallengePolicy;
import cn.iocoder.yudao.framework.common.enums.CommonStatusEnum;
import cn.iocoder.yudao.framework.common.enums.UserTypeEnum;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.datapermission.core.annotation.DataPermission;
import cn.iocoder.yudao.framework.security.config.SecurityProperties;
import cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils;
import cn.iocoder.yudao.module.system.controller.admin.auth.vo.*;
import cn.iocoder.yudao.module.system.convert.auth.AuthConvert;
import cn.iocoder.yudao.module.system.dal.dataobject.permission.MenuDO;
import cn.iocoder.yudao.module.system.dal.dataobject.permission.RoleDO;
import cn.iocoder.yudao.module.system.dal.dataobject.user.AdminUserDO;
import cn.iocoder.yudao.module.system.enums.logger.LoginLogTypeEnum;
import cn.iocoder.yudao.module.system.service.auth.AdminAuthQrcodeService;
import cn.iocoder.yudao.module.system.service.auth.AdminAuthService;
import cn.iocoder.yudao.module.system.service.permission.MenuService;
import cn.iocoder.yudao.module.system.service.permission.PermissionService;
import cn.iocoder.yudao.module.system.service.permission.RoleService;
import cn.iocoder.yudao.module.system.service.social.SocialClientService;
import cn.iocoder.yudao.module.system.service.user.AdminUserService;
import cn.iocoder.yudao.module.system.framework.password.PasswordBody;
import cn.iocoder.yudao.module.system.framework.password.PasswordOperation;
import cn.iocoder.yudao.module.system.framework.browser.BrowserAuthPolicy;
import jakarta.servlet.http.HttpServletResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.Parameters;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.annotation.security.PermitAll;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.Collections;
import java.util.List;
import java.util.Set;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;
import static cn.iocoder.yudao.framework.common.util.collection.CollectionUtils.convertSet;
import static cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils.getLoginUserId;

@Tag(name = "管理后台 - 认证", description = "管理端账号登录、续期、注销与自助找回；包含短信、第三方和扫码登录。")
@RestController
@RequestMapping("/system/auth")
@Validated
public class AuthController {

    @Resource
    private AdminAuthService authService;
    @Resource
    private AdminAuthQrcodeService authQrcodeService;
    @Resource
    private AdminUserService userService;
    @Resource
    private RoleService roleService;
    @Resource
    private MenuService menuService;
    @Resource
    private PermissionService permissionService;
    @Resource
    private SocialClientService socialClientService;

    @Resource
    private SecurityProperties securityProperties;

    @Resource
    private BrowserAuthPolicy browserAuthPolicy;

    @PostMapping("/login")
    @PasswordBody(PasswordOperation.ADMIN_LOGIN)
    @ApiAccessLog(requestEnable = false, responseEnable = false)
    @PermitAll
    @Operation(summary = "使用账号密码登录", description = "校验一次性人机验证码与管理员账号密码，连续输错按租户及账号暂时限制密码登录；不会自动注册管理员。")
    public CommonResult<AuthLoginRespVO> login(@RequestBody @Valid AuthLoginReqVO reqVO) {
        return success(authService.login(reqVO));
    }

    @PostMapping("/logout")
    @PermitAll
    @Operation(summary = "登出系统", description = "注销请求中携带的管理端登录凭证。浏览器会话按当前启用的凭证模式清理。")
    public CommonResult<Boolean> logout(HttpServletRequest request, HttpServletResponse response) {
        browserAuthPolicy.logout(request, response);
        String token = SecurityFrameworkUtils.obtainAuthorization(request,
                securityProperties.getTokenHeader(), securityProperties.getTokenParameter());
        if (StrUtil.isNotBlank(token)) {
            authService.logout(token, LoginLogTypeEnum.LOGOUT_SELF.getType());
        }
        return success(true);
    }

    @PostMapping(value = "/refresh-token", consumes = "application/json")
    @ApiAccessLog(requestEnable = false, responseEnable = false)
    @PermitAll
    @Operation(summary = "刷新令牌", description = "以 JSON 请求体提交有效的管理端刷新凭证续期；已启用浏览器会话时按该模式刷新，不重新校验密码。")
    @Parameter(name = "refreshToken", description = "刷新令牌", required = true)
    public CommonResult<AuthLoginRespVO> refreshToken(@RequestBody RefreshTokenRequest input, HttpServletRequest request) {
        return success(authService.refreshToken(browserAuthPolicy.refreshInput(request, input.refreshToken())));
    }

    @GetMapping("/get-permission-info")
    @Operation(summary = "获取登录用户的权限信息", description = "返回当前管理员在本次会话中的用户资料、角色和可用菜单，供管理端渲染权限界面。")
    @DataPermission(enable = false) // 忽略数据权限，避免因为过滤，导致无法查询用户。类似：https://t.zsxq.com/LHnrp
    public CommonResult<AuthPermissionInfoRespVO> getPermissionInfo() {
        // 1.1 获得用户信息
        AdminUserDO user = userService.getUser(getLoginUserId());
        if (user == null) {
            return success(null);
        }

        // 1.2 获得角色列表
        Set<Long> roleIds = permissionService.getUserRoleIdListByUserId(getLoginUserId());
        if (CollUtil.isEmpty(roleIds)) {
            return success(AuthConvert.INSTANCE.convert(user, Collections.emptyList(), Collections.emptyList()));
        }
        List<RoleDO> roles = roleService.getRoleList(roleIds);
        roles.removeIf(role -> !CommonStatusEnum.ENABLE.getStatus().equals(role.getStatus())); // 移除禁用的角色

        // 1.3 获得菜单列表
        Set<Long> menuIds = permissionService.getRoleMenuListByRoleId(convertSet(roles, RoleDO::getId));
        List<MenuDO> menuList = menuService.getMenuList(menuIds);
        menuList = menuService.filterDisableMenus(menuList);

        // 2. 拼接结果返回
        return success(AuthConvert.INSTANCE.convert(user, roles, menuList));
    }

    // 管理端不开放自助注册；新增用户须通过具有 system:user:create 权限的管理接口。
    // @PostMapping("/register")
    // @PasswordBody(PasswordOperation.ADMIN_REGISTER)
    // @ApiAccessLog(requestEnable = false, responseEnable = false)
    // @PermitAll
    // @Operation(summary = "注册用户")
    // public CommonResult<AuthLoginRespVO> register(@RequestBody @Valid AuthRegisterReqVO registerReqVO) {
    //     return success(authService.register(registerReqVO));
    // }

    // ========== 短信登录相关 ==========

    @PostMapping("/sms-login")
    @PermitAll
    @Operation(summary = "使用短信验证码登录", description = "验证开户管理员绑定手机号的短信验证码，校验通过后签发登录凭证，不会自动创建管理员。")
    // 可按需开启限流：https://github.com/YunaiV/ruoyi-vue-pro/issues/851
    // @RateLimiter(time = 60, count = 6, keyResolver = ExpressionRateLimiterKeyResolver.class, keyArg = "#reqVO.mobile")
    public CommonResult<AuthLoginRespVO> smsLogin(@RequestBody @Valid AuthSmsLoginReqVO reqVO) {
        return success(authService.smsLogin(reqVO));
    }

    @PaidApi(PaidApi.Resource.SMS)
    @PostMapping("/send-sms-code")
    @PermitAll
    @Operation(summary = "发送手机验证码", description = "仅允许未登录的管理员请求登录短信（21）；找回密码（23）沿用原校验。仅向已有管理员绑定的手机号发送。")
    public CommonResult<Boolean> sendLoginSmsCode(@RequestBody @Valid AuthSmsSendReqVO reqVO) {
        LoginChallengePolicy.checkAdminSms(reqVO.getScene());
        authService.sendSmsCode(reqVO);
        return success(true);
    }

    @PostMapping("/reset-password")
    @PasswordBody(PasswordOperation.ADMIN_RESET)
    @ApiAccessLog(requestEnable = false, responseEnable = false)
    @PermitAll
    @Operation(summary = "重置密码", description = "凭已绑定手机号和有效验证码重设管理端密码，用于无法使用原密码登录时。")
    public CommonResult<Boolean> resetPassword(@RequestBody @Valid AuthResetPasswordReqVO reqVO) {
        authService.resetPassword(reqVO);
        return success(true);
    }

    // ========== 社交登录相关 ==========

    @GetMapping("/social-auth-redirect")
    @PermitAll
    @Operation(summary = "社交授权的跳转", description = "为指定第三方登录平台构建授权跳转地址，本接口不直接签发管理端登录凭证。")
    @Parameters({
            @Parameter(name = "type", description = "社交类型", required = true),
            @Parameter(name = "redirectUri", description = "回调路径")
    })
    public CommonResult<String> socialLogin(@RequestParam("type") Integer type,
                                            @RequestParam("redirectUri") String redirectUri) {
        return success(socialClientService.getAuthorizeUrl(
                type, UserTypeEnum.ADMIN.getValue(), redirectUri));
    }

    @PostMapping("/social-login")
    @PermitAll
    @Operation(summary = "社交快捷登录，使用 code 授权码", description = "适合未登录的用户，但是社交账号已绑定用户")
    public CommonResult<AuthLoginRespVO> socialQuickLogin(@RequestBody @Valid AuthSocialLoginReqVO reqVO) {
        return success(authService.socialLogin(reqVO));
    }

    // ========== 扫码登录相关 ==========

    @PostMapping("/create-qrcode")
    @PermitAll
    @ApiAccessLog(requestEnable = false, responseEnable = false)
    @Operation(summary = "生成扫码登录二维码", description = "创建用于一次管理端扫码登录的临时二维码会话；创建二维码不会直接完成登录。")
    public CommonResult<AuthQrcodeCreateRespVO> createAuthQrcode() {
        return success(authQrcodeService.createAuthQrcode());
    }

    @PostMapping("/confirm-qrcode")
    @Operation(summary = "手机确认扫码登录", description = "由已登录账号确认对应的扫码会话，本接口不返回电脑端登录凭证。")
    public CommonResult<Boolean> confirmAuthQrcode(@RequestBody @Valid AuthQrcodeConfirmReqVO reqVO) {
        authQrcodeService.confirmAuthQrcode(reqVO.getQrcodeId(), getLoginUserId());
        return success(true);
    }

    @PostMapping("/qrcode-login")
    @PermitAll
    @ApiAccessLog(requestEnable = false, responseEnable = false)
    @Operation(summary = "电脑轮询领取扫码登录结果", description = "由发起扫码的电脑轮询临时会话状态；只有完成有效确认后才返回登录结果。")
    public CommonResult<AuthQrcodePollRespVO> qrcodeLogin(@RequestBody @Valid AuthQrcodePollReqVO reqVO) {
        return success(authService.qrcodeLogin(reqVO));
    }

    public record RefreshTokenRequest(String refreshToken) {}

}
