package cn.iocoder.yudao.module.promotion.convert.coupon;

import cn.hutool.core.map.MapUtil;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.framework.common.util.collection.CollectionUtils;
import cn.iocoder.yudao.module.product.util.MallLanguage;
import cn.iocoder.yudao.module.promotion.controller.admin.coupon.vo.template.CouponTemplateCreateReqVO;
import cn.iocoder.yudao.module.promotion.controller.admin.coupon.vo.template.CouponTemplatePageReqVO;
import cn.iocoder.yudao.module.promotion.controller.admin.coupon.vo.template.CouponTemplateRespVO;
import cn.iocoder.yudao.module.promotion.controller.admin.coupon.vo.template.CouponTemplateUpdateReqVO;
import cn.iocoder.yudao.module.promotion.controller.app.coupon.vo.template.AppCouponTemplatePageReqVO;
import cn.iocoder.yudao.module.promotion.controller.app.coupon.vo.template.AppCouponTemplateRespVO;
import cn.iocoder.yudao.module.promotion.dal.dataobject.coupon.CouponTemplateDO;
import org.mapstruct.Mapper;
import org.mapstruct.factory.Mappers;

import java.util.List;
import java.util.Map;

/**
 * 优惠劵模板 Convert
 *
 * @author 芋道源码
 */
@Mapper
public interface CouponTemplateConvert {

    CouponTemplateConvert INSTANCE = Mappers.getMapper(CouponTemplateConvert.class);

    CouponTemplateDO convert(CouponTemplateCreateReqVO bean);

    CouponTemplateDO convert(CouponTemplateUpdateReqVO bean);

    CouponTemplateRespVO convert(CouponTemplateDO bean);

    PageResult<CouponTemplateRespVO> convertPage(PageResult<CouponTemplateDO> page);

    CouponTemplatePageReqVO convert(AppCouponTemplatePageReqVO pageReqVO, List<Integer> canTakeTypes, Integer productScope, Long productScopeValue);

    AppCouponTemplateRespVO convertApp(CouponTemplateDO template);

    default AppCouponTemplateRespVO convertApp(CouponTemplateDO template, Map<Long, Boolean> userCanTakeMap) {
        AppCouponTemplateRespVO response = convertApp(template);
        response.setName(MallLanguage.text(template.getTranslations(), "name", template.getName(), "Coupon"));
        response.setDescription(MallLanguage.text(template.getTranslations(), "description", template.getDescription()));
        response.setCanTake(MapUtil.getBool(userCanTakeMap, template.getId(), false));
        return response;
    }

    default PageResult<AppCouponTemplateRespVO> convertAppPage(PageResult<CouponTemplateDO> pageResult,
                                                             Map<Long, Boolean> userCanTakeMap) {
        return new PageResult<>(convertAppList(pageResult.getList(), userCanTakeMap), pageResult.getTotal());
    }

    default List<AppCouponTemplateRespVO> convertAppList(List<CouponTemplateDO> list, Map<Long, Boolean> userCanTakeMap) {
        return CollectionUtils.convertList(list, template -> convertApp(template, userCanTakeMap));
    }

    List<CouponTemplateRespVO> convertList(List<CouponTemplateDO> list);

}
