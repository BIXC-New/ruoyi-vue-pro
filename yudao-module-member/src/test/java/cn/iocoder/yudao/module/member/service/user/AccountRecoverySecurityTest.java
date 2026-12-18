package cn.iocoder.yudao.module.member.service.user;

import cn.iocoder.yudao.framework.common.biz.system.oauth2.OAuth2TokenCommonApi;
import cn.iocoder.yudao.framework.common.enums.UserTypeEnum;
import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.security.core.LoginUser;
import cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils;
import cn.iocoder.yudao.module.member.controller.app.auth.vo.AppAuthSmsSendReqVO;
import cn.iocoder.yudao.module.member.controller.app.user.AppMemberUserController;
import cn.iocoder.yudao.module.member.controller.app.user.vo.*;
import cn.iocoder.yudao.module.member.dal.dataobject.user.MemberUserDO;
import cn.iocoder.yudao.module.member.dal.mysql.user.MemberUserMapper;
import cn.iocoder.yudao.module.member.service.auth.MemberAuthServiceImpl;
import cn.iocoder.yudao.module.system.api.sms.SmsCodeApi;
import cn.iocoder.yudao.module.system.api.social.SocialClientApi;
import cn.iocoder.yudao.module.system.api.social.dto.SocialWxPhoneNumberInfoRespDTO;
import org.junit.jupiter.api.*;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.*;

/** Synthetic service/controller contract. No SMS or WeChat connection is made. */
class AccountRecoverySecurityTest {
    private static final Long ID = 91L;
    private static final String OLD = "13000000001", NEW = "13000000002";
    private final SmsCodeApi sms = mock(SmsCodeApi.class);
    private final MemberUserMapper repo = mock(MemberUserMapper.class);
    private final OAuth2TokenCommonApi sessions = mock(OAuth2TokenCommonApi.class);
    private final SocialClientApi wx = mock(SocialClientApi.class);
    private final MemberUserServiceImpl service = new MemberUserServiceImpl();
    private final AppMemberUserController api = new AppMemberUserController();
    private final MemberUserDO account = MemberUserDO.builder().id(ID).mobile(OLD).build();

    @BeforeEach
    void setup() {
        var encoder = mock(PasswordEncoder.class);
        ReflectionTestUtils.setField(service, "passwordEncoder", encoder);
        ReflectionTestUtils.setField(service, "smsCodeApi", sms);
        ReflectionTestUtils.setField(service, "memberUserMapper", repo);
        ReflectionTestUtils.setField(service, "oauth2TokenApi", sessions);
        ReflectionTestUtils.setField(service, "socialClientApi", wx);
        ReflectionTestUtils.setField(api, "userService", service);
        SecurityFrameworkUtils.setLoginUser(new LoginUser().setId(ID).setTenantId(10L)
                .setUserType(UserTypeEnum.MEMBER.getValue()), new MockHttpServletRequest());
        when(repo.lockById(ID)).thenReturn(account);
        when(repo.lockByMobile(OLD)).thenReturn(account);
        when(encoder.encode("synthetic")).thenReturn("encoded");
    }
    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    private AppMemberUserUpdateMobileReqVO mobile() {
        return new AppMemberUserUpdateMobileReqVO().setMobile(NEW).setCode("2222");
    }
    @Test
    void existingNumberNeedsBothIndependentFactorsAndRevokesSessions() {
        api.updateUserMobile(mobile().setOldCode("1111"));
        var writes = inOrder(sms,repo,sessions);
        writes.verify(sms).useSmsCode(argThat(v -> OLD.equals(v.getMobile()) && v.getScene()==6 && "1111".equals(v.getCode())));
        writes.verify(sms).useSmsCode(argThat(v -> NEW.equals(v.getMobile()) && v.getScene()==2 && "2222".equals(v.getCode())));
        writes.verify(repo).updateById(argThat((MemberUserDO u) -> ID.equals(u.getId()) && NEW.equals(u.getMobile())));
        writes.verify(sessions).removeAccessToken(ID, UserTypeEnum.MEMBER.getValue());
    }
    @Test
    void noChangingBoundNumberWithOnlyNewProof() {
        assertThrows(ServiceException.class, () -> api.updateUserMobile(mobile()));
        verifyNoInteractions(sms,sessions);
        verify(repo,never()).updateById(any(MemberUserDO.class));
    }
    @Test
    void failedOldProofDoesNotPersistOrRevoke() {
        doThrow(ServiceException.class).when(sms).useSmsCode(any());
        assertThrows(ServiceException.class, () -> api.updateUserMobile(mobile().setOldCode("1111")));
        verify(repo,never()).updateById(any(MemberUserDO.class));
        verifyNoInteractions(sessions);
    }
    @Test
    void firstSmsBindingPreservesSignedInOnboarding() {
        account.setMobile(null);
        api.updateUserMobile(mobile());
        verify(sms).useSmsCode(argThat(v -> NEW.equals(v.getMobile()) && v.getScene()==2));
        verifyNoMoreInteractions(sms);
        verifyNoInteractions(sessions);
        verify(repo).updateById(argThat((MemberUserDO u) -> ID.equals(u.getId()) && NEW.equals(u.getMobile())));
    }
    @Test
    void firstWechatBindingOnly() {
        var req = new AppMemberUserUpdateMobileByWeixinReqVO().setCode("fixture");
        assertThrows(ServiceException.class, () -> service.updateUserMobileByWeixin(ID, req));
        verifyNoInteractions(wx);
        account.setMobile("");
        var phone = new SocialWxPhoneNumberInfoRespDTO().setPhoneNumber(NEW);
        when(wx.getWxMaPhoneNumberInfo(UserTypeEnum.MEMBER.getValue(), "fixture")).thenReturn(phone);
        service.updateUserMobileByWeixin(ID, req);
        verify(repo).updateById(argThat((MemberUserDO u) -> ID.equals(u.getId()) && NEW.equals(u.getMobile())));
        verifyNoInteractions(sessions);
    }
    @Test
    void onlyRegisteredMobileGetsOldVerificationCode() {
        var auth = new MemberAuthServiceImpl();
        ReflectionTestUtils.setField(auth,"userService",service);
        ReflectionTestUtils.setField(auth,"smsCodeApi",sms);
        when(repo.selectById(ID)).thenReturn(account);
        auth.sendSmsCode(ID,new AppAuthSmsSendReqVO().setMobile(NEW).setScene(6));
        verify(sms).sendSmsCode(argThat(v -> OLD.equals(v.getMobile()) && v.getScene()==6));
    }
    @Test
    void concurrentChangeCannotIssueSessionUsingStaleCredential() {
        var verified = MemberUserDO.builder().id(ID).mobile(OLD).password("older").status(0).build();
        account.setPassword("newer").setStatus(0);
        assertThrows(ServiceException.class, () -> service.withVerifiedCredentials(verified, () -> fail("not issued")));
        assertEquals("issued", service.withVerifiedCredentials(account, () -> "issued"));
    }

    @Test
    void passwordChangeReauthenticatesThisMember() {
        api.updateUserPassword(new AppMemberUserUpdatePasswordReqVO().setCode("1111").setPassword("synthetic"));
        verify(sms).useSmsCode(argThat(v -> OLD.equals(v.getMobile()) && v.getScene()==3));
        verify(sessions).removeAccessToken(ID, UserTypeEnum.MEMBER.getValue());
    }
    @Test
    void passwordRecoveryInvalidatesTargetOnly() {
        api.resetUserPassword(new AppMemberUserResetPasswordReqVO().setMobile(OLD).setCode("1111").setPassword("synthetic"));
        verify(sms).useSmsCode(argThat(v -> OLD.equals(v.getMobile()) && v.getScene()==4));
        verify(sessions).removeAccessToken(ID, UserTypeEnum.MEMBER.getValue());
        verifyNoMoreInteractions(sessions);
    }
}
