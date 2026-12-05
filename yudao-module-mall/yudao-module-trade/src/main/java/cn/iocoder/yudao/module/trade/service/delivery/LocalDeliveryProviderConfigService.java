package cn.iocoder.yudao.module.trade.service.delivery;

import cn.hutool.core.util.StrUtil;
import cn.iocoder.yudao.framework.common.pojo.PageParam;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.module.trade.controller.admin.delivery.vo.local.LocalDeliveryProviderRespVO;
import cn.iocoder.yudao.module.trade.controller.admin.delivery.vo.local.LocalDeliveryProviderSaveReqVO;
import cn.iocoder.yudao.module.trade.dal.dataobject.delivery.LocalDeliveryProviderConfigDO;
import cn.iocoder.yudao.module.trade.dal.mysql.delivery.LocalDeliveryProviderConfigMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.util.List;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.module.trade.enums.ErrorCodeConstants.DELIVERY_LOCAL_PROVIDER_CONFIG_INVALID;

@Service
@RequiredArgsConstructor
public class LocalDeliveryProviderConfigService {

    private final LocalDeliveryProviderConfigMapper configMapper;

    public PageResult<LocalDeliveryProviderRespVO> getConfigPage(PageParam pageParam) {
        PageResult<LocalDeliveryProviderConfigDO> page = configMapper.selectPage(pageParam);
        return new PageResult<>(page.getList().stream().map(LocalDeliveryProviderConfigService::toResponse).toList(),
                page.getTotal());
    }

    public LocalDeliveryProviderRespVO getConfig(Long id) {
        return toResponse(requireConfig(id));
    }

    /**
     * 保存当前租户的服务商配置。服务商编码用于关联门店，创建后固定。
     */
    public Long saveConfig(Long id, LocalDeliveryProviderSaveReqVO request) {
        LocalDeliveryProviderConfigDO existing = id == null ? null : requireConfig(id);
        if (existing != null && !existing.getProvider().equals(request.getProvider())) {
            throw exception(DELIVERY_LOCAL_PROVIDER_CONFIG_INVALID, "服务商编码创建后不可修改");
        }

        String apiKey = StrUtil.trimToNull(request.getApiKey());
        if (apiKey != null && apiKey.length() > 255) {
            throw exception(DELIVERY_LOCAL_PROVIDER_CONFIG_INVALID, "API Key 最多255个字符");
        }
        boolean hasStoredKey = existing != null && StrUtil.isNotBlank(existing.getApiKey());
        if (Boolean.TRUE.equals(request.getEnabled()) && apiKey == null && !hasStoredKey) {
            throw exception(DELIVERY_LOCAL_PROVIDER_CONFIG_INVALID, "启用前请填写 API Key");
        }

        LocalDeliveryProviderConfigDO config = new LocalDeliveryProviderConfigDO().setId(id)
                .setProvider(request.getProvider()).setName(request.getName().trim()).setEnabled(request.getEnabled())
                .setApiKey(apiKey);
        if (existing == null) {
            try {
                configMapper.insert(config);
            } catch (DuplicateKeyException ex) {
                throw exception(DELIVERY_LOCAL_PROVIDER_CONFIG_INVALID, "服务商编码已存在");
            }
        } else {
            // 空 Key 由 MyBatis 的非空更新策略保留原密钥。
            configMapper.updateById(config);
        }
        return config.getId();
    }

    public List<ProviderOption> getOptions() {
        return configMapper.selectOptions().stream()
                .map(config -> new ProviderOption(config.getProvider(), config.getName(), config.getEnabled()))
                .toList();
    }

    public boolean isDisabled(String provider) {
        return configMapper.existsDisabled(provider);
    }

    private LocalDeliveryProviderConfigDO requireConfig(Long id) {
        LocalDeliveryProviderConfigDO config = configMapper.selectById(id);
        if (config == null) {
            throw exception(DELIVERY_LOCAL_PROVIDER_CONFIG_INVALID, "配置不存在");
        }
        return config;
    }

    private static LocalDeliveryProviderRespVO toResponse(LocalDeliveryProviderConfigDO config) {
        return new LocalDeliveryProviderRespVO(config.getId(), config.getProvider(), config.getName(),
                config.getEnabled(), StrUtil.isNotBlank(config.getApiKey()));
    }

    public record ProviderOption(String code, String name, boolean enabled) {
    }

}
