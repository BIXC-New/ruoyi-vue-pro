package cn.iocoder.yudao.module.member.controller.app.notify;

import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.Operation;
import cn.iocoder.yudao.framework.apilog.core.annotation.ApiAccessLog;
import cn.iocoder.yudao.framework.common.enums.UserTypeEnum;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.system.controller.admin.notify.vo.message.NotifyMessageMyPageReqVO;
import cn.iocoder.yudao.module.system.dal.dataobject.notify.NotifyMessageDO;
import cn.iocoder.yudao.module.system.service.notify.NotifyMessageService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static cn.iocoder.yudao.framework.common.exception.enums.GlobalErrorCodeConstants.*;
import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;
import static cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils.getLoginUser;

@Tag(name = "用户端 - 会员站内信", description = "查询和管理本人收到的会员站内信。")
@RestController
@RequestMapping("/member/notify-message")
@Validated
@ApiAccessLog(requestEnable = false, responseEnable = false)
public class AppMemberNotifyMessageController {

    private static final Integer MEMBER = UserTypeEnum.MEMBER.getValue();
    private final NotifyMessageService messages;
    private final boolean tenantEnabled;

    public AppMemberNotifyMessageController(NotifyMessageService messages,
                                            @Value("${yudao.tenant.enable:true}") boolean tenantEnabled) {
        this.messages = messages;
        this.tenantEnabled = tenantEnabled;
    }

    @GetMapping("/my-page")
    @Operation(summary = "查询本人站内信分页", description = "仅分页返回当前登录会员在所属租户内可见的站内信。")
    public CommonResult<PageResult<Message>> page(@Valid NotifyMessageMyPageReqVO request) {
        PageResult<NotifyMessageDO> page = messages.getMyMyNotifyMessagePage(request, memberId(), MEMBER);
        return success(new PageResult<>(page.getList().stream().map(Message::from).toList(), page.getTotal()));
    }

    @GetMapping("/get-unread-count")
    @Operation(summary = "查询本人未读站内信数量", description = "统计当前登录会员在所属租户内尚未阅读的站内信。")
    @ApiAccessLog(enable = false)
    public CommonResult<Long> count() {
        return success(messages.getUnreadNotifyMessageCount(memberId(), MEMBER));
    }

    @PutMapping("/update-read")
    @Operation(summary = "批量标记本人站内信已读", description = "按消息编号更新当前登录会员自己的站内信读状态；每次提交 1 至 100 个编号。")
    public CommonResult<Boolean> markRead(@Parameter(description = "站内信编号列表") @RequestParam("ids") @Size(min = 1, max = 100) List<@Positive Long> ids) {
        messages.updateNotifyMessageRead(ids, memberId(), MEMBER);
        return success(true);
    }

    @PutMapping("/update-all-read")
    @Operation(summary = "将本人站内信全部标记已读", description = "仅更新当前登录会员在所属租户内的未读站内信。")
    public CommonResult<Boolean> markAllRead() {
        messages.updateAllNotifyMessageRead(memberId(), MEMBER);
        return success(true);
    }

    private Long memberId() {
        var login = getLoginUser();
        if (login == null || login.getId() == null) {
            throw exception(UNAUTHORIZED);
        }
        if (!MEMBER.equals(login.getUserType()) || (tenantEnabled && (login.getTenantId() == null
                || TenantContextHolder.isIgnore() || !login.getTenantId().equals(TenantContextHolder.getTenantId())))) {
            throw exception(FORBIDDEN);
        }
        return login.getId();
    }

    /** Plain text content; callers render it as text, never HTML. */
    public record Message(Long id, String templateCode, String templateContent, Boolean readStatus,
                          LocalDateTime createTime, LocalDateTime readTime, Long orderId, Long afterSaleId) {
        static Message from(NotifyMessageDO row) {
            boolean trade = row.getTemplateCode() != null && row.getTemplateCode().startsWith("trade_lifecycle_");
            return new Message(row.getId(), row.getTemplateCode(), row.getTemplateContent(), row.getReadStatus(),
                    row.getCreateTime(), row.getReadTime(), trade ? relatedId(row.getTemplateParams(), "orderId") : null,
                    trade ? relatedId(row.getTemplateParams(), "afterSaleId") : null);
        }

        private static Long relatedId(Map<String, Object> params, String key) {
            // Only exact, positive integer identifiers; never expose arbitrary template metadata.
            Object value = params == null ? null : params.get(key);
            if ((value instanceof Integer || value instanceof Long) && ((Number) value).longValue() > 0) {
                return ((Number) value).longValue();
            }
            return null;
        }
    }
}
