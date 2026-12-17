package cn.iocoder.yudao.module.infra.framework.quota;

import java.util.List;

/** 由各业务模块注册，只允许调整已声明的租户额度，窗口及全局策略不允许在线修改。 */
public interface PaidQuotaSource {
    record Rule(String key, String name, String unit, int hardLimit) {
        public Rule(String key, String name, int hardLimit) {
            this(key, name, "次/24小时", hardLimit);
        }
    }

    List<Rule> quotaRules();
}
