package cn.iocoder.yudao.module.promotion.controller.app.banner;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.module.product.util.MallLanguage;
import cn.iocoder.yudao.module.promotion.controller.app.banner.vo.AppBannerRespVO;
import cn.iocoder.yudao.module.promotion.convert.banner.BannerConvert;
import cn.iocoder.yudao.module.promotion.dal.dataobject.banner.BannerDO;
import cn.iocoder.yudao.module.promotion.service.banner.BannerService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.security.PermitAll;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import jakarta.annotation.Resource;
import java.util.List;
import java.util.Map;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;
import static cn.iocoder.yudao.framework.common.util.collection.CollectionUtils.convertMap;

@RestController
@RequestMapping("/promotion/banner")
@Tag(name = "商城首页轮播图", description = "按展示位置提供商城轮播图，并记录轮播图点击量。")
@Validated
public class AppBannerController {

    @Resource
    private BannerService bannerService;

    @GetMapping("/list")
    @Operation(summary = "查询指定位置的轮播图", description = "按轮播图展示位置查询列表，并按当前商城语言返回可用的标题和图片。")
    @Parameter(name = "position", description = "轮播图在商城页面的展示位置编号", example = "1")
    @PermitAll
    public CommonResult<List<AppBannerRespVO>> getBannerList(@RequestParam("position") Integer position) {
        List<BannerDO> bannerList = bannerService.getBannerListByPosition(position);
        Map<Long, BannerDO> bannersById = convertMap(bannerList, BannerDO::getId);
        List<AppBannerRespVO> response = BannerConvert.INSTANCE.convertList01(bannerList);
        response.forEach(banner -> {
            BannerDO source = bannersById.get(banner.getId());
            banner.setTitle(MallLanguage.text(source.getTranslations(), "title", source.getTitle(), "Banner"));
            banner.setPicUrl(MallLanguage.text(source.getTranslations(), "picUrl", source.getPicUrl(), source.getPicUrl()));
        });
        return success(response);
    }

    @PutMapping("/add-browse-count")
    @Operation(summary = "增加 Banner 点击量", description = "记录本次点击，用于展示运营统计，不修改推荐位设置。")
    @Parameter(name = "id", description = "Banner 编号", example = "1024")
    @PermitAll
    public CommonResult<Boolean> addBrowseCount(@RequestParam("id") Long id) {
        bannerService.addBannerBrowseCount(id);
        return success(true);
    }

}
