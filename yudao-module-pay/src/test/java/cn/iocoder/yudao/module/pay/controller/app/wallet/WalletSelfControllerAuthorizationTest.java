package cn.iocoder.yudao.module.pay.controller.app.wallet;

import cn.iocoder.yudao.framework.common.enums.UserTypeEnum;
import cn.iocoder.yudao.framework.common.pojo.PageParam;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.framework.security.core.LoginUser;
import cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils;
import cn.iocoder.yudao.module.pay.controller.app.wallet.vo.recharge.AppPayWalletRechargeCreateReqVO;
import cn.iocoder.yudao.module.pay.controller.app.wallet.vo.transaction.AppPayWalletTransactionPageReqVO;
import cn.iocoder.yudao.module.pay.dal.dataobject.wallet.PayWalletDO;
import cn.iocoder.yudao.module.pay.dal.dataobject.wallet.PayWalletRechargeDO;
import cn.iocoder.yudao.module.pay.service.wallet.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.LocalDateTime;

import static org.mockito.Mockito.*;

class WalletSelfControllerAuthorizationTest {
    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void walletSummaryHistoryAndRechargeAlwaysUseAuthenticatedMember() {
        var wallet = mock(PayWalletService.class);
        var ledger = mock(PayWalletTransactionService.class);
        var recharge = mock(PayWalletRechargeService.class);
        var wc = new AppPayWalletController();
        var lc = new AppPayWalletTransactionController();
        var rc = new AppPayWalletRechargeController();
        ReflectionTestUtils.setField(wc, "payWalletService", wallet);
        ReflectionTestUtils.setField(lc, "payWalletTransactionService", ledger);
        ReflectionTestUtils.setField(rc, "walletRechargeService", recharge);

        long user = 42L;
        int member = UserTypeEnum.MEMBER.getValue();
        var request = new MockHttpServletRequest();
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        SecurityFrameworkUtils.setLoginUser(new LoginUser().setId(user).setTenantId(7L).setUserType(member), request);

        var historyPage = new AppPayWalletTransactionPageReqVO();
        var rechargePage = new PageParam();
        var create = new AppPayWalletRechargeCreateReqVO().setPayPrice(100);
        var window = new LocalDateTime[]{LocalDateTime.of(2025,1,1,0,0), LocalDateTime.of(2025,1,3,0,0)};
        when(wallet.getOrCreateWallet(user, member)).thenReturn(new PayWalletDO().setId(77L));
        when(ledger.getWalletTransactionPage(user, member, historyPage)).thenReturn(PageResult.empty());
        when(recharge.getWalletRechargePackagePage(user, member, rechargePage, true)).thenReturn(PageResult.empty());
        when(recharge.createWalletRecharge(eq(user), eq(member), anyString(), same(create)))
                .thenReturn(new PayWalletRechargeDO().setId(44L));

        wc.getPayWallet();
        lc.getWalletTransactionPage(historyPage);
        lc.getWalletTransactionSummary(window);
        rc.getWalletRechargePage(rechargePage);
        rc.createWalletRecharge(create);
        verify(wallet).getOrCreateWallet(user, member);
        verify(ledger).getWalletTransactionPage(user, member, historyPage);
        verify(ledger).getWalletTransactionSummary(user, member, window);
        verify(recharge).getWalletRechargePackagePage(user, member, rechargePage, true);
        verify(recharge).createWalletRecharge(eq(user), eq(member), anyString(), same(create));
        verifyNoMoreInteractions(wallet, ledger, recharge);
    }
}
