package cn.iocoder.yudao.module.product.service.source;

import cn.hutool.core.util.StrUtil;
import cn.iocoder.yudao.framework.common.enums.CommonStatusEnum;
import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.module.product.dal.dataobject.source.ProductSourcePlatformDO;
import cn.iocoder.yudao.module.product.enums.source.ProductSourceFetchModeEnum;
import cn.iocoder.yudao.module.product.framework.source.ProductSourceFetcherFactory;
import cn.iocoder.yudao.module.product.framework.source.SupplyPlatform;
import cn.iocoder.yudao.module.product.framework.source.adapter.ProductSourceApiPayloadAdapterFactory;
import cn.iocoder.yudao.module.product.framework.source.util.SourcePayloadJsonUtils;
import cn.iocoder.yudao.module.product.framework.source.util.SourceUrlValidator;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** 仅检查本地配置和已注册的实现，不访问网络，不回传密钥或原始配置。 */
@Service
@RequiredArgsConstructor
public class SourcePlatformInspector {

    private final ProductSourceFetcherFactory fetchers;
    private final ProductSourceApiPayloadAdapterFactory adapters;
    private final List<SupplyPlatform> providers;

    public record Report(String adapter, List<String> warnings, boolean authorization,
                         boolean catalog, boolean procurement, boolean logistics, boolean afterSale) {}

    public Report inspect(ProductSourcePlatformDO platform) {
        List<String> warnings = new ArrayList<>();
        if (!CommonStatusEnum.isEnable(platform.getStatus())) {
            warnings.add("平台已禁用");
        }
        try {
            SourceUrlValidator.validateHttpUrlSyntax(platform.getBaseUrl());
        } catch (ServiceException e) {
            warnings.add("请检查平台 URL");
        }
        JsonNode extra = SourcePayloadJsonUtils.parseTreeQuietly(platform.getExtraConfig());
        if (StrUtil.isNotBlank(platform.getExtraConfig()) && (extra == null || !extra.isObject())) {
            warnings.add("扩展配置必须是 JSON 对象");
        }
        boolean api = ProductSourceFetchModeEnum.API.getMode().equals(platform.getFetchMode());
        if (api) {
            if (StrUtil.isBlank(platform.getAccessToken()) && StrUtil.isBlank(platform.getAppKey())) {
                warnings.add("请配置 AppKey 或 AccessToken");
            }
            if (StrUtil.isNotBlank(platform.getAccessToken()) && platform.getTokenExpireTime() != null
                    && !platform.getTokenExpireTime().isAfter(LocalDateTime.now())) {
                warnings.add("AccessToken 已过期，请更新授权");
            }
            String method = SourcePayloadJsonUtils.firstText(extra, "httpMethod");
            if (StrUtil.isNotBlank(method) && !"GET".equalsIgnoreCase(method) && !"POST".equalsIgnoreCase(method)) {
                warnings.add("通用采集器仅支持 GET 和 POST");
            }
            if ("1688".equals(platform.getPlatformCode())) {
                warnings.add("1688 官方协议待确认，现有字段映射须与实际网关核对");
            }
        }
        String adapter = null;
        try {
            fetchers.getFetcher(platform);
            adapter = api ? adapters.getAdapter(platform).getCode() : "网页解析";
        } catch (ServiceException e) {
            warnings.add("未匹配采集器或报文适配器，请检查采集方式和 adapterCode");
        }
        List<SupplyPlatform> matched = providers.stream()
                .filter(provider -> provider.supports(platform.getPlatformCode())).toList();
        return new Report(adapter, warnings,
                matched.stream().anyMatch(SupplyPlatform.Authorization.class::isInstance),
                matched.stream().anyMatch(SupplyPlatform.Catalog.class::isInstance),
                matched.stream().anyMatch(SupplyPlatform.Procurement.class::isInstance),
                matched.stream().anyMatch(SupplyPlatform.Logistics.class::isInstance),
                matched.stream().anyMatch(SupplyPlatform.AfterSale.class::isInstance));
    }
}
