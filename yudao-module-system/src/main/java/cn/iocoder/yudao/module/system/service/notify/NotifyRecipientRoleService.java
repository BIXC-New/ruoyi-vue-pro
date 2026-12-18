package cn.iocoder.yudao.module.system.service.notify;

import cn.iocoder.yudao.framework.common.exception.enums.GlobalErrorCodeConstants;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.framework.tenant.core.util.TenantUtils;
import cn.iocoder.yudao.module.system.dal.mysql.notify.NotifyRecipientRoleMapper;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Set;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.module.system.enums.ErrorCodeConstants.*;

@Service
public class NotifyRecipientRoleService {

    @Resource
    private NotifyRecipientRoleMapper recipientMapper;
    @Resource
    private NotifyTemplateService notifyTemplateService;

    public List<Long> getRoleIds(Long templateId) {
        long tenantId = requiredTenant();
        if (notifyTemplateService.getNotifyTemplate(templateId) == null) {
            throw exception(NOTIFY_TEMPLATE_NOT_EXISTS);
        }
        return recipientMapper.selectRoleIds(tenantId, templateId);
    }

    public List<RoleOption> getRoleOptions() {
        return recipientMapper.selectActiveRoles(requiredTenant()).stream()
                .map(role -> new RoleOption(role.id(), role.name())).toList();
    }

    @Transactional(rollbackFor = Exception.class)
    public void updateRoleIds(Long templateId, Set<Long> roleIds) {
        long tenantId = requiredTenant();
        // 锁定模板行，使首次配置与后续替换串行执行。
        if (recipientMapper.lockTemplate(templateId).isEmpty()) {
            throw exception(NOTIFY_TEMPLATE_NOT_EXISTS);
        }
        for (Long roleId : roleIds) {
            if (recipientMapper.selectActiveRole(tenantId, roleId).isEmpty()) {
                throw exception(NOTIFY_TEMPLATE_RECIPIENT_ROLE_INVALID);
            }
        }
        recipientMapper.deleteRoles(tenantId, templateId);
        recipientMapper.insertRoles(tenantId, templateId, roleIds);
    }

    public List<Long> getAdminRecipientIds(String templateCode) {
        if (TenantContextHolder.getTenantId() == null || TenantContextHolder.isIgnore()) {
            return List.of();
        }
        return recipientMapper.selectAdminIdsByCode(requiredTenant(), templateCode);
    }

    public List<Long> getAdminRecipientIds(Long templateId) {
        return recipientMapper.selectAdminIdsByTemplate(requiredTenant(), templateId);
    }

    public void checkManualMemberAllowed(Long templateId) {
        if (allowSingleTenantLegacySend(templateId)) {
            return;
        }
        if (!recipientMapper.selectRoleIds(requiredTenant(), templateId).isEmpty()) {
            throw exception(NOTIFY_TEMPLATE_RECIPIENT_NOT_ALLOWED);
        }
    }

    public void checkAdminAllowed(Long templateId, Long userId) {
        if (allowSingleTenantLegacySend(templateId)) {
            return;
        }
        long tenantId = requiredTenant();
        Long allowed = recipientMapper.countAllowedAdmins(tenantId, templateId, userId);
        if (allowed == null || allowed == 0) {
            throw exception(NOTIFY_TEMPLATE_RECIPIENT_NOT_ALLOWED);
        }
    }

    private boolean allowSingleTenantLegacySend(Long templateId) {
        if (TenantContextHolder.getTenantId() != null || TenantContextHolder.isIgnore() || TenantUtils.isTenantEnable()) {
            return false;
        }
        // 老版本可完全停用租户，但不得推断租户或绕过已有收件人配置。
        if (!recipientMapper.selectAnyConfiguredRole(templateId).isEmpty()) {
            throw exception(NOTIFY_TEMPLATE_RECIPIENT_NOT_ALLOWED);
        }
        return true;
    }

    private static long requiredTenant() {
        Long tenantId = TenantContextHolder.getTenantId();
        if (tenantId == null || TenantContextHolder.isIgnore()) {
            throw exception(GlobalErrorCodeConstants.FORBIDDEN);
        }
        return tenantId;
    }

    public record RoleOption(Long id, String name) {}
}
