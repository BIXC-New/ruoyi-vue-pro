package cn.iocoder.yudao.module.system.service.oauth2;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.map.MapUtil;
import cn.hutool.core.util.IdUtil;
import cn.hutool.core.util.ObjectUtil;
import cn.hutool.core.util.StrUtil;
import cn.iocoder.yudao.framework.common.enums.UserTypeEnum;
import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.common.exception.enums.GlobalErrorCodeConstants;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.framework.common.util.date.DateUtils;
import cn.iocoder.yudao.framework.security.core.LoginUser;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.system.controller.admin.oauth2.vo.token.OAuth2AccessTokenPageReqVO;
import cn.iocoder.yudao.module.system.dal.dataobject.oauth2.OAuth2AccessTokenDO;
import cn.iocoder.yudao.module.system.dal.dataobject.oauth2.OAuth2ClientDO;
import cn.iocoder.yudao.module.system.dal.dataobject.oauth2.OAuth2CodeDO;
import cn.iocoder.yudao.module.system.dal.dataobject.oauth2.OAuth2RefreshTokenDO;
import cn.iocoder.yudao.module.system.dal.dataobject.user.AdminUserDO;
import cn.iocoder.yudao.module.system.dal.mysql.oauth2.OAuth2AccessTokenMapper;
import cn.iocoder.yudao.module.system.dal.mysql.oauth2.OAuth2CodeMapper;
import cn.iocoder.yudao.module.system.dal.mysql.oauth2.OAuth2RefreshTokenMapper;
import cn.iocoder.yudao.module.system.dal.redis.oauth2.OAuth2AccessTokenRedisDAO;
import cn.iocoder.yudao.module.system.service.user.AdminUserService;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception0;
import static cn.iocoder.yudao.framework.common.util.collection.CollectionUtils.convertList;
import static cn.iocoder.yudao.framework.common.util.collection.CollectionUtils.convertSet;

/**
 * OAuth2.0 Token Service 实现类
 *
 * @author 芋道源码
 */
@Service
@Slf4j
public class OAuth2TokenServiceImpl implements OAuth2TokenService {

    private static final int REMOVE_ADMIN_USER_TOKENS_BATCH_SIZE = 500;

    @Resource
    private OAuth2AccessTokenMapper oauth2AccessTokenMapper;
    @Resource
    private OAuth2RefreshTokenMapper oauth2RefreshTokenMapper;
    @Resource
    private OAuth2CodeMapper oauth2CodeMapper;

    @Resource
    private OAuth2AccessTokenRedisDAO oauth2AccessTokenRedisDAO;

    @Resource
    private OAuth2ClientService oauth2ClientService;
    @Resource
    @Lazy // 懒加载，避免循环依赖
    private AdminUserService adminUserService;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public OAuth2AccessTokenDO createAccessToken(Long userId, Integer userType, String clientId, List<String> scopes) {
        OAuth2ClientDO clientDO = oauth2ClientService.validOAuthClientFromCache(clientId);
        // 创建刷新令牌
        OAuth2RefreshTokenDO refreshTokenDO = createOAuth2RefreshToken(userId, userType, clientDO, scopes);
        // 创建访问令牌
        return createOAuth2AccessToken(refreshTokenDO, clientDO);
    }

    @Override
    @Transactional(noRollbackFor = ServiceException.class)
    public OAuth2AccessTokenDO refreshAccessToken(String refreshToken, String clientId) {
        // 查询访问令牌
        OAuth2RefreshTokenDO refreshTokenDO = oauth2RefreshTokenMapper.selectByRefreshTokenForUpdate(refreshToken);
        if (refreshTokenDO == null) {
            throw exception0(GlobalErrorCodeConstants.BAD_REQUEST.getCode(), "无效的刷新令牌");
        }

        // 校验 Client 匹配
        OAuth2ClientDO clientDO = oauth2ClientService.validOAuthClientFromCache(clientId);
        if (ObjectUtil.notEqual(clientId, refreshTokenDO.getClientId())) {
            throw exception0(GlobalErrorCodeConstants.BAD_REQUEST.getCode(), "刷新令牌的客户端编号不正确");
        }

        // 已过期的情况下，删除刷新令牌及其访问令牌
        if (DateUtils.isExpired(refreshTokenDO.getExpiresTime())) {
            removeAccessTokenListByRefreshToken(refreshToken, null);
            oauth2RefreshTokenMapper.deleteById(refreshTokenDO.getId());
            throw exception0(GlobalErrorCodeConstants.UNAUTHORIZED.getCode(), "刷新令牌已过期");
        }

        // 创建访问令牌
        // 注意：不删除该刷新令牌下的旧访问令牌，由其有效期自然结束，退出登录时再一并删除
        // 原因是：多个标签页共享同一个刷新令牌，若刷新时删除，会使其它标签页的访问令牌失效，导致互相刷新甚至被踢下线
        // 相关 issue：https://github.com/YunaiV/ruoyi-vue-pro/issues/1332
        return createOAuth2AccessToken(refreshTokenDO, clientDO);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void revokeBrowserRefresh(String refreshToken, long tenantId, boolean admin) {
        OAuth2RefreshTokenDO row = oauth2RefreshTokenMapper.selectByRefreshTokenForUpdate(refreshToken);
        if (row == null || !java.util.Objects.equals(row.getTenantId(), tenantId)
                || !java.util.Objects.equals(row.getUserType(), admin ? UserTypeEnum.ADMIN.getValue() : UserTypeEnum.MEMBER.getValue())) {
            return;
        }
        removeAccessTokenListByRefreshToken(refreshToken, null);
        oauth2RefreshTokenMapper.deleteById(row.getId());
        oauth2AccessTokenRedisDAO.delete(refreshToken);
    }

    @Override
    public OAuth2AccessTokenDO getAccessToken(String accessToken) {
        // MySQL 是会话权威源。不要读取旧版本曾写入的 refresh 别名，已撤销的记录立即失效。
        // 仅按带索引的 access_token 查一次，不采信可滞后的缓存。
        return oauth2AccessTokenMapper.selectByAccessToken(accessToken);
    }

    @Override
    public String findRevocableSession(Long id, Long tenantId) {
        OAuth2AccessTokenDO row = oauth2AccessTokenMapper.selectById(id);
        return row != null && java.util.Objects.equals(tenantId == null ? 0L : tenantId, row.getTenantId()) ? row.getAccessToken() : null;
    }

    @Override
    public OAuth2AccessTokenDO checkAccessToken(String accessToken) {
        OAuth2AccessTokenDO accessTokenDO = getAccessToken(accessToken);
        if (accessTokenDO == null) {
            throw exception0(GlobalErrorCodeConstants.UNAUTHORIZED.getCode(), "访问令牌不存在");
        }
        if (DateUtils.isExpired(accessTokenDO.getExpiresTime())) {
            throw exception0(GlobalErrorCodeConstants.UNAUTHORIZED.getCode(), "访问令牌已过期");
        }
        return accessTokenDO;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public OAuth2AccessTokenDO removeAccessToken(String accessToken) {
        // 删除访问令牌
        OAuth2AccessTokenDO accessTokenDO = oauth2AccessTokenMapper.selectByAccessToken(accessToken);
        if (accessTokenDO == null) {
            return null;
        }
        // 删除同一刷新令牌下的所有访问令牌。原因是：刷新时保留了旧访问令牌，多个标签页可能各持有一个，需一并删除
        // 相关 issue：https://github.com/YunaiV/ruoyi-vue-pro/issues/1332
        // 与刷新共享父凭据行锁；等候中的刷新在撤销提交后不能再创建同族会话。
        oauth2RefreshTokenMapper.selectByRefreshTokenForUpdate(accessTokenDO.getRefreshToken());
        removeAccessTokenListByRefreshToken(accessTokenDO.getRefreshToken(), accessTokenDO);
        // 删除刷新令牌
        oauth2RefreshTokenMapper.deleteByRefreshToken(accessTokenDO.getRefreshToken());
        oauth2AccessTokenRedisDAO.delete(accessTokenDO.getRefreshToken());
        return accessTokenDO;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void removeAccessToken(Long userId, Integer userType) {
        revokeUserCredentials(List.of(userId), userType);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public void removeAdminUserTokens(Collection<Long> userIds) {
        revokeUserCredentials(userIds, UserTypeEnum.ADMIN.getValue());
    }

    private void revokeUserCredentials(Collection<Long> userIds, Integer userType) {
        if (CollUtil.isEmpty(userIds)) {
            return;
        }
        // Disabled-tenant mode is the persisted tenant 0, never "all tenants".
        Long currentTenant = TenantContextHolder.getTenantId();
        long tenant = currentTenant == null ? 0L : currentTenant;
        Set<String> tokens = new HashSet<>();
        for (List<Long> batchIds : CollUtil.split(new LinkedHashSet<>(userIds), REMOVE_ADMIN_USER_TOKENS_BATCH_SIZE)) {
            // 1.1 分别查询凭证，覆盖没有关联访问令牌的刷新令牌
            List<OAuth2CodeDO> codes = oauth2CodeMapper.selectListByUserIdsAndUserType(batchIds, userType, tenant);
            List<OAuth2RefreshTokenDO> refreshTokens = oauth2RefreshTokenMapper.selectListByUserIdsAndUserType(batchIds, userType, tenant);
            List<OAuth2AccessTokenDO> accessTokens = oauth2AccessTokenMapper.selectListByUserIdsAndUserType(batchIds, userType, tenant);
            // 1.2 按查到的主键删除，避免无索引的用户条件扩大写锁范围
            CollUtil.split(convertList(codes, OAuth2CodeDO::getId), REMOVE_ADMIN_USER_TOKENS_BATCH_SIZE)
                    .forEach(oauth2CodeMapper::deleteByIds);
            deleteAccessTokens(accessTokens);
            CollUtil.split(convertList(refreshTokens, OAuth2RefreshTokenDO::getId), REMOVE_ADMIN_USER_TOKENS_BATCH_SIZE)
                    .forEach(oauth2RefreshTokenMapper::deleteByIds);
            // 1.3 收集对应的 Redis key。刷新令牌也可能作为访问令牌被缓存
            tokens.addAll(convertSet(accessTokens, OAuth2AccessTokenDO::getAccessToken));
            tokens.addAll(convertSet(accessTokens, OAuth2AccessTokenDO::getRefreshToken));
            tokens.addAll(convertSet(refreshTokens, OAuth2RefreshTokenDO::getRefreshToken));
        }
        if (CollUtil.isEmpty(tokens)) {
            return;
        }

        // 2. 提交后清理 Redis，回滚时保留原会话缓存
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {

            @Override
            public void afterCompletion(int status) {
                // 即使其他提交回调失败，也要清理令牌缓存
                if (status != STATUS_COMMITTED) {
                    return;
                }
                try {
                    oauth2AccessTokenRedisDAO.deleteList(tokens);
                } catch (RuntimeException ex) {
                    log.warn("[removeAdminUserTokens][清理 {} 个账号的令牌缓存失败，重试一次]", userIds.size(), ex);
                    try {
                        oauth2AccessTokenRedisDAO.deleteList(tokens);
                    } catch (RuntimeException retryEx) {
                        log.error("[removeAdminUserTokens][账号变更已提交，清理 {} 个账号的令牌缓存失败]", userIds.size(), retryEx);
                        // DONE @AI：也没必要抛出吧？打好 error log 就好；额
                    }
                }
            }

        });
    }

    @Override
    public PageResult<OAuth2AccessTokenDO> getAccessTokenPage(OAuth2AccessTokenPageReqVO reqVO, Long tenantId) {
        return oauth2AccessTokenMapper.selectPage(reqVO, tenantId);
    }

    private OAuth2AccessTokenDO createOAuth2AccessToken(OAuth2RefreshTokenDO refreshTokenDO, OAuth2ClientDO clientDO) {
        OAuth2AccessTokenDO accessTokenDO = new OAuth2AccessTokenDO().setAccessToken(generateAccessToken())
                .setUserId(refreshTokenDO.getUserId()).setUserType(refreshTokenDO.getUserType())
                .setUserInfo(buildUserInfo(refreshTokenDO.getUserId(), refreshTokenDO.getUserType()))
                .setClientId(clientDO.getClientId()).setScopes(refreshTokenDO.getScopes())
                .setRefreshToken(refreshTokenDO.getRefreshToken())
                .setExpiresTime(LocalDateTime.now().plusSeconds(clientDO.getAccessTokenValiditySeconds()));
        // 优先从 refreshToken 获取租户编号，避免 ThreadLocal 被污染时导致 tenantId 为 null
        // 可能关联的 issue：https://t.zsxq.com/JIi5G
        Long tenantId = refreshTokenDO.getTenantId();
        if (tenantId == null) {
            tenantId = TenantContextHolder.getTenantId();
        }
        accessTokenDO.setTenantId(tenantId);
        oauth2AccessTokenMapper.insert(accessTokenDO);
        return accessTokenDO;
    }

    private OAuth2RefreshTokenDO createOAuth2RefreshToken(Long userId, Integer userType, OAuth2ClientDO clientDO, List<String> scopes) {
        OAuth2RefreshTokenDO refreshToken = new OAuth2RefreshTokenDO().setRefreshToken(generateRefreshToken())
                .setUserId(userId).setUserType(userType)
                .setClientId(clientDO.getClientId()).setScopes(scopes)
                .setExpiresTime(LocalDateTime.now().plusSeconds(clientDO.getRefreshTokenValiditySeconds()));
        oauth2RefreshTokenMapper.insert(refreshToken);
        return refreshToken;
    }

    /**
     * 删除刷新令牌下的所有访问令牌
     *
     * @param refreshToken 刷新令牌
     * @param accessTokenDO 登出时提供的访问令牌
     */
    private void removeAccessTokenListByRefreshToken(String refreshToken, OAuth2AccessTokenDO accessTokenDO) {
        List<OAuth2AccessTokenDO> accessTokenDOs = new ArrayList<>(oauth2AccessTokenMapper.selectListByRefreshToken(refreshToken));
        if (accessTokenDO != null && accessTokenDOs.stream().noneMatch(token -> token.getId().equals(accessTokenDO.getId()))) {
            accessTokenDOs.add(accessTokenDO);
        }
        if (CollUtil.isEmpty(accessTokenDOs)) {
            return;
        }
        deleteAccessTokens(accessTokenDOs);
        oauth2AccessTokenRedisDAO.deleteList(convertSet(accessTokenDOs, OAuth2AccessTokenDO::getAccessToken));
    }

    private void deleteAccessTokens(List<OAuth2AccessTokenDO> accessTokens) {
        // 撤权、登出和过期刷新都先按主键顺序删除访问令牌，再删除刷新令牌
        accessTokens.stream().map(OAuth2AccessTokenDO::getId).sorted().forEach(oauth2AccessTokenMapper::deleteById);
    }

    /**
     * 加载用户信息，方便 {@link cn.iocoder.yudao.framework.security.core.LoginUser} 获取到昵称、部门等信息
     *
     * @param userId 用户编号
     * @param userType 用户类型
     * @return 用户信息
     */
    private Map<String, String> buildUserInfo(Long userId, Integer userType) {
        if (userId == null || userId <= 0) {
            return Collections.emptyMap();
        }
        if (userType.equals(UserTypeEnum.ADMIN.getValue())) {
            AdminUserDO user = adminUserService.getUser(userId);
            return MapUtil.builder(LoginUser.INFO_KEY_NICKNAME, user.getNickname())
                    .put(LoginUser.INFO_KEY_DEPT_ID, StrUtil.toStringOrNull(user.getDeptId())).build();
        } else if (userType.equals(UserTypeEnum.MEMBER.getValue())) {
            // 注意：目前 Member 暂时不读取，可以按需实现
            return Collections.emptyMap();
        }
        throw new IllegalArgumentException("未知用户类型：" + userType);
    }

    private static String generateAccessToken() {
        return IdUtil.fastSimpleUUID();
    }

    private static String generateRefreshToken() {
        return IdUtil.fastSimpleUUID();
    }

    @Override
    public Integer cleanRefreshToken(Integer exceedDay, Integer deleteLimit) {
        int count = 0;
        LocalDateTime expireDate = LocalDateTime.now().minusDays(exceedDay);
        // 循环删除，直到没有满足条件的数据
        for (int i = 0; i < Short.MAX_VALUE; i++) {
            int deleteCount = oauth2RefreshTokenMapper.deleteByExpiresTimeLt(expireDate, deleteLimit);
            count += deleteCount;
            // 达到删除预期条数，说明到底了
            if (deleteCount < deleteLimit) {
                break;
            }
        }
        return count;
    }

    @Override
    public Integer cleanAccessToken(Integer exceedDay, Integer deleteLimit) {
        int count = 0;
        LocalDateTime expireDate = LocalDateTime.now().minusDays(exceedDay);
        // 循环删除，直到没有满足条件的数据
        for (int i = 0; i < Short.MAX_VALUE; i++) {
            int deleteCount = oauth2AccessTokenMapper.deleteByExpiresTimeLt(expireDate, deleteLimit);
            count += deleteCount;
            // 达到删除预期条数，说明到底了
            if (deleteCount < deleteLimit) {
                break;
            }
        }
        return count;
    }
}
