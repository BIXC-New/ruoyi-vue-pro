package cn.iocoder.yudao.module.member.service.age;

import cn.iocoder.yudao.framework.common.enums.UserTypeEnum;
import cn.iocoder.yudao.framework.security.core.LoginUser;
import cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.member.controller.app.user.vo.AppAgeProfileReqVO;
import cn.iocoder.yudao.module.member.dal.dataobject.user.MemberUserDO;
import cn.iocoder.yudao.module.member.dal.mysql.user.MemberAgeMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import static cn.iocoder.yudao.framework.common.exception.enums.GlobalErrorCodeConstants.*;
import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.module.member.enums.ErrorCodeConstants.*;

@Service
@RequiredArgsConstructor
public class MemberAgeService {

    private final MemberAgeMapper mapper;
    private final MemberAgePolicy policy;

    private LoginUser currentMember() {
        LoginUser user = SecurityFrameworkUtils.getLoginUser();
        if (user == null || user.getId() == null) {
            throw exception(UNAUTHORIZED);
        }
        if (!UserTypeEnum.MEMBER.getValue().equals(user.getUserType()) || user.getTenantId() == null
                || !user.getTenantId().equals(TenantContextHolder.getTenantId())
                || TenantContextHolder.isIgnore()) {
            throw exception(FORBIDDEN);
        }
        return user;
    }

    public MemberAgePolicy.Result status() {
        LoginUser member = currentMember();
        MemberUserDO row = mapper.selectActive(member.getId(), member.getTenantId());
        if (row == null) {
            throw exception(UNAUTHORIZED);
        }
        return policy.evaluate(row.getBirthday() == null ? null : row.getBirthday().toLocalDate());
    }

    public MemberAgePolicy.Result complete(AppAgeProfileReqVO input) {
        LoginUser member = currentMember();
        MemberAgePolicy.Result result = policy.validate(input.getBirthday(), input.getSex());
        // 单条条件更新：并发请求只能成功一次，旧账号即使未达龄也不能覆盖生日。
        if (mapper.complete(member.getId(), member.getTenantId(), input.getBirthday().atStartOfDay(), input.getSex()) != 1) {
            throw exception(AGE_ALREADY_SET);
        }
        return result;
    }

    public void requireVerified() {
        switch (status().status()) {
            case REQUIRED -> throw exception(AGE_REQUIRED);
            case UNDERAGE -> throw exception(AGE_UNDERAGE);
            case VERIFIED -> { }
        }
    }
}
