package cn.iocoder.yudao.module.promotion.service.storefront;

import cn.iocoder.yudao.framework.common.exception.ErrorCode;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.framework.tenant.core.service.TenantFrameworkService;
import cn.iocoder.yudao.framework.tenant.core.util.TenantUtils;
import cn.iocoder.yudao.module.product.util.MallLanguage;
import cn.iocoder.yudao.module.promotion.dal.dataobject.diy.DiyPageDO;
import cn.iocoder.yudao.module.promotion.dal.dataobject.diy.DiyTemplateDO;
import cn.iocoder.yudao.module.promotion.dal.mysql.storefront.MallStorefrontMapper;
import cn.iocoder.yudao.module.promotion.dal.mysql.storefront.MallStorefrontMapper.PublishedPage;
import cn.iocoder.yudao.module.promotion.dal.mysql.storefront.MallStorefrontMapper.Route;
import cn.iocoder.yudao.module.promotion.enums.diy.DiyPageEnum;
import cn.iocoder.yudao.module.promotion.service.diy.DiyPageService;
import cn.iocoder.yudao.module.promotion.service.diy.DiyTemplateService;
import cn.iocoder.yudao.module.promotion.util.DiyTranslations;
import cn.iocoder.yudao.module.system.dal.dataobject.tenant.TenantDO;
import cn.iocoder.yudao.module.system.dal.mysql.tenant.TenantMapper;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.Resource;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import static cn.iocoder.yudao.framework.common.exception.enums.GlobalErrorCodeConstants.BAD_REQUEST;
import static cn.iocoder.yudao.framework.common.exception.enums.GlobalErrorCodeConstants.FORBIDDEN;
import static cn.iocoder.yudao.framework.common.exception.enums.GlobalErrorCodeConstants.INTERNAL_SERVER_ERROR;
import static cn.iocoder.yudao.framework.common.exception.enums.GlobalErrorCodeConstants.NOT_FOUND;
import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;

@Service
public class MallStorefrontService {

    public static final String KEY = "[a-z0-9][a-z0-9-]{0,63}";
    private static final String WX = "wx[a-z0-9]{16}";
    private static final ErrorCode UNREGISTERED_MINI_APP = new ErrorCode(1003018991, "微信小程序未注册为商城应用");
    private static final ErrorCode DUPLICATE_APP_IDENTIFIER = new ErrorCode(1003018992, "商城应用或页面标识重复");
    private static final int MAX_BYTES = 512 * 1024;

    @Resource
    private MallStorefrontMapper storefrontMapper;
    @Value("${yudao.tenant.enable:true}")
    private boolean tenantEnabled = true;
    @Resource
    private ObjectMapper json;
    @Resource
    private TenantFrameworkService tenants;
    @Resource
    private TenantMapper tenantMapper;
    @Resource
    private DiyTemplateService templates;
    @Resource
    private DiyPageService pages;

    public record App(Long id, @NotBlank @Size(max = 100) String name, @Pattern(regexp = KEY) String appKey,
                      @Pattern(regexp = WX) String miniAppId, @NotNull Boolean enabled,
                      @JsonProperty(access = JsonProperty.Access.READ_ONLY) boolean published) {
    }

    public record Page(Long id, @NotNull @Positive Long appId, @NotBlank @Size(max = 100) String name,
                       @NotNull @Pattern(regexp = KEY) String pageKey, @NotNull @Positive Long diyPageId,
                       @NotNull Boolean enabled,
                       @JsonProperty(access = JsonProperty.Access.READ_ONLY) boolean published) {
    }

    public record Bootstrap(long tenantId, String appKey, Decoration decoration) {
    }

    public record Decoration(long id, String name, JsonNode property, JsonNode home, JsonNode user) {
    }

    public record PublicPage(long id, String name, JsonNode property) {
    }

    public record Text(String name, String property, Map<String, Map<String, String>> translations) {
    }

    public record Snapshot(long id, Text template, Text home, Text user) {
    }

    private static App toApp(MallStorefrontMapper.AppRow row) {
        return new App(row.id(), row.name(), row.appKey(), row.miniAppId(), row.enabled(), row.published());
    }

    private static Page toPage(MallStorefrontMapper.PageRow row) {
        return new Page(row.id(), row.appId(), row.name(), row.pageKey(), row.diyPageId(), row.enabled(), row.published());
    }

    public List<App> listApps() {
        return storefrontMapper.selectApps(tenant()).stream().map(MallStorefrontService::toApp).toList();
    }

    public long createApp(App input) {
        long tenantId = tenant();
        verifyMiniApp(input.miniAppId(), tenantId);
        String key = input.appKey() == null ? UUID.randomUUID().toString() : input.appKey();
        try {
            storefrontMapper.insertApp(tenantId, input.name(), key, input.miniAppId(), input.enabled());
        } catch (DuplicateKeyException e) {
            throw exception(DUPLICATE_APP_IDENTIFIER);
        }
        return storefrontMapper.selectAppId(tenantId, key);
    }

    public void updateApp(App input) {
        App saved = findApp(input.id());
        long tenantId = tenant();
        verifyMiniApp(input.miniAppId(), tenantId);
        if (input.appKey() != null && !input.appKey().equals(saved.appKey())) {
            throw exception(BAD_REQUEST);
        }
        try {
            updated(storefrontMapper.updateApp(tenantId, input.id(), input.name(), input.miniAppId(), input.enabled()));
        } catch (DuplicateKeyException e) {
            throw exception(DUPLICATE_APP_IDENTIFIER);
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public void publishApp(long id, long templateId) {
        findApp(id);
        DiyTemplateDO template = templates.getDiyTemplate(templateId);
        if (template == null) {
            throw exception(NOT_FOUND);
        }
        Text home = null;
        Text user = null;
        for (DiyPageDO page : pages.getDiyPageByTemplateId(templateId)) {
            if (DiyPageEnum.INDEX.getName().equals(page.getName())) {
                home = text("", page.getProperty(), page.getTranslations());
            }
            if (DiyPageEnum.MY.getName().equals(page.getName())) {
                user = text("", page.getProperty(), page.getTranslations());
            }
        }
        String body = encode(new Snapshot(templateId, text(template.getName(), template.getProperty(),
                template.getTranslations()), home, user));
        updated(storefrontMapper.updateDecoration(tenant(), id, body));
    }

    public List<Page> listPages(long appId) {
        findApp(appId);
        return storefrontMapper.selectPages(tenant(), appId).stream().map(MallStorefrontService::toPage).toList();
    }

    public long createPage(Page input) {
        findApp(input.appId());
        independentPage(input.diyPageId());
        long tenantId = tenant();
        try {
            storefrontMapper.insertPage(tenantId, input.appId(), input.name(),
                    input.pageKey(), input.diyPageId(), input.enabled());
        } catch (DuplicateKeyException e) {
            throw exception(DUPLICATE_APP_IDENTIFIER);
        }
        return storefrontMapper.selectPageId(tenantId, input.appId(), input.pageKey());
    }

    public void updatePage(Page input) {
        Page existing = findPage(input.id());
        if (!Objects.equals(existing.appId(), input.appId()) || !Objects.equals(existing.pageKey(), input.pageKey())) {
            throw exception(BAD_REQUEST);
        }
        independentPage(input.diyPageId());
        updated(storefrontMapper.updatePage(tenant(), existing.appId(), existing.id(), input.name(),
                input.diyPageId(), input.enabled()));
    }

    @Transactional(rollbackFor = Exception.class)
    public void publishPage(long id) {
        Page appPage = findPage(id);
        DiyPageDO source = independentPage(appPage.diyPageId());
        String body = encode(text(appPage.name(), source.getProperty(), source.getTranslations()));
        updated(storefrontMapper.publishPage(tenant(), appPage.appId(), id, appPage.diyPageId(), body));
    }

    public Bootstrap bootstrap(String key, String miniId, String header) {
        Route route = resolve(key, miniId, header);
        return TenantUtils.execute(route.tenantId(), () -> {
            String body = first(storefrontMapper.selectPublishedDecoration(tenant(), route.id()));
            Snapshot snapshot = decode(body, Snapshot.class);
            Decoration decoration = snapshot == null ? null : new Decoration(snapshot.id(),
                    title(snapshot.template(), "Store Template"), property(snapshot.template()),
                    property(snapshot.home()), property(snapshot.user()));
            return new Bootstrap(route.tenantId(), route.appKey(), decoration);
        });
    }

    public PublicPage page(String key, String pageKey, String header) {
        Route route = resolve(key, null, header);
        return TenantUtils.execute(route.tenantId(), () -> {
            PublishedPage published = first(storefrontMapper.selectPublishedPages(tenant(), route.id(), pageKey));
            Text snapshot = decode(published.snapshot(), Text.class);
            return new PublicPage(published.id(), title(snapshot, "Store Page"), property(snapshot));
        });
    }

    private Route resolve(String key, String miniId, String header) {
        if (!tenantEnabled) {
            throw exception(FORBIDDEN);
        }
        if ((key == null) == (miniId == null)) {
            throw exception(BAD_REQUEST);
        }
        List<Route> matches = storefrontMapper.selectRoutes(key, miniId);
        if (matches.isEmpty()) {
            if (miniId != null) {
                throw exception(UNREGISTERED_MINI_APP);
            }
            throw exception(NOT_FOUND);
        }
        Route route = matches.get(0);
        if (!route.enabled()) {
            throw exception(FORBIDDEN);
        }
        Long claimedTenant = TenantContextHolder.getTenantId();
        if ((claimedTenant != null && claimedTenant != route.tenantId())
                || (header != null && !header.equals(route.appKey()))) {
            throw exception(FORBIDDEN);
        }
        tenants.validTenant(route.tenantId());
        verifyMiniApp(miniId, route.tenantId());
        return route;
    }

    private void verifyMiniApp(String id, long tenantId) {
        if (id == null) {
            return;
        }
        List<TenantDO> owners = tenantMapper.selectListByWebsite(id);
        if (owners.size() != 1 || !Objects.equals(owners.get(0).getId(), tenantId)
                || owners.get(0).getWebsites() == null || !owners.get(0).getWebsites().contains(id)) {
            throw exception(FORBIDDEN);
        }
    }

    public long validateAppContext(String appKey) {
        if (!appKey.matches(KEY)) {
            throw exception(BAD_REQUEST);
        }
        tenant();
        return resolve(appKey, null, appKey).id();
    }

    private long tenant() {
        Long id = TenantContextHolder.getTenantId();
        if (!tenantEnabled || id == null || TenantContextHolder.isIgnore()) {
            throw exception(FORBIDDEN);
        }
        return id;
    }

    private App findApp(Long id) {
        if (id == null || id <= 0) {
            throw exception(BAD_REQUEST);
        }
        return toApp(first(storefrontMapper.selectApp(tenant(), id)));
    }

    private Page findPage(Long id) {
        if (id == null || id <= 0) {
            throw exception(BAD_REQUEST);
        }
        return toPage(first(storefrontMapper.selectPage(tenant(), id)));
    }

    private DiyPageDO independentPage(Long id) {
        // 仅在已确认的租户范围内读取装修数据。
        tenant();
        DiyPageDO page = pages.getDiyPage(id);
        if (page == null || page.getTemplateId() != null) {
            throw exception(NOT_FOUND);
        }
        return page;
    }

    private static void updated(int count) {
        if (count == 0) {
            throw exception(NOT_FOUND);
        }
    }

    private static <T> T first(List<T> list) {
        if (list.isEmpty()) {
            throw exception(NOT_FOUND);
        }
        return list.get(0);
    }

    private Text text(String name, String property, Map<String, Map<String, String>> translations) {
        parseProperty(property);
        return new Text(name, property, translations);
    }

    private JsonNode parseProperty(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        if (value.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
            throw exception(BAD_REQUEST);
        }
        try {
            return json.readTree(value);
        } catch (Exception e) {
            throw exception(BAD_REQUEST);
        }
    }

    private JsonNode property(Text value) {
        return value == null ? null : parseProperty(DiyTranslations.property(value.translations(), value.property()));
    }

    private String title(Text value, String fallback) {
        return MallLanguage.text(value.translations(), "name", value.name(), fallback);
    }

    private String encode(Object value) {
        try {
            String data = json.writeValueAsString(value);
            if (data.getBytes(StandardCharsets.UTF_8).length <= MAX_BYTES) {
                return data;
            }
        } catch (Exception ignored) {
            // 不将装修正文或解析器内部错误暴露给调用方。
        }
        throw exception(BAD_REQUEST);
    }

    private <T> T decode(String value, Class<T> type) {
        if (value == null) {
            return null;
        }
        try {
            return json.readValue(value, type);
        } catch (Exception e) {
            throw exception(INTERNAL_SERVER_ERROR);
        }
    }
}
