package cn.iocoder.yudao.framework.websocket.core.session;

import cn.iocoder.yudao.framework.security.core.LoginUser;
import cn.iocoder.yudao.framework.websocket.core.util.WebSocketFrameworkUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;
import org.springframework.web.socket.handler.WebSocketHandlerDecorator;

import java.io.IOException;
import java.util.Objects;

/**
 * {@link WebSocketHandler} 的装饰类，实现了以下功能：
 *
 * 1. {@link WebSocketSession} 连接或关闭时，使用 {@link #sessionManager} 进行管理
 * 2. 封装 {@link WebSocketSession} 支持并发操作
 * 3. 同一用户、同一 clientId 重新连接时，关闭旧连接
 *
 * @author 芋道源码
 */
@Slf4j
public class WebSocketSessionHandlerDecorator extends WebSocketHandlerDecorator {

    /**
     * 发送时间的限制，单位：毫秒
     */
    private static final Integer SEND_TIME_LIMIT = 1000 * 5;
    /**
     * 发送消息缓冲上线，单位：bytes
     */
    private static final Integer BUFFER_SIZE_LIMIT = 1024 * 100;

    /**
     * 同一客户端重新连接，旧连接被替换时的关闭状态
     */
    public static final CloseStatus CLOSE_STATUS_REPLACED = new CloseStatus(4001, "REPLACED");

    private final WebSocketSessionManager sessionManager;

    private final cn.iocoder.yudao.framework.common.biz.system.oauth2.ChannelTicketApi tickets;

    public WebSocketSessionHandlerDecorator(WebSocketHandler delegate,
                                            WebSocketSessionManager sessionManager, cn.iocoder.yudao.framework.common.biz.system.oauth2.ChannelTicketApi tickets) {
        super(delegate);
        this.sessionManager = sessionManager;
        this.tickets = tickets;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        // 实现 session 支持并发，可参考 https://blog.csdn.net/abu935009066/article/details/131218149
        if (!valid(session)) {
            closeInvalid(session);
            return;
        }
        session = new ConcurrentWebSocketSessionDecorator(session, SEND_TIME_LIMIT, BUFFER_SIZE_LIMIT) {
            @Override
            public void sendMessage(org.springframework.web.socket.WebSocketMessage<?> message) throws IOException {
                if (!valid(this)) {
                    closeInvalid(this);
                    return;
                }
                super.sendMessage(message);
            }
        };
        // 同一 clientId 的旧连接，关闭替换
        closeReplacedSessions(session);
        // 添加到 WebSocketSessionManager 中
        sessionManager.addSession(session);
    }

    @Override
    public void handleMessage(WebSocketSession session, org.springframework.web.socket.WebSocketMessage<?> message) throws Exception {
        if (!valid(session)) {
            closeInvalid(session);
            return;
        }
        super.handleMessage(session, message);
    }

    private boolean valid(WebSocketSession session) {
        LoginUser u = WebSocketFrameworkUtils.getLoginUser(session);
        try {
            return u != null && tickets.active(u.getSessionId(), u.getTenantId(), u.getId(), u.getUserType());
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    private void closeInvalid(WebSocketSession session) {
        sessionManager.removeSession(session);
        try {
            session.close(CloseStatus.POLICY_VIOLATION);
        } catch (IOException ignored) {
            // 会话已从注册表移除，关闭失败不影响后续的权限校验。
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus closeStatus) {
        sessionManager.removeSession(session);
    }

    private void closeReplacedSessions(WebSocketSession session) {
        String clientId = WebSocketFrameworkUtils.getClientId(session);
        LoginUser user = WebSocketFrameworkUtils.getLoginUser(session);
        if (clientId == null || user == null) {
            return;
        }
        for (WebSocketSession oldSession : sessionManager.getSessionList(user.getUserType(), user.getId())) {
            if (!clientId.equals(WebSocketFrameworkUtils.getClientId(oldSession))
                    || !Objects.equals(user.getTenantId(), WebSocketFrameworkUtils.getTenantId(oldSession))) {
                continue;
            }
            sessionManager.removeSession(oldSession);
            try {
                oldSession.close(CLOSE_STATUS_REPLACED);
            } catch (IOException ex) {
                log.warn("[closeReplacedSessions][session({}) 关闭失败]", oldSession.getId(), ex);
            }
        }
    }

}
