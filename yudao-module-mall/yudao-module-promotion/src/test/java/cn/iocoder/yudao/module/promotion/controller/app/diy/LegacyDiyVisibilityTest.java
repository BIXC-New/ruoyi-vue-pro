package cn.iocoder.yudao.module.promotion.controller.app.diy;

import cn.iocoder.yudao.module.promotion.dal.dataobject.diy.*;
import cn.iocoder.yudao.module.promotion.enums.diy.DiyPageEnum;
import cn.iocoder.yudao.module.promotion.service.diy.*;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class LegacyDiyVisibilityTest {
    @Test
    void onlyLiveTemplateAndItsPublicPagesAreReadable() {
        var templates = mock(DiyTemplateService.class);
        var pages = mock(DiyPageService.class);
        var tc = new AppDiyTemplateController();
        var pc = new AppDiyPageController();
        for (Object controller : new Object[] {tc, pc}) {
            ReflectionTestUtils.setField(controller, "diyTemplateService", templates);
            ReflectionTestUtils.setField(controller, "diyPageService", pages);
        }
        var page = new DiyPageDO().setName(DiyPageEnum.INDEX.getName()).setId(5L).setProperty("{}");
        when(pages.getDiyPage(5L)).thenReturn(page);
        assertNull(pc.getDiyPage(5L).getData());
        when(templates.getUsedDiyTemplate()).thenReturn(new DiyTemplateDO().setId(8L).setUsed(true));
        assertNull(tc.getDiyTemplate(9L).getData());
        verify(templates, never()).getDiyTemplate(anyLong());
        assertNull(pc.getDiyPage(5L).getData());
        page.setTemplateId(9L);
        assertNull(pc.getDiyPage(5L).getData());
        page.setTemplateId(8L);
        assertNotNull(pc.getDiyPage(5L).getData());
        page.setName("draft");
        assertNull(pc.getDiyPage(5L).getData());
    }
}
