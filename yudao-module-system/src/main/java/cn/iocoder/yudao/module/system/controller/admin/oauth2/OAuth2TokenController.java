package cn.iocoder.yudao.module.system.controller.admin.oauth2;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.framework.common.util.object.BeanUtils;
import cn.iocoder.yudao.module.system.controller.admin.oauth2.vo.token.OAuth2AccessTokenPageReqVO;
import cn.iocoder.yudao.module.system.controller.admin.oauth2.vo.token.OAuth2AccessTokenRespVO;
import cn.iocoder.yudao.module.system.dal.dataobject.oauth2.OAuth2AccessTokenDO;
import cn.iocoder.yudao.module.system.enums.logger.LoginLogTypeEnum;
import cn.iocoder.yudao.module.system.service.auth.AdminAuthService;
import cn.iocoder.yudao.module.system.service.oauth2.OAuth2TokenService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import cn.iocoder.yudao.framework.security.core.LoginUser;
import cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils;
import cn.iocoder.yudao.framework.common.enums.UserTypeEnum;
import java.util.List;
import java.util.Objects;

import static cn.iocoder.yudao.framework.common.exception.enums.GlobalErrorCodeConstants.FORBIDDEN;
import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;

@Tag(name = "管理后台 - OAuth2.0 令牌", description = "提供OAuth2.0 令牌相关接口，供相应业务页面查询、维护或执行操作。")
@RestController
@org.springframework.validation.annotation.Validated
@RequestMapping("/system/oauth2-token")
public class OAuth2TokenController {

    @Resource
    private OAuth2TokenService oauth2TokenService;
    @Resource
    private AdminAuthService authService;

    @GetMapping("/page")
    @Operation(summary = "获得访问令牌分页", description = "只返回有效期内的")
    @PreAuthorize("@ss.hasPermission('system:oauth2-token:page')")
    public CommonResult<PageResult<OAuth2AccessTokenRespVO>> getAccessTokenPage(@Valid OAuth2AccessTokenPageReqVO reqVO) {
        PageResult<OAuth2AccessTokenDO> pageResult = oauth2TokenService.getAccessTokenPage(reqVO, ownTenant());
        return success(BeanUtils.toBean(pageResult, OAuth2AccessTokenRespVO.class));
    }

    @DeleteMapping("/delete")
    @Operation(summary = "按会话编号强制退出", description = "管理员撤销当前租户的指定会话及同族刷新凭据，不接收或返回凭据明文。")
    @PreAuthorize("@ss.hasPermission('system:oauth2-token:delete')")
    public CommonResult<Boolean> deleteAccessToken(@RequestParam("id") Long id) {
        revoke(id, ownTenant());
        return success(true);
    }

    @DeleteMapping("/delete-list")
    @Operation(summary = "按编号批量撤销本租户会话", description = "仅处理本租户的会话编号；不存在的编号不披露归属。")
    @PreAuthorize("@ss.hasPermission('system:oauth2-token:delete')")
    public CommonResult<Boolean> deleteAccessTokenList(@RequestParam("ids") @jakarta.validation.constraints.Size(max = 100) List<Long> ids) {
        Long tenant = ownTenant();
        ids.forEach(id -> revoke(id, tenant));
        return success(true);
    }

    private Long ownTenant() {
        LoginUser actor = SecurityFrameworkUtils.getLoginUser();
        if (actor == null || !UserTypeEnum.ADMIN.getValue().equals(actor.getUserType())
                || (actor.getVisitTenantId() != null && !Objects.equals(actor.getTenantId(), actor.getVisitTenantId()))) {
            throw exception(FORBIDDEN);
        }
        return actor.getTenantId();
    }

    private void revoke(Long id, Long tenant) {
        String credential = oauth2TokenService.findRevocableSession(id, tenant);
        if (credential != null) {
            authService.logout(credential, LoginLogTypeEnum.LOGOUT_DELETE.getType());
        }
    }
}
