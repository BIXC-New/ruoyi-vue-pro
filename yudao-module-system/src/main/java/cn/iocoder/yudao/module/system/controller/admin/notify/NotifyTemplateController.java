package cn.iocoder.yudao.module.system.controller.admin.notify;

import cn.iocoder.yudao.framework.common.enums.CommonStatusEnum;
import cn.iocoder.yudao.framework.common.enums.UserTypeEnum;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.framework.common.util.object.BeanUtils;
import cn.iocoder.yudao.module.system.controller.admin.notify.vo.template.*;
import cn.iocoder.yudao.module.system.service.notify.NotifyRecipientRoleService;
import cn.iocoder.yudao.module.system.service.notify.NotifyRecipientScope;
import cn.iocoder.yudao.module.system.service.permission.PlatformAdminGuard;
import cn.iocoder.yudao.module.system.dal.dataobject.notify.NotifyTemplateDO;
import cn.iocoder.yudao.module.system.service.notify.NotifySendService;
import cn.iocoder.yudao.module.system.service.notify.NotifyTemplateService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.Set;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.framework.common.exception.enums.GlobalErrorCodeConstants.BAD_REQUEST;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;

@Tag(name = "管理后台 - 站内信模版", description = "维护全局站内信模板，以及各租户自己的接收角色与发信操作。")
@RestController
@RequestMapping("/system/notify-template")
@Validated
public class NotifyTemplateController {

    @Resource
    private NotifyTemplateService notifyTemplateService;

    @Resource
    private NotifySendService notifySendService;

    @Resource
    private NotifyRecipientRoleService notifyRecipientRoleService;

    @Resource
    private PlatformAdminGuard platformAdminGuard;
    @Resource
    private NotifyRecipientScope notifyRecipientScope;

    @GetMapping("/edit-scope")
    @Operation(summary = "查询当前站内信模板操作范围", description = "区分全局模板与本租户接收设置；实际写入仍须同时通过对应按钮权限及服务端范围校验。")
    @PreAuthorize("@ss.hasPermission('system:notify-template:query')")
    public CommonResult<EditScope> getEditScope() {
        return success(new EditScope(platformAdminGuard.isPlatformAdmin(), notifyRecipientScope.isOwnTenant(),
                notifyRecipientScope.maySend()));
    }
    public record EditScope(boolean global, boolean ownTenant, boolean maySend) {}

    @GetMapping("/recipient-roles")
    @Operation(summary = "查询当前租户模板接收角色", description = "查询当前租户为该模板配置的接收角色，不返回其他租户配置。")
    @PreAuthorize("@notifyRecipientScope.isOwnTenant() and @ss.hasAnyPermissions('system:notify-template:recipient-update', 'system:notify-template:send-notify')")
    public CommonResult<List<Long>> getRecipientRoles(@Parameter(description = "站内信模版记录的编号。") @RequestParam("id") @Positive Long id) {
        return success(notifyRecipientRoleService.getRoleIds(id));
    }

    @GetMapping("/recipient-role-options")
    @Operation(summary = "列出当前租户可用接收角色", description = "返回可用于消息接收配置的当前租户角色列表。")
    @PreAuthorize("@notifyRecipientScope.isOwnTenant() and @ss.hasPermission('system:notify-template:recipient-update')")
    public CommonResult<List<NotifyRecipientRoleService.RoleOption>> getRecipientRoleOptions() {
        return success(notifyRecipientRoleService.getRoleOptions());
    }

    @PutMapping("/recipient-roles")
    @Operation(summary = "设置当前租户模板接收角色", description = "保存当前租户为该模板配置的接收角色，不修改全局模板正文。")
    @PreAuthorize("@notifyRecipientScope.isOwnTenant() and @ss.hasPermission('system:notify-template:recipient-update')")
    public CommonResult<Boolean> updateRecipientRoles(@Valid @RequestBody RecipientRoleUpdate req) {
        notifyRecipientRoleService.updateRoleIds(req.id(), req.roleIds());
        return success(true);
    }

    @PostMapping("/send-to-roles")
    @Operation(summary = "向模板配置的角色发送站内信", description = "按当前租户配置的接收角色发送站内信，同一角色配置不影响其他租户。")
    @PreAuthorize("@notifyRecipientScope.isOwnTenant() and @ss.hasPermission('system:notify-template:send-notify')")
    public CommonResult<Integer> sendToRoles(@Valid @RequestBody SendToRoles req) {
        return success(notifySendService.sendToConfiguredRoles(req.id(), req.templateParams()));
    }

    public record RecipientRoleUpdate(@NotNull @Positive Long id,
                                      @NotNull @Size(max = 200) Set<@NotNull @Positive Long> roleIds) {}
    public record SendToRoles(@NotNull @Positive Long id, Map<String, Object> templateParams) {}

    @PostMapping("/create")
    @Operation(summary = "创建站内信模版", description = "仅平台管理员可新增全局模板；接收角色由各租户独立配置。")
    @PreAuthorize("@platformAdminGuard.isPlatformAdmin() and @ss.hasPermission('system:notify-template:create')")
    public CommonResult<Long> createNotifyTemplate(@Valid @RequestBody NotifyTemplateSaveReqVO createReqVO) {
        return success(notifyTemplateService.createNotifyTemplate(createReqVO));
    }

    @PutMapping("/update")
    @Operation(summary = "更新站内信模版", description = "仅平台管理员可更改各租户共同使用的模板正文及启停状态。")
    @PreAuthorize("@platformAdminGuard.isPlatformAdmin() and @ss.hasPermission('system:notify-template:update')")
    public CommonResult<Boolean> updateNotifyTemplate(@Valid @RequestBody NotifyTemplateSaveReqVO updateReqVO) {
        notifyTemplateService.updateNotifyTemplate(updateReqVO);
        return success(true);
    }

    @DeleteMapping("/delete")
    @Operation(summary = "删除站内信模版", description = "按请求中的编号或清理条件删除站内信模版记录，请先确认所选范围。需要该操作对应的后台授权。")
    @Parameter(name = "id", description = "编号", required = true)
    @PreAuthorize("@platformAdminGuard.isPlatformAdmin() and @ss.hasPermission('system:notify-template:delete')")
    public CommonResult<Boolean> deleteNotifyTemplate(@RequestParam("id") Long id) {
        notifyTemplateService.deleteNotifyTemplate(id);
        return success(true);
    }

    @DeleteMapping("/delete-list")
    @Operation(summary = "批量删除站内信模版", description = "按请求中的编号或清理条件删除站内信模版记录，请先确认所选范围。需要该操作对应的后台授权。")
    @Parameter(name = "ids", description = "编号列表", required = true)
    @PreAuthorize("@platformAdminGuard.isPlatformAdmin() and @ss.hasPermission('system:notify-template:delete')")
    public CommonResult<Boolean> deleteNotifyTemplateList(@RequestParam("ids") List<Long> ids) {
        notifyTemplateService.deleteNotifyTemplateList(ids);
        return success(true);
    }

    @GetMapping("/get")
    @Operation(summary = "获得站内信模版", description = "根据请求条件读取站内信模版；未命中时按现有查询规则返回。需要该操作对应的后台授权。")
    @Parameter(name = "id", description = "编号", required = true, example = "1024")
    @PreAuthorize("@ss.hasPermission('system:notify-template:query')")
    public CommonResult<NotifyTemplateRespVO> getNotifyTemplate(@RequestParam("id") Long id) {
        NotifyTemplateDO template = notifyTemplateService.getNotifyTemplate(id);
        return success(BeanUtils.toBean(template, NotifyTemplateRespVO.class));
    }

    @GetMapping("/page")
    @Operation(summary = "获得站内信模版分页", description = "按请求条件分页查询站内信模版，返回当前页记录和总数。需要该操作对应的后台授权。")
    @PreAuthorize("@ss.hasPermission('system:notify-template:query')")
    public CommonResult<PageResult<NotifyTemplateRespVO>> getNotifyTemplatePage(@Valid NotifyTemplatePageReqVO pageVO) {
        PageResult<NotifyTemplateDO> pageResult = notifyTemplateService.getNotifyTemplatePage(pageVO);
        return success(BeanUtils.toBean(pageResult, NotifyTemplateRespVO.class));
    }

    @GetMapping({"/list-all-simple", "/simple-list"})
    @Operation(summary = "获得站内信模版精简列表", description = "只包含被开启的站内信模版，主要用于前端的下拉选项")
    public CommonResult<List<NotifyTemplateSimpleRespVO>> getSimpleNotifyTemplateList() {
        List<NotifyTemplateDO> list = notifyTemplateService.getNotifyTemplateListByStatus(
                CommonStatusEnum.ENABLE.getStatus());
        return success(BeanUtils.toBean(list, NotifyTemplateSimpleRespVO.class));
    }

    @PostMapping("/send-notify")
    @Operation(summary = "发送站内信", description = "使用指定站内信模板向指定接收人发信；模板参数须符合定义。")
    @PreAuthorize("@notifyRecipientScope.maySend() and @ss.hasPermission('system:notify-template:send-notify')")
    public CommonResult<Long> sendNotify(@Valid @RequestBody NotifyTemplateSendReqVO sendReqVO) {
        if (UserTypeEnum.MEMBER.getValue().equals(sendReqVO.getUserType())) {
            NotifyTemplateDO template = notifyTemplateService.getNotifyTemplateByCodeFromCache(sendReqVO.getTemplateCode());
            if (template != null) {
                notifyRecipientRoleService.checkManualMemberAllowed(template.getId());
            }
            return success(notifySendService.sendSingleNotifyToMember(sendReqVO.getUserId(),
                    sendReqVO.getTemplateCode(), sendReqVO.getTemplateParams()));
        } else if (UserTypeEnum.ADMIN.getValue().equals(sendReqVO.getUserType())) {
            return success(notifySendService.sendSingleNotifyToAdmin(sendReqVO.getUserId(),
                    sendReqVO.getTemplateCode(), sendReqVO.getTemplateParams()));
        }
        throw exception(BAD_REQUEST);
    }
}
