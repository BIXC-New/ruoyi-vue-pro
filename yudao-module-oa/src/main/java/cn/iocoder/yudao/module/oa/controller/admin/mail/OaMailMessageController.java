package cn.iocoder.yudao.module.oa.controller.admin.mail;

import cn.iocoder.yudao.framework.common.pojo.*;
import cn.iocoder.yudao.module.oa.controller.admin.mail.vo.message.*;
import cn.iocoder.yudao.module.oa.dal.dataobject.mail.*;
import cn.iocoder.yudao.module.oa.service.mail.OaMailMessageService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import cn.hutool.core.lang.Pair;
import cn.iocoder.yudao.framework.common.util.servlet.ServletUtils;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.multipart.MultipartFile;
import java.io.IOException;
import java.util.List;
import cn.iocoder.yudao.framework.common.validation.InEnum;
import cn.iocoder.yudao.framework.common.util.object.BeanUtils;
import cn.iocoder.yudao.module.oa.enums.mail.OaMailComposeModeEnum;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;


import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;
import static cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils.getLoginUserId;

@Tag(name = "管理后台 - 企业邮箱邮件", description = "撰写、发送、同步和查询邮件，支持草稿和附件读取。")
@RestController
@RequestMapping("/oa/mail-message")
@Validated
@PreAuthorize("@ss.hasPermission('oa:mail-account:query')")
public class OaMailMessageController {

    @Resource
    private OaMailMessageService mailMessageService;

    @GetMapping("/compose")
    @Operation(summary = "获得写信预填数据", description = "用于获得写信预填数据；返回该操作的处理结果或业务数据。")
    @Parameter(name = "id", description = "邮件编号", required = true, example = "1024")
    @Parameter(name = "mode", description = "写信方式", required = true)
    public CommonResult<OaMailMessageSaveReqVO> getMailMessageCompose(@RequestParam Long id,
                                                                      @RequestParam @InEnum(value = OaMailComposeModeEnum.class, message = "写信方式必须是 {value}") String mode) {
        return success(mailMessageService.getMailMessageCompose(id, mode, getLoginUserId()));
    }

    @PostMapping("/sync")
    @Operation(summary = "同步本人邮箱索引", description = "刷新指定邮箱账号的收件同步状态；不通过此接口发送邮件。")
    @Parameter(name = "accountId", description = "邮箱账号编号", required = true, example = "1024")
    public CommonResult<Integer> syncMailMessageList(@RequestParam Long accountId) {
        return success(mailMessageService.syncMailMessageList(accountId, getLoginUserId()));
    }

    @GetMapping("/page")
    @Operation(summary = "获得邮件索引分页", description = "按查询条件分页返回企业邮件及总数，用于列表展示。")
    public CommonResult<PageResult<OaMailMessageRespVO>> getMailMessagePage(@Valid OaMailMessagePageReqVO reqVO) {
        PageResult<OaMailMessageDO> pageResult = mailMessageService.getMailMessagePage(reqVO, getLoginUserId());
        return success(BeanUtils.toBean(pageResult, OaMailMessageRespVO.class));
    }

    @GetMapping("/get")
    @Operation(summary = "获得邮件详情", description = "按请求指定的范围查询企业邮件，返回邮件详情。")
    @Parameter(name = "id", description = "邮件编号", required = true, example = "1024")
    public CommonResult<OaMailMessageRespVO> getMailMessage(@RequestParam Long id) {
        OaMailMessageDO message = mailMessageService.getMailMessage(id, getLoginUserId());
        return success(BeanUtils.toBean(message, OaMailMessageRespVO.class)
                .setAttachments(BeanUtils.toBean(message.getAttachments(), OaMailMessageRespVO.Attachment.class)));
    }

    @PutMapping("/update-read")
    @Operation(summary = "更新邮件已读状态", description = "根据提交的内容更新企业邮件的信息，操作范围由服务端校验。")
    @Parameter(name = "id", description = "邮件编号", required = true, example = "1024")
    @Parameter(name = "readStatus", description = "是否已读", required = true)
    public CommonResult<Boolean> updateMailMessageRead(@RequestParam Long id,
                                                       @RequestParam Boolean readStatus) {
        mailMessageService.updateMailMessageRead(id, readStatus, getLoginUserId());
        return success(true);
    }

    @DeleteMapping("/delete")
    @Operation(summary = "删除邮件", description = "按请求指定的记录删除企业邮件，处理结果以接口返回为准。")
    @Parameter(name = "id", description = "邮件编号", required = true, example = "1024")
    public CommonResult<Boolean> deleteMailMessage(@RequestParam Long id) {
        mailMessageService.deleteMailMessage(id, getLoginUserId());
        return success(true);
    }

    @PutMapping("/restore")
    @Operation(summary = "恢复邮件到收件箱", description = "对指定企业邮件执行恢复邮件到收件箱，返回处理结果。")
    @Parameter(name = "id", description = "邮件编号", required = true, example = "1024")
    public CommonResult<Boolean> restoreMailMessage(@RequestParam Long id) {
        mailMessageService.restoreMailMessage(id, getLoginUserId());
        return success(true);
    }

    @PostMapping(value = "/save-draft", consumes = "application/json")
    @Operation(summary = "保存草稿", description = "以 JSON 提交邮件内容。保存为草稿并返回草稿编号。")
    public CommonResult<Long> saveMailMessageDraft(@Valid @RequestBody OaMailMessageSaveReqVO reqVO) {
        return success(mailMessageService.saveMailMessageDraft(reqVO, getLoginUserId()));
    }

    @PostMapping(value = "/send", consumes = "application/json")
    @Operation(summary = "发送邮件", description = "以 JSON 提交邮件内容。提交发送后返回消息处理标识。")
    public CommonResult<String> sendMailMessage(@Valid @RequestBody OaMailMessageSaveReqVO reqVO) {
        return success(mailMessageService.sendMailMessage(reqVO, getLoginUserId()));
    }

    @PostMapping(value = "/save-draft", consumes = "multipart/form-data")
    @Operation(summary = "保存带附件的草稿", description = "在 data 部件提交邮件内容，可选 files 部件提交附件。保存为草稿并返回草稿编号。")
    public CommonResult<Long> saveMailMessageDraftWithFiles(@Valid @RequestPart("data") OaMailMessageSaveReqVO reqVO,
            @RequestPart(value = "files", required = false) List<MultipartFile> files) {
        return success(mailMessageService.saveMailMessageDraft(reqVO.setFiles(files), getLoginUserId()));
    }

    @PostMapping(value = "/send", consumes = "multipart/form-data")
    @Operation(summary = "发送带附件的邮件", description = "在 data 部件提交邮件内容，可选 files 部件提交附件。提交发送后返回消息处理标识。")
    public CommonResult<String> sendMailMessageWithFiles(@Valid @RequestPart("data") OaMailMessageSaveReqVO reqVO,
            @RequestPart(value = "files", required = false) List<MultipartFile> files) {
        return success(mailMessageService.sendMailMessage(reqVO.setFiles(files), getLoginUserId()));
    }

    @GetMapping("/attachment")
    @Operation(summary = "下载本人邮件附件", description = "下载指定邮件的附件，邮件和附件参数用于定位内容；权限由邮件服务校验。")
    public void getMailMessageAttachment(@Parameter(description = "企业邮件记录的编号") @RequestParam Long id, @Parameter(description = "附件在邮件中的部件标识") @RequestParam String part,
                                        HttpServletResponse response) throws IOException {
        Pair<String, byte[]> attachment = mailMessageService.getMailMessageAttachment(id, part, getLoginUserId());
        ServletUtils.writeAttachment(response, attachment.getKey(), attachment.getValue());
    }

}
