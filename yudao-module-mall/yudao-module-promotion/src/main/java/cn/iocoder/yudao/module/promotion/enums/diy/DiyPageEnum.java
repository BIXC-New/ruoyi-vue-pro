package cn.iocoder.yudao.module.promotion.enums.diy;

import cn.iocoder.yudao.framework.common.core.ArrayValuable;
import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.Arrays;

/**
 * 装修页面枚举
 *
 * @author jason
 */
@AllArgsConstructor
@Getter
public enum DiyPageEnum implements ArrayValuable<Integer> {

    INDEX(1, "首页", "Home"),
    MY(2, "我的", "My Account"),
    ;

    private static final Integer[] ARRAYS = Arrays.stream(values()).map(DiyPageEnum::getPage).toArray(Integer[]::new);

    /**
     * 页面编号
     */
    private final Integer page;

    /**
     * 页面名称
     */
    private final String name;

    /**
     * 旧版公开页面未配置对应语言时使用的名称
     */
    private final String fallbackName;

    /**
     * 旧版模板只公开两个内置页，独立页面要通过各应用发布后的链接访问。
     */
    public static DiyPageEnum findLegacyPage(String name) {
        if (INDEX.name.equals(name)) {
            return INDEX;
        }
        if (MY.name.equals(name)) {
            return MY;
        }
        return null;
    }

    @Override
    public Integer[] array() {
        return ARRAYS;
    }

}
