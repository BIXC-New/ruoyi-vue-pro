package cn.iocoder.yudao.module.report.framework.jmreport.core.service;

import cn.hutool.core.util.StrUtil;
import cn.iocoder.yudao.framework.common.biz.system.permission.PermissionCommonApi;
import cn.iocoder.yudao.framework.security.core.LoginUser;
import cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.system.enums.permission.RoleCodeEnum;
import lombok.RequiredArgsConstructor;
import org.jeecg.modules.jmreport.api.JmReportTokenServiceI;
import org.springframework.http.HttpHeaders;


/**
 * {@link JmReportTokenServiceI} 实现类，提供积木报表的 Token 校验、用户信息的查询等功能
 *
 * @author 随心
 */
@RequiredArgsConstructor
public class JmReportTokenServiceImpl implements JmReportTokenServiceI {

    private final PermissionCommonApi permissionApi;

    /** 配置的数据集目标不得接收后台操作者的凭据。 */
    @Override
    public HttpHeaders customApiHeader() {
        // 数据集目的地可以单独配置；不能把操作者的任何凭据交给下游服务。
        return new HttpHeaders();
    }

    /**
     * 校验 Token 是否有效，即验证通过
     *
     * @param token JmReport 前端传递的 token
     * @return 是否认证通过
     */
    @Override
    public Boolean verifyToken(String token) {
        var user = SecurityFrameworkUtils.getLoginUser();
        return user != null && cn.iocoder.yudao.framework.common.enums.UserTypeEnum.ADMIN.getValue().equals(user.getUserType());
    }

    /**
     * 获得用户编号
     * <p>
     * 虽然方法名获得的是 username，实际对应到项目中是用户编号
     *
     * @param token JmReport 前端传递的 token
     * @return 用户编号
     */
    @Override
    public String getUsername(String token) {
        Long id = SecurityFrameworkUtils.getLoginUserId();
        return id == null ? null : String.valueOf(id);
    }

    @Override
    public String[] getRoles(String token) {
        // 设置租户上下文。原因是：/jmreport/** 纯前端地址，不会走 buildLoginUserByToken 逻辑
        LoginUser loginUser = SecurityFrameworkUtils.getLoginUser();
        if (loginUser == null) {
            return null;
        }
        TenantContextHolder.setTenantId(loginUser.getTenantId());

        // 参见文档 https://help.jeecg.com/jimureport/prodSafe.html 文档
        // 适配：如果是本系统的管理员，则转换成 jimu 报表的管理员
        Long userId = SecurityFrameworkUtils.getLoginUserId();
        return permissionApi.hasAnyRoles(userId, RoleCodeEnum.SUPER_ADMIN.getCode())
                ? new String[]{"admin"} : null;
    }

    @Override
    public String getTenantId() {
        // 补充说明：不能直接通过 TenantContext 获取，因为 jimu 报表前端请求时，没有带上 tenant-id Header
        LoginUser loginUser = SecurityFrameworkUtils.getLoginUser();
        if (loginUser == null) {
            return null;
        }
        return StrUtil.toStringOrNull(loginUser.getTenantId());
    }

    @Override
    public String[] getPermissions(String token) {
        // 设置租户上下文
        LoginUser loginUser = SecurityFrameworkUtils.getLoginUser();
        if (loginUser == null) {
            return null;
        }
        TenantContextHolder.setTenantId(loginUser.getTenantId());

        // 参见文档 https://help.jimureport.com/prodSafe/ 文档
        // 适配：如果是本系统的管理员，则返回积木报表（仪表盘/大屏设计器、报表设计器）的所有权限指令
        // 如果不处理，会碰到 https://t.zsxq.com/yzlkA 反馈的问题
        // 权限清单参考 https://gitee.com/zhijiantianya/ruoyi-vue-pro/pulls/1600
        Long userId = SecurityFrameworkUtils.getLoginUserId();
        if (permissionApi.hasAnyRoles(userId, RoleCodeEnum.SUPER_ADMIN.getCode())) {
            return new String[]{
                    // ========== 第一块：大屏（仪表盘 BI）按钮权限 ==========
                    "drag:datasource:testConnection",       // 数据源连接测试
                    "drag:datasource:saveOrUpate",          // 数据源新增/编辑
                    "drag:datasource:delete",               // 数据源删除
                    "drag:datasource:deleteBatch",          // 数据源批量删除
                    "drag:datasource:queryById",            // 数据源详情查询
                    "drag:dataset:save",                    // 数据集保存
                    "drag:dataset:delete",                  // 数据集删除
                    "drag:analysis:sql",                    // SQL解析
                    "drag:design:getTotalData",             // 仪表盘对Online表单展示数据
                    "drag:iconlib:config",                  // 图标库配置
                    "onl:drag:clear:recovery",              // 清空回收站
                    "onl:drag:page:delete",                 // 仪表盘页面删除
                    "onl:drag:category:delete",             // 仪表盘分类删除
                    "onl:drag:comp:add",                    // 组件新增
                    "onl:drag:comp:edit",                   // 组件编辑
                    "onl:drag:comp:delete",                 // 组件删除
                    "onl:drag:comp:deleteBatch",            // 组件批量删除
                    "onl:drag:getRawTableData",             // 获取原始表数据
                    // ========== 第二块：积木报表按钮权限 ==========
                    "jmreport:exportJob:plugin",            // 导出任务-插件
                    "jmreport:exportJob:list",              // 导出任务-列表
                    "jmreport:exportJob:save",              // 导出任务-保存
                    "jmreport:exportJob:detail",            // 导出任务-详情
                    "jmreport:exportJob:delete",            // 导出任务-删除
                    "jmreport:exportJob:status",            // 导出任务-状态变更
                    "jmreport:exportJob:run",               // 导出任务-执行
                    "jmreport:exportJob:export",            // 导出任务-导出
                    "jmreport:map:add",                     // 地图-新增
                    "jmreport:map:delete",                  // 地图-删除
                    "jmreport:reportGroup:list",            // 报表分组-列表
                    "jmreport:reportGroup:detail",          // 报表分组-详情
                    "jmreport:reportGroup:save",            // 报表分组-保存
                    "jmreport:reportGroup:delete",          // 报表分组-删除
                    "jmreport:category:add",                // 报表分类-新增
                    "jmreport:category:edit",               // 报表分类-编辑
                    "jmreport:category:delete",             // 报表分类-删除
                    "jmreport:category:reduction",          // 报表分类-还原
                    "jmreport:category:completelyDelete",   // 报表分类-彻底删除
                    "jmreport:category:batchMove",          // 报表分类-批量移动
                    "jmreport:category:folderSort",         // 报表分类-文件夹排序
                    "jmreport:datasource:testConnection",   // 数据源-连接测试
                    "jmreport:datasource:saveOrUpate",      // 数据源-新增/编辑
                    "jmreport:datasource:delete",           // 数据源-删除
                    "jmreport:datasource:query",            // 数据源-查询(列表/详情)
                    "jmreport:design:loadTableData",        // 设计器-加载表数据
                    "jmreport:design:parseField",           // 设计器-解析字段(SQL/API/JavaBean/填报处理器)
                    "jmreport:design:loadTable",            // 设计器-库表/字段元数据查询
                    "jmreport:design:saveDb",               // 设计器-数据集保存
                    "jmreport:design:filesDataset",         // 设计器-文件数据集
                    "jmreport:design:editEnhance",          // 设计器-增强代码(JS/CSS/Python)
                    "jmreport:ai:tableMeta",                // AI-表元数据管理
                    "jimu:chat2bi:permEdit"                 // Chat2BI-权限编辑
            };
        }
        return null;
    }

}
