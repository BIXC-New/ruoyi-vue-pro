package cn.iocoder.yudao.module.promotion.dal.mysql.storefront;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 商城应用、装修发布快照与公开路由 Mapper。除首次路由解析外，所有查询均以租户为条件。
 */
@Repository
@RequiredArgsConstructor
public class MallStorefrontMapper {

    private static final String SELECT_APP = """
            SELECT id, name, app_key, mini_app_id, enabled, (decoration IS NOT NULL) AS published
            FROM promotion_mall_app WHERE tenant_id = ?
            """;
    private static final String SELECT_PAGE = """
            SELECT id, app_id, name, page_key, diy_page_id, enabled, (snapshot IS NOT NULL) AS published
            FROM promotion_mall_app_page WHERE tenant_id = ?
            """;

    private static final RowMapper<AppRow> APP_ROW = (r, n) ->
            new AppRow(r.getLong("id"), r.getString("name"), r.getString("app_key"),
                    r.getString("mini_app_id"), r.getBoolean("enabled"), r.getBoolean("published"));
    private static final RowMapper<PageRow> PAGE_ROW = (r, n) ->
            new PageRow(r.getLong("id"), r.getLong("app_id"), r.getString("name"), r.getString("page_key"),
                    r.getLong("diy_page_id"), r.getBoolean("enabled"), r.getBoolean("published"));

    private final JdbcTemplate jdbcTemplate;

    public List<AppRow> selectApps(long tenantId) {
        return jdbcTemplate.query(SELECT_APP + "ORDER BY id", APP_ROW, tenantId);
    }

    public void insertApp(long tenantId, String name, String appKey, String miniAppId, Boolean enabled) {
        jdbcTemplate.update("""
                INSERT INTO promotion_mall_app(tenant_id,name,app_key,mini_app_id,enabled) VALUES(?,?,?,?,?)
                """, tenantId, name, appKey, miniAppId, enabled);
    }

    public long selectAppId(long tenantId, String appKey) {
        return jdbcTemplate.queryForObject("SELECT id FROM promotion_mall_app WHERE tenant_id=? AND app_key=?",
                Long.class, tenantId, appKey);
    }

    public int updateApp(long tenantId, long id, String name, String miniAppId, Boolean enabled) {
        return jdbcTemplate.update("""
                UPDATE promotion_mall_app SET name = ?, mini_app_id = ?, enabled = ?
                WHERE tenant_id = ? AND id = ?
                """,
                name, miniAppId, enabled, tenantId, id);
    }

    public int updateDecoration(long tenantId, long id, String snapshot) {
        return jdbcTemplate.update("UPDATE promotion_mall_app SET decoration=? WHERE tenant_id=? AND id=?",
                snapshot, tenantId, id);
    }

    public List<PageRow> selectPages(long tenantId, long appId) {
        return jdbcTemplate.query(SELECT_PAGE + "AND app_id = ? ORDER BY id", PAGE_ROW, tenantId, appId);
    }

    public void insertPage(long tenantId, long appId, String name, String pageKey, Long diyPageId, Boolean enabled) {
        jdbcTemplate.update("""
                INSERT INTO promotion_mall_app_page(tenant_id,app_id,name,page_key,diy_page_id,enabled)
                VALUES(?,?,?,?,?,?)
                """, tenantId, appId, name, pageKey, diyPageId, enabled);
    }

    public long selectPageId(long tenantId, long appId, String pageKey) {
        return jdbcTemplate.queryForObject("""
                SELECT id FROM promotion_mall_app_page WHERE tenant_id=? AND app_id=? AND page_key=?
                """, Long.class, tenantId, appId, pageKey);
    }

    public int updatePage(long tenantId, long appId, long id, String name, Long diyPageId, Boolean enabled) {
        return jdbcTemplate.update("""
                UPDATE promotion_mall_app_page SET name=?,diy_page_id=?,enabled=? WHERE tenant_id=? AND app_id=? AND id=?
                """, name, diyPageId, enabled, tenantId, appId, id);
    }

    public int publishPage(long tenantId, long appId, long pageId, long diyPageId, String snapshot) {
        return jdbcTemplate.update("""
                UPDATE promotion_mall_app_page SET snapshot=? WHERE tenant_id=? AND app_id=? AND id=? AND diy_page_id=?
                """, snapshot, tenantId, appId, pageId, diyPageId);
    }

    public List<String> selectPublishedDecoration(long tenantId, long appId) {
        return jdbcTemplate.query("""
                SELECT decoration FROM promotion_mall_app WHERE tenant_id=? AND id=? AND enabled=TRUE
                """, (rs, n) -> rs.getString(1), tenantId, appId);
    }

    public List<PublishedPage> selectPublishedPages(long tenantId, long appId, String pageKey) {
        return jdbcTemplate.query("""
                SELECT p.id,p.snapshot FROM promotion_mall_app_page p JOIN promotion_mall_app a
                ON a.id=p.app_id AND a.tenant_id=p.tenant_id AND a.enabled=TRUE
                WHERE p.tenant_id=? AND p.app_id=? AND p.page_key=? AND p.enabled=TRUE AND p.snapshot IS NOT NULL
                """, (rs, n) -> new PublishedPage(rs.getLong(1), rs.getString(2)), tenantId, appId, pageKey);
    }

    public List<Route> selectRoutes(String appKey, String miniAppId) {
        // 首次解析时还没有租户上下文，只允许按指定的两种全局唯一标识查询。
        String condition = appKey == null ? "mini_app_id=?" : "app_key=?";
        return jdbcTemplate.query("SELECT tenant_id,id,app_key,enabled FROM promotion_mall_app WHERE " + condition,
                (rs, n) -> new Route(rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getBoolean(4)),
                appKey == null ? miniAppId : appKey);
    }

    public List<AppRow> selectApp(long tenantId, long appId) {
        return jdbcTemplate.query(SELECT_APP + "AND id = ?", APP_ROW, tenantId, appId);
    }

    public List<PageRow> selectPage(long tenantId, long id) {
        return jdbcTemplate.query(SELECT_PAGE + "AND id = ?", PAGE_ROW, tenantId, id);
    }

    public record AppRow(long id, String name, String appKey, String miniAppId, boolean enabled, boolean published) {
    }

    public record PageRow(long id, long appId, String name, String pageKey, long diyPageId,
                          boolean enabled, boolean published) {
    }

    public record Route(long tenantId, long id, String appKey, boolean enabled) {
    }

    public record PublishedPage(long id, String snapshot) {
    }

}
