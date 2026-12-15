package cn.iocoder.yudao.module.promotion.controller.app.diy;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.common.util.object.BeanUtils;
import cn.iocoder.yudao.module.product.util.MallLanguage;
import cn.iocoder.yudao.module.promotion.controller.app.diy.vo.AppDiyPagePropertyRespVO;
import cn.iocoder.yudao.module.promotion.dal.dataobject.diy.DiyPageDO;
import cn.iocoder.yudao.module.promotion.enums.diy.DiyPageEnum;
import cn.iocoder.yudao.module.promotion.service.diy.DiyPageService;
import cn.iocoder.yudao.module.promotion.util.DiyTranslations;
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

@Tag(name = "用户 APP - 装修页面", description = "供商城买家使用，涵盖装修页面相关接口。涉及个人记录的操作按当前账户范围处理。")
@RestController
@RequestMapping("/promotion/diy-page")
@Validated
public class AppDiyPageController {

    @Resource
    private DiyPageService diyPageService;

    @GetMapping("/get")
    @Operation(summary = "获得装修页面", description = "根据请求标识查询指定装修页面的明细。")
    @Parameter(name = "id", description = "装修页面编号", required = true, example = "1024")
    @PermitAll
    public CommonResult<AppDiyPagePropertyRespVO> getDiyPage(@RequestParam("id") Long id) {
        DiyPageDO diyPage = diyPageService.getDiyPage(id);
        if (diyPage == null) {
            return success(null);
        }
        String fallbackName = "Store Page";
        if (DiyPageEnum.INDEX.getName().equals(diyPage.getName())) {
            fallbackName = "Home";
        } else if (DiyPageEnum.MY.getName().equals(diyPage.getName())) {
            fallbackName = "My Account";
        }
        AppDiyPagePropertyRespVO response = BeanUtils.toBean(diyPage, AppDiyPagePropertyRespVO.class);
        response.setName(MallLanguage.text(diyPage.getTranslations(), "name", diyPage.getName(), fallbackName));
        response.setProperty(DiyTranslations.property(diyPage.getTranslations(), diyPage.getProperty()));
        return success(response);
    }

}
