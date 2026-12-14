package cn.iocoder.yudao.module.system.service.user;

import cn.iocoder.yudao.framework.common.enums.UserTypeEnum;
import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.common.util.json.JsonUtils;
import cn.iocoder.yudao.framework.security.core.LoginUser;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.system.controller.admin.user.vo.profile.UserThemeVO;
import cn.iocoder.yudao.module.system.controller.admin.user.vo.profile.UserThemeVO.Preference;
import cn.iocoder.yudao.module.system.dal.mysql.user.AdminUserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import static cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils.getLoginUser;

@Service
@RequiredArgsConstructor
public class UserThemeService {

    private final AdminUserMapper mapper;

    private LoginUser owner() {
        LoginUser user = getLoginUser();
        if (user == null || user.getId() == null || !UserTypeEnum.ADMIN.getValue().equals(user.getUserType())
                || user.getTenantId() == null || !user.getTenantId().equals(TenantContextHolder.getTenantId())) {
            throw new ServiceException(403, "仅可访问当前登录账号的主题");
        }
        return user;
    }

    public UserThemeVO get() {
        LoginUser user = owner();
        String value = mapper.selectTheme(user.getId(), user.getTenantId());
        if (value == null) {
            throw new ServiceException(403, "当前账号不可用");
        }
        Preference preference = value.isEmpty() ? Preference.DEFAULT : JsonUtils.parseObject(value, Preference.class);
        return new UserThemeVO(user.getId(), user.getTenantId(), preference);
    }

    public void save(UserThemeVO request) {
        LoginUser user = owner();
        // 避免旧页签或刷新令牌后的重试将上个用户的选择写入新账号。
        if (!user.getId().equals(request.userId()) || !user.getTenantId().equals(request.tenantId())) {
            throw new ServiceException(403, "账号已切换，请重新加载");
        }
        String value = JsonUtils.toJsonString(request.theme());
        if (mapper.updateTheme(user.getId(), user.getTenantId(), value) == 0
                && !value.equals(mapper.selectTheme(user.getId(), user.getTenantId()))) {
            throw new ServiceException(403, "当前账号不可用");
        }
    }
}
