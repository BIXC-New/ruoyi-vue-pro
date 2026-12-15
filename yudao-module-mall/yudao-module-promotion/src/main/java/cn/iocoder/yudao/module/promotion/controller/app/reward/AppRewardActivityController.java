package cn.iocoder.yudao.module.promotion.controller.app.reward;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.common.util.object.BeanUtils;
import cn.iocoder.yudao.module.product.util.MallLanguage;
import cn.iocoder.yudao.module.promotion.controller.app.reward.vo.AppRewardActivityRespVO;
import cn.iocoder.yudao.module.promotion.dal.dataobject.reward.RewardActivityDO;
import cn.iocoder.yudao.module.promotion.service.reward.RewardActivityService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.annotation.security.PermitAll;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;

@Tag(name = "用户 App - 满减送活动", description = "供商城买家使用，涵盖满减送活动相关接口。涉及个人记录的操作按当前账户范围处理。")
@RestController
@RequestMapping("/promotion/reward-activity")
@Validated
public class AppRewardActivityController {

    @Resource
    private RewardActivityService rewardActivityService;

    @GetMapping("/get")
    @Operation(summary = "获得满减送活动", description = "根据请求标识查询指定满减送活动的明细。")
    @Parameter(name = "id", description = "满减送活动编号", required = true, example = "1024")
    @PermitAll
    public CommonResult<AppRewardActivityRespVO> getRewardActivity(@RequestParam("id") Long id) {
        RewardActivityDO activity = rewardActivityService.getRewardActivity(id);
        if (activity == null) {
            return success(null);
        }
        // 拼接 Rule 描述
        String language = MallLanguage.current();
        AppRewardActivityRespVO activityVO = BeanUtils.toBean(activity, AppRewardActivityRespVO.class)
                .setName(MallLanguage.text(language, activity.getTranslations(), "name", activity.getName(), "Special offer"));
        for (int i = 0; i < activityVO.getRules().size(); i++) {
            AppRewardActivityRespVO.Rule ruleVO = activityVO.getRules().get(i);
            RewardActivityDO.Rule rule = activity.getRules().get(i);
            ruleVO.setDescription(rewardActivityService.getRewardActivityRuleDescription(activity.getConditionType(), rule, language));
        }
        return success(activityVO);
    }

}
