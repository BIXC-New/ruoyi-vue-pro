package cn.iocoder.yudao.framework.common.biz.system.oauth2;

import cn.iocoder.yudao.framework.common.biz.system.oauth2.dto.OAuth2AccessTokenCheckRespDTO;

/** Narrow server-side contract for non-OAuth transport tickets. No general API accepts them. */
public interface ChannelTicketApi {
    enum Audience { WS, SSE, JIMU, BI, UREPORT;
        public boolean report() {
            return this == JIMU || this == BI || this == UREPORT;
        }
    }
    String issue(Audience audience, Long session, Long tenant, Long user, Integer type);
    OAuth2AccessTokenCheckRespDTO redeem(Audience audience, String ticket);
    boolean active(Long session, Long tenant, Long user, Integer type);
}
