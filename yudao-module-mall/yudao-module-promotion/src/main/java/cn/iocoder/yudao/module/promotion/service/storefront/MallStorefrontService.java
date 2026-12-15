package cn.iocoder.yudao.module.promotion.service.storefront;

import cn.iocoder.yudao.framework.common.exception.ErrorCode;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.framework.tenant.core.service.TenantFrameworkService;
import cn.iocoder.yudao.framework.tenant.core.util.TenantUtils;
import cn.iocoder.yudao.module.product.util.MallLanguage;
import cn.iocoder.yudao.module.promotion.enums.diy.DiyPageEnum;
import cn.iocoder.yudao.module.promotion.service.diy.DiyPageService;
import cn.iocoder.yudao.module.promotion.service.diy.DiyTemplateService;
import cn.iocoder.yudao.module.promotion.util.DiyTranslations;
import cn.iocoder.yudao.module.system.dal.mysql.tenant.TenantMapper;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.Resource;
import jakarta.validation.constraints.*;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import static cn.iocoder.yudao.framework.common.exception.enums.GlobalErrorCodeConstants.*;
import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;

@Service
public class MallStorefrontService {
    public static final String KEY = "[a-z0-9][a-z0-9-]{0,63}";
    private static final String WX = "wx[a-z0-9]{16}";
    private static final ErrorCode UNREGISTERED_MINI_APP = new ErrorCode(1003018991, "微信小程序未注册为商城应用");
    private static final ErrorCode DUPLICATE_APP_IDENTIFIER = new ErrorCode(1003018992, "商城应用或页面标识重复");
    private static final int MAX_BYTES = 512 * 1024;
    @Resource private JdbcTemplate jdbc;
    @Value("${yudao.tenant.enable:true}") private boolean tenantEnabled = true;
    @Resource private ObjectMapper json;
    @Resource private TenantFrameworkService tenants;
    @Resource private TenantMapper tenantMapper;
    @Resource private DiyTemplateService templates;
    @Resource private DiyPageService pages;

    public record App(Long id, @NotBlank @Size(max = 100) String name, @Pattern(regexp = KEY) String appKey,
                      @Pattern(regexp = WX) String miniAppId, @NotNull Boolean enabled,
                      @JsonProperty(access = JsonProperty.Access.READ_ONLY) boolean published) {}
    public record Page(Long id, @NotNull @Positive Long appId, @NotBlank @Size(max = 100) String name,
                       @NotNull @Pattern(regexp = KEY) String pageKey, @NotNull @Positive Long diyPageId,
                       @NotNull Boolean enabled,
                       @JsonProperty(access = JsonProperty.Access.READ_ONLY) boolean published) {}
    public record Bootstrap(long tenantId, String appKey, Decoration decoration) {}
    public record Decoration(long id, String name, JsonNode property, JsonNode home, JsonNode user) {}
    public record PublicPage(long id, String name, JsonNode property) {}
    public record Text(String name, String property, Map<String, Map<String, String>> translations) {}
    public record Snapshot(long id, Text template, Text home, Text user) {}
    private record Route(long tenantId, long id, String appKey, boolean enabled) {}

    private static final RowMapper<App> APP_ROW = (r, n) ->
            new App(r.getLong("id"), r.getString("name"), r.getString("app_key"),
                    r.getString("mini_app_id"), r.getBoolean("enabled"), r.getBoolean("published"));
    private static final RowMapper<Page> PAGE_ROW = (r, n) ->
            new Page(r.getLong("id"), r.getLong("app_id"), r.getString("name"), r.getString("page_key"),
                    r.getLong("diy_page_id"), r.getBoolean("enabled"), r.getBoolean("published"));

    public List<App> listApps() {
        return jdbc.query("SELECT id,name,app_key,mini_app_id,enabled,(decoration IS NOT NULL) AS published FROM promotion_mall_app WHERE tenant_id=? ORDER BY id",
                APP_ROW, tenant());
    }

    public long createApp(App input) {
        verifyMiniApp(input.miniAppId(), tenant());
        String key = input.appKey() == null ? UUID.randomUUID().toString() : input.appKey();
        try {
            jdbc.update("""
                    INSERT INTO promotion_mall_app(tenant_id,name,app_key,mini_app_id,enabled) VALUES(?,?,?,?,?)
                    """, tenant(), input.name(), key, input.miniAppId(), input.enabled());
        } catch (DuplicateKeyException e) {
            throw exception(DUPLICATE_APP_IDENTIFIER);
        }
        return jdbc.queryForObject("SELECT id FROM promotion_mall_app WHERE tenant_id=? AND app_key=?",
                Long.class, tenant(), key);
    }

    public void updateApp(App input) {
        App saved = findApp(input.id());
        verifyMiniApp(input.miniAppId(), tenant());
        if (input.appKey() != null && !input.appKey().equals(saved.appKey())) throw exception(BAD_REQUEST);
        try {
            updated(jdbc.update("UPDATE promotion_mall_app SET name=?,mini_app_id=?,enabled=? WHERE tenant_id=? AND id=?",
                    input.name(), input.miniAppId(), input.enabled(), tenant(), input.id()));
        } catch (DuplicateKeyException e) {
            throw exception(DUPLICATE_APP_IDENTIFIER);
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public void publishApp(long id, long templateId) {
        findApp(id);
        var template = templates.getDiyTemplate(templateId);
        if (template == null) throw exception(NOT_FOUND);
        Text home = null, user = null;
        for (var page : pages.getDiyPageByTemplateId(templateId)) {
            if (DiyPageEnum.INDEX.getName().equals(page.getName())) home = text("", page.getProperty(), page.getTranslations());
            if (DiyPageEnum.MY.getName().equals(page.getName())) user = text("", page.getProperty(), page.getTranslations());
        }
        String body = encode(new Snapshot(templateId, text(template.getName(), template.getProperty(),
                template.getTranslations()), home, user));
        updated(jdbc.update("UPDATE promotion_mall_app SET decoration=? WHERE tenant_id=? AND id=?", body, tenant(), id));
    }

    public List<Page> listPages(long appId) {
        findApp(appId);
        return jdbc.query("""
                SELECT id,app_id,name,page_key,diy_page_id,enabled,(snapshot IS NOT NULL) AS published FROM promotion_mall_app_page
                WHERE tenant_id=? AND app_id=? ORDER BY id
                """, PAGE_ROW, tenant(), appId);
    }

    public long createPage(Page input) {
        findApp(input.appId());
        independentPage(input.diyPageId());
        try {
            jdbc.update("""
                    INSERT INTO promotion_mall_app_page(tenant_id,app_id,name,page_key,diy_page_id,enabled)
                    VALUES(?,?,?,?,?,?)
                    """, tenant(), input.appId(), input.name(), input.pageKey(), input.diyPageId(), input.enabled());
        } catch (DuplicateKeyException e) {
            throw exception(DUPLICATE_APP_IDENTIFIER);
        }
        return jdbc.queryForObject("""
                SELECT id FROM promotion_mall_app_page WHERE tenant_id=? AND app_id=? AND page_key=?
                """, Long.class, tenant(), input.appId(), input.pageKey());
    }

    public void updatePage(Page input) {
        Page existing = findPage(input.id());
        if (!Objects.equals(existing.appId(), input.appId()) || !Objects.equals(existing.pageKey(), input.pageKey())) {
            throw exception(BAD_REQUEST);
        }
        independentPage(input.diyPageId());
        updated(jdbc.update("""
                UPDATE promotion_mall_app_page SET name=?,diy_page_id=?,enabled=? WHERE tenant_id=? AND app_id=? AND id=?
                """, input.name(), input.diyPageId(), input.enabled(), tenant(), existing.appId(), existing.id()));
    }

    @Transactional(rollbackFor = Exception.class)
    public void publishPage(long id) {
        var record = findPage(id);
        var page = independentPage(record.diyPageId());
        String body = encode(text(record.name(), page.getProperty(), page.getTranslations()));
        updated(jdbc.update("""
                UPDATE promotion_mall_app_page SET snapshot=? WHERE tenant_id=? AND app_id=? AND id=? AND diy_page_id=?
                """, body, tenant(), record.appId(), id, record.diyPageId()));
    }

    public Bootstrap bootstrap(String key, String miniId, String header) {
        Route route = resolve(key, miniId, header);
        return TenantUtils.execute(route.tenantId(), () -> {
            String body = first(jdbc.query("""
                    SELECT decoration FROM promotion_mall_app WHERE tenant_id=? AND id=? AND enabled=TRUE
                    """, (r, n) -> r.getString(1), tenant(), route.id()));
            Snapshot snapshot = decode(body, Snapshot.class);
            Decoration decoration = snapshot == null ? null : new Decoration(snapshot.id(),
                    title(snapshot.template(), "Store Template"), property(snapshot.template()),
                    property(snapshot.home()), property(snapshot.user()));
            return new Bootstrap(route.tenantId(), route.appKey(), decoration);
        });
    }

    public PublicPage page(String key, String pageKey, String header) {
        Route route = resolve(key, null, header);
        return TenantUtils.execute(route.tenantId(), () -> first(jdbc.query("""
                SELECT p.id,p.snapshot FROM promotion_mall_app_page p JOIN promotion_mall_app a
                ON a.id=p.app_id AND a.tenant_id=p.tenant_id AND a.enabled=TRUE
                WHERE p.tenant_id=? AND p.app_id=? AND p.page_key=? AND p.enabled=TRUE AND p.snapshot IS NOT NULL
                """, (r, n) -> {
            Text snapshot = decode(r.getString(2), Text.class);
            return new PublicPage(r.getLong(1), title(snapshot, "Store Page"), property(snapshot));
        }, tenant(), route.id(), pageKey)));
    }

    private Route resolve(String key, String miniId, String header) {
        if (!tenantEnabled) throw exception(FORBIDDEN);
        if ((key == null) == (miniId == null)) throw exception(BAD_REQUEST);
        String condition = key == null ? "mini_app_id=?" : "app_key=?";
        List<Route> matches = jdbc.query("SELECT tenant_id,id,app_key,enabled FROM promotion_mall_app WHERE " + condition,
                (r, n) -> new Route(r.getLong(1), r.getLong(2), r.getString(3), r.getBoolean(4)),
                key == null ? miniId : key);
        if (matches.isEmpty()) {
            if (miniId != null) throw exception(UNREGISTERED_MINI_APP);
            throw exception(NOT_FOUND);
        }
        Route route = matches.get(0);
        if (!route.enabled()) throw exception(FORBIDDEN);
        var claimedTenant = TenantContextHolder.getTenantId();
        if ((claimedTenant != null && claimedTenant != route.tenantId())
                || (header != null && !header.equals(route.appKey()))) throw exception(FORBIDDEN);
        tenants.validTenant(route.tenantId());
        verifyMiniApp(miniId, route.tenantId());
        return route;
    }

    private void verifyMiniApp(String id, long tenantId) {
        if (id == null) return;
        var owners = tenantMapper.selectListByWebsite(id);
        if (owners.size() != 1 || !Objects.equals(owners.get(0).getId(), tenantId)
                || owners.get(0).getWebsites() == null || !owners.get(0).getWebsites().contains(id)) {
            throw exception(FORBIDDEN);
        }
    }

    public long validateAppContext(String appKey) {
        if (!appKey.matches(KEY)) throw exception(BAD_REQUEST);
        tenant();
        return resolve(appKey, null, appKey).id();
    }

    private long tenant() {
        Long id = TenantContextHolder.getTenantId();
        if (!tenantEnabled || id == null || TenantContextHolder.isIgnore()) throw exception(FORBIDDEN);
        return id;
    }

    private App findApp(Long id) {
        if (id == null || id <= 0) throw exception(BAD_REQUEST);
        return first(jdbc.query("SELECT id,name,app_key,mini_app_id,enabled,(decoration IS NOT NULL) AS published FROM promotion_mall_app WHERE tenant_id=? AND id=?",
                APP_ROW, tenant(), id));
    }

    private Page findPage(Long id) {
        if (id == null || id <= 0) throw exception(BAD_REQUEST);
        return first(jdbc.query("""
                SELECT id,app_id,name,page_key,diy_page_id,enabled,(snapshot IS NOT NULL) AS published FROM promotion_mall_app_page WHERE tenant_id=? AND id=?
                """, PAGE_ROW, tenant(), id));
    }

    private cn.iocoder.yudao.module.promotion.dal.dataobject.diy.DiyPageDO independentPage(Long id) {
        tenant(); // DIY lookups must run under the verified tenant.
        var page = pages.getDiyPage(id);
        if (page == null || page.getTemplateId() != null) throw exception(NOT_FOUND);
        return page;
    }

    private static void updated(int count) { if (count == 0) throw exception(NOT_FOUND); }
    private static <T> T first(List<T> list) {
        if (list.isEmpty()) throw exception(NOT_FOUND);
        return list.get(0);
    }

    private Text text(String name, String property, Map<String, Map<String, String>> translations) {
        parseProperty(property);
        return new Text(name, property, translations);
    }

    private JsonNode parseProperty(String value) {
        if (value == null || value.isBlank()) return null;
        if (value.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) throw exception(BAD_REQUEST);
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
            if (data.getBytes(StandardCharsets.UTF_8).length <= MAX_BYTES) return data;
        } catch (Exception ignored) {
            // Do not expose source decoration payload or parser details.
        }
        throw exception(BAD_REQUEST);
    }

    private <T> T decode(String value, Class<T> type) {
        if (value == null) return null;
        try { return json.readValue(value, type); }
        catch (Exception e) { throw exception(INTERNAL_SERVER_ERROR); }
    }
}
