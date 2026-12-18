package cn.iocoder.yudao.module.pay.service.channel;

import cn.hutool.core.lang.Assert;
import cn.hutool.core.util.ObjectUtil;
import cn.iocoder.yudao.framework.common.enums.CommonStatusEnum;
import cn.iocoder.yudao.framework.common.util.json.JsonUtils;
import cn.iocoder.yudao.module.pay.enums.PayChannelEnum;
import cn.iocoder.yudao.module.pay.framework.pay.core.client.PayClient;
import cn.iocoder.yudao.module.pay.framework.pay.core.client.PayClientConfig;
import cn.iocoder.yudao.module.pay.framework.pay.core.client.PayClientFactory;
import cn.iocoder.yudao.module.pay.controller.admin.channel.vo.PayChannelCreateReqVO;
import cn.iocoder.yudao.module.pay.controller.admin.channel.vo.PayChannelUpdateReqVO;
import cn.iocoder.yudao.module.pay.convert.channel.PayChannelConvert;
import cn.iocoder.yudao.module.pay.dal.dataobject.channel.PayChannelDO;
import cn.iocoder.yudao.module.pay.dal.mysql.channel.PayChannelMapper;
import cn.iocoder.yudao.module.pay.framework.pay.core.client.impl.NonePayClientConfig;
import cn.iocoder.yudao.module.pay.framework.pay.core.client.impl.alipay.AlipayPayClientConfig;
import cn.iocoder.yudao.module.pay.framework.pay.core.client.impl.weixin.WxPayClientConfig;
import jakarta.annotation.Resource;
import jakarta.validation.Validator;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.validation.annotation.Validated;

import java.util.Collection;
import java.util.List;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.module.pay.enums.ErrorCodeConstants.*;

/**
 * 支付渠道 Service 实现类
 *
 * @author aquan
 */
@Service
@Slf4j
@Validated
public class PayChannelServiceImpl implements PayChannelService {

    @Resource
    private PayClientFactory payClientFactory;

    @Resource
    private PayChannelMapper payChannelMapper;

    @Resource
    private Validator validator;

    @Resource
    private cn.iocoder.yudao.framework.security.core.service.SecurityFrameworkService access;

    @Resource
    private cn.iocoder.yudao.module.pay.framework.pay.config.PayRuntimePolicy policy;

    private boolean allowedCode(String code) {
        return !PayChannelEnum.MOCK.getCode().equals(code) || (policy != null && policy.mockAllowed());
    }

    @Override
    public Long createChannel(PayChannelCreateReqVO reqVO) {
        if (!allowedCode(reqVO.getCode()) && CommonStatusEnum.isEnable(reqVO.getStatus())) {
            throw exception(CHANNEL_IS_DISABLE);
        }
        // 断言是否有重复的
        PayChannelDO dbChannel = getChannelByAppIdAndCode(reqVO.getAppId(), reqVO.getCode());
        if (dbChannel != null) {
            throw exception(CHANNEL_EXIST_SAME_CHANNEL_ERROR);
        }

        // 新增渠道
        PayChannelDO channel = PayChannelConvert.INSTANCE.convert(reqVO)
                .setConfig(parseConfig(reqVO.getCode(), reqVO.getConfig()));
        payChannelMapper.insert(channel);
        return channel.getId();
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(rollbackFor = Exception.class)
    public void updateChannel(PayChannelUpdateReqVO updateReqVO) {
        // Serialize updates, so a metadata edit cannot restore a key that a concurrent rotation retired.
        PayChannelDO dbChannel = payChannelMapper.selectForCredentialUpdate(updateReqVO.getId());
        if (dbChannel == null) {
            throw exception(CHANNEL_NOT_FOUND);
        }

        if (!allowedCode(dbChannel.getCode()) && CommonStatusEnum.isEnable(updateReqVO.getStatus())) {
            throw exception(CHANNEL_IS_DISABLE);
        }
        // 更新
        if (!java.util.Objects.equals(updateReqVO.getAppId(), dbChannel.getAppId())) {
            throw exception(CHANNEL_CONFIG_INVALID);
        }
        var edit = cn.iocoder.yudao.module.pay.convert.channel.PayChannelCredentials.merge(dbChannel.getConfig(), updateReqVO.getConfig());
        if (edit.replaced() && !access.hasPermission("pay:channel:rotate-credential")) {
            throw exception(cn.iocoder.yudao.framework.common.exception.enums.GlobalErrorCodeConstants.FORBIDDEN);
        }
        PayChannelDO channel = PayChannelConvert.INSTANCE.convert(updateReqVO)
                .setConfig(parseConfig(dbChannel.getCode(), edit.json()));
        // Channel IDs are order/refund route identities. Rotate keys, never reassign a mini merchant.
        if (PayChannelEnum.WX_LITE.getCode().equals(dbChannel.getCode())
                && (!(dbChannel.getConfig() instanceof WxPayClientConfig previous)
                    || !(channel.getConfig() instanceof WxPayClientConfig next)
                    || !java.util.Objects.equals(dbChannel.getAppId(), channel.getAppId())
                    || !java.util.Objects.equals(previous.getAppId(), next.getAppId())
                    || !java.util.Objects.equals(previous.getMchId(), next.getMchId())
                    || !java.util.Objects.equals(previous.getApiVersion(), next.getApiVersion()))) {
            throw exception(CHANNEL_NOT_FOUND);
        }
        payChannelMapper.updateById(channel);
    }

    /**
     * 解析并校验配置
     *
     * @param code      渠道编码
     * @param configStr 配置
     * @return 支付配置
     */
    private PayClientConfig parseConfig(String code, String configStr) {
        // 解析配置
        Class<? extends PayClientConfig> payClass = PayChannelEnum.isAlipay(code) ? AlipayPayClientConfig.class
                : PayChannelEnum.isWeixin(code) ? WxPayClientConfig.class
                : NonePayClientConfig.class;
        if (ObjectUtil.isNull(payClass)) {
            throw exception(CHANNEL_NOT_FOUND);
        }
        PayClientConfig config = JsonUtils.parseObject2(configStr, payClass);
        Assert.notNull(config);
        if (config instanceof AlipayPayClientConfig ali && !java.util.Set.of(
                "https://openapi.alipay.com/gateway.do", "https://openapi-sandbox.dl.alipaydev.com/gateway.do").contains(
                        java.util.Objects.toString(ali.getServerUrl(), ""))) {
            throw exception(CHANNEL_CONFIG_INVALID);
        }

        // 验证参数
        config.validate(validator);
        return config;
    }

    @Override
    public void deleteChannel(Long id) {
        // 校验存在
        validateChannelExists(id);

        // 删除
        payChannelMapper.deleteById(id);
    }

    private PayChannelDO validateChannelExists(Long id) {
        PayChannelDO channel = payChannelMapper.selectById(id);
        if (channel == null) {
            throw exception(CHANNEL_NOT_FOUND);
        }
        return channel;
    }

    @Override
    public PayChannelDO getChannel(Long id) {
        return payChannelMapper.selectById(id);
    }

    @Override
    public List<PayChannelDO> getChannelListByAppIds(Collection<Long> appIds) {
        return payChannelMapper.selectListByAppIds(appIds);
    }

    @Override
    public PayChannelDO getChannelByAppIdAndCode(Long appId, String code) {
        return payChannelMapper.selectByAppIdAndCode(appId, code);
    }

    @Override
    public PayChannelDO validPayChannel(Long id) {
        PayChannelDO channel = payChannelMapper.selectById(id);
        validPayChannel(channel);
        return channel;
    }

    @Override
    public PayChannelDO validPayChannel(Long appId, String code) {
        PayChannelDO channel = payChannelMapper.selectByAppIdAndCode(appId, code);
        validPayChannel(channel);
        return channel;
    }

    private void validPayChannel(PayChannelDO channel) {
        if (channel == null) {
            throw exception(CHANNEL_NOT_FOUND);
        }
        if (!allowedCode(channel.getCode()) || CommonStatusEnum.DISABLE.getStatus().equals(channel.getStatus())) {
            throw exception(CHANNEL_IS_DISABLE);
        }
    }

    @Override
    public List<PayChannelDO> getEnableChannelList(Long appId) {
        return payChannelMapper.selectListByAppId(appId, CommonStatusEnum.ENABLE.getStatus()).stream()
                .filter(channel -> allowedCode(channel.getCode())).toList();
    }

    @Override
    public List<PayChannelDO> getChannelListByAppId(Long appId) {
        return payChannelMapper.selectListByAppId(appId);
    }

    @Override
    public PayClient getPayClient(Long id) {
        PayChannelDO channel = validPayChannel(id);
        return payClientFactory.createOrUpdatePayClient(id, channel.getCode(), channel.getConfig());
    }

}
