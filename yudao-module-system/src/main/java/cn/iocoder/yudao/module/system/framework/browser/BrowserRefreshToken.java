package cn.iocoder.yudao.module.system.framework.browser;

import com.fasterxml.jackson.annotation.JsonInclude;

public interface BrowserRefreshToken {
    @JsonInclude(JsonInclude.Include.NON_NULL)
    String getRefreshToken();
    void omitBrowserRefreshToken();
}
