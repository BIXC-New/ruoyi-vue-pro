package cn.iocoder.yudao.module.system.service.sms;

import cn.iocoder.yudao.module.system.framework.paid.PaidApiGuard;
import cn.hutool.core.date.LocalDateTimeUtil;
import cn.hutool.core.lang.Assert;
import cn.iocoder.yudao.framework.common.util.servlet.ServletUtils;
import org.springframework.transaction.annotation.Transactional;
import cn.hutool.core.map.MapUtil;
import cn.hutool.core.util.ObjUtil;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.system.api.sms.dto.code.SmsCodeSendReqDTO;
import cn.iocoder.yudao.module.system.api.sms.dto.code.SmsCodeUseReqDTO;
import cn.iocoder.yudao.module.system.api.sms.dto.code.SmsCodeValidateReqDTO;
import cn.iocoder.yudao.module.system.dal.dataobject.sms.SmsCodeDO;
import cn.iocoder.yudao.module.system.dal.mysql.sms.SmsCodeMapper;
import cn.iocoder.yudao.module.system.dal.redis.sms.SmsCodeRedisDAO;
import cn.iocoder.yudao.module.system.enums.sms.SmsSceneEnum;
import cn.iocoder.yudao.module.system.framework.sms.config.SmsCodeProperties;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.validation.annotation.Validated;

import jakarta.annotation.Resource;
import java.time.LocalDateTime;
import java.security.SecureRandom;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.framework.common.util.date.DateUtils.isToday;
import static cn.iocoder.yudao.module.system.enums.ErrorCodeConstants.*;

/**
 * 短信验证码 Service 实现类
 *
 * @author 芋道源码
 */
@Service
@Validated
public class SmsCodeServiceImpl implements SmsCodeService {

    @Value("${yudao.tenant.enable:true}")
    private boolean otpTenantEnabled;

    @Resource
    private SmsCodeProperties smsCodeProperties;
    @Resource
    private PaidApiGuard paidApiGuard;
    private static final SecureRandom RANDOM = new SecureRandom();

    @Resource
    private SmsCodeMapper smsCodeMapper;
    @Resource
    private SmsCodeRedisDAO smsCodeRedisDAO;

    @Resource
    private SmsSendService smsSendService;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void sendSmsCode(SmsCodeSendReqDTO reqDTO) {
        Long tenantId = requireOtpTenantId();
        SmsSceneEnum sceneEnum = SmsSceneEnum.getCodeByScene(reqDTO.getScene());
        Assert.notNull(sceneEnum, "验证码场景({}) 查找不到配置", reqDTO.getScene());
        // 创建验证码
        var request = ServletUtils.getRequest();
        String source = request == null ? reqDTO.getCreateIp() : paidApiGuard.source(request);
        String code = createSmsCode(tenantId, reqDTO.getMobile(), reqDTO.getScene(), source);
        // 发送验证码
        smsSendService.sendSingleSms(reqDTO.getMobile(), null, null,
                sceneEnum.getTemplateCode(), MapUtil.of("code", code));
    }

    private String createSmsCode(Long tenantId, String mobile, Integer scene, String ip) {
        // 保留同场景数据库校验和原错误码；下方另有跨场景的手机号冷却期。
        SmsCodeDO lastSmsCode = smsCodeMapper.selectLastByMobile(tenantId, mobile, null, null);
        SmsCodeDO lastSceneSmsCode = lastSmsCode;
        if (lastSmsCode != null && ObjUtil.notEqual(lastSmsCode.getScene(), scene)) { // 最后一条是其它场景，才需要单独查询本场景
            lastSceneSmsCode = smsCodeMapper.selectLastByMobile(tenantId, mobile, null, scene);
        }
        if (lastSceneSmsCode != null
                && LocalDateTimeUtil.between(lastSceneSmsCode.getCreateTime(), LocalDateTime.now()).toMillis()
                        < smsCodeProperties.getSendFrequency().toMillis()) { // 发送过于频繁
            throw exception(SMS_CODE_SEND_TOO_FAST);
        }
        // 保留租户内自然日检查；下方原子额度额外覆盖跨租户与跨场景。
        if (lastSmsCode != null && isToday(lastSmsCode.getCreateTime()) // 必须是今天，才能计算超过当天的上限
                && lastSmsCode.getTodayIndex() >= smsCodeProperties.getSendMaximumQuantityPerDay()) { // 超过当天发送的上限。
            throw exception(SMS_CODE_EXCEED_SEND_MAXIMUM_QUANTITY_PER_DAY);
        }
        // 校验 IP 跨手机号的发送数量，手机号校验通过后才占用额度：先占当日额度，再占当前小时额度
        if (!paidApiGuard.skipAuxiliaryIp()) {
            LocalDateTime now = LocalDateTime.now();
            if (!smsCodeRedisDAO.tryReserveSendIpDayCount(ip, now, smsCodeProperties.getSendMaximumQuantityPerIpPerDay())) {
                throw exception(SMS_CODE_EXCEED_SEND_MAXIMUM_QUANTITY_PER_IP_PER_DAY);
            }
            if (!smsCodeRedisDAO.tryReserveSendIpHourCount(ip, now, smsCodeProperties.getSendMaximumQuantityPerIpPerHour())) {
                // 小时超限时未发送，归还已占用的当日额度
                smsCodeRedisDAO.releaseSendIpDayCount(ip, now);
                throw exception(SMS_CODE_EXCEED_SEND_MAXIMUM_QUANTITY_PER_IP_PER_HOUR);
            }
        }

        // 与原有自然日/小时额度并行，原子补足跨场景、并发与跨租户的手机号防刷。
        paidApiGuard.requireOtp(mobile, smsCodeProperties.getSendFrequency(), smsCodeProperties.getSendMaximumQuantityPerDay());
        // 创建验证码记录
        String code = Integer.toString(RANDOM.nextInt(1000, 10000));
        SmsCodeDO newSmsCode = SmsCodeDO.builder().tenantId(tenantId).mobile(mobile).code(code).scene(scene)
                .todayIndex(lastSmsCode != null && isToday(lastSmsCode.getCreateTime()) ? lastSmsCode.getTodayIndex() + 1 : 1)
                .createIp(ip).used(false).build();
        smsCodeMapper.insert(newSmsCode);
        return code;
    }

    @Override
    public void useSmsCode(SmsCodeUseReqDTO reqDTO) {
        // 检测验证码是否有效
        SmsCodeDO lastSmsCode = validateSmsCode0(reqDTO.getMobile(), reqDTO.getCode(), reqDTO.getScene());
        // 使用验证码：按未使用条件原子认领，并发使用同一验证码时只有一个请求更新成功，其余按已使用处理
        int updateCount = smsCodeMapper.updateByIdAndUsed(lastSmsCode.getTenantId(), lastSmsCode.getId(), false, SmsCodeDO.builder()
                .used(true).usedTime(LocalDateTime.now()).usedIp(reqDTO.getUsedIp()).build());
        if (updateCount == 0) {
            throw exception(SMS_CODE_USED);
        }
    }

    @Override
    public void validateSmsCode(SmsCodeValidateReqDTO reqDTO) {
        validateSmsCode0(reqDTO.getMobile(), reqDTO.getCode(), reqDTO.getScene());
    }

    private Long requireOtpTenantId() {
        if (!otpTenantEnabled) {
            return 0L;
        }
        Long tenantId = TenantContextHolder.getTenantId();
        if (tenantId == null || tenantId <= 0 || TenantContextHolder.isIgnore()) {
            throw exception(SMS_CODE_NOT_FOUND);
        }
        return tenantId;
    }

    private SmsCodeDO validateSmsCode0(String mobile, String code, Integer scene) {
        // 获得最后一个验证码，只有最后一个验证码有效，避免错误次数分散到历史验证码上
        SmsCodeDO lastSmsCode = smsCodeMapper.selectLastByMobile(requireOtpTenantId(), mobile, null, scene);
        // 若验证码不存在，抛出异常
        if (lastSmsCode == null) {
            throw exception(SMS_CODE_NOT_FOUND);
        }
        // 超过时间
        if (LocalDateTimeUtil.between(lastSmsCode.getCreateTime(), LocalDateTime.now()).toMillis()
                >= smsCodeProperties.getExpireTimes().toMillis()) { // 验证码已过期
            throw exception(SMS_CODE_EXPIRED);
        }
        // 判断验证码是否已被使用
        if (Boolean.TRUE.equals(lastSmsCode.getUsed())) {
            throw exception(SMS_CODE_USED);
        }
        // 预占一次校验次数，达到错误上限后验证码作废
        if (!smsCodeRedisDAO.tryReserveValidateCount(lastSmsCode.getId(),
                smsCodeProperties.getValidateMaximumQuantity(), smsCodeProperties.getExpireTimes())) {
            throw exception(SMS_CODE_EXCEED_VALIDATE_MAXIMUM_QUANTITY);
        }
        // 校验验证码：错误时保留本次次数；正确时归还，正确校验不消耗次数
        // DONE @AI：改用 ObjUtil.notEqual 去掉取反；当前 Hutool 5 的 StrUtil 无 notEquals，两者对 String 的空值语义一致
        if (ObjUtil.notEqual(lastSmsCode.getCode(), code)) {
            throw exception(SMS_CODE_NOT_FOUND);
        }
        smsCodeRedisDAO.releaseValidateCount(lastSmsCode.getId());
        return lastSmsCode;
    }

}
