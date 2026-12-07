package cn.iocoder.yudao.module.trade.service.config;

import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.product.util.MallLanguage;
import cn.iocoder.yudao.module.trade.dal.dataobject.config.MallLocaleDO;
import cn.iocoder.yudao.module.trade.dal.mysql.config.MallLocaleMapper;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import jakarta.annotation.Resource;

@Service
public class MallLocaleService implements MallLanguage.DefaultLocaleProvider {

    @Resource
    private MallLocaleMapper mallLocaleMapper;

    @Override
    public String getDefaultLocale() {
        MallLocaleDO setting = mallLocaleMapper.selectById(getSettingsTenantId());
        return setting == null ? null : setting.getDefaultLocale();
    }

    public void saveDefaultLocale(String language) {
        MallLocaleDO setting = new MallLocaleDO().setTenantId(getSettingsTenantId()).setDefaultLocale(language);
        if (mallLocaleMapper.updateById(setting) > 0) {
            return;
        }
        try {
            mallLocaleMapper.insert(setting);
        } catch (DuplicateKeyException ignored) {
            mallLocaleMapper.updateById(setting);
        }
    }

    private Long getSettingsTenantId() {
        Long tenantId = TenantContextHolder.getTenantId();
        // 多租户关闭时，使用单实例的全局设置。
        return tenantId != null ? tenantId : 0L;
    }

}
