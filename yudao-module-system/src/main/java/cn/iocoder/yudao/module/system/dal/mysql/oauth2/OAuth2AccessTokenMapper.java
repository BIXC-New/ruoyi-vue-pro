package cn.iocoder.yudao.module.system.dal.mysql.oauth2;

import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.framework.mybatis.core.mapper.BaseMapperX;
import cn.iocoder.yudao.framework.mybatis.core.query.LambdaQueryWrapperX;
import cn.iocoder.yudao.framework.tenant.core.aop.TenantIgnore;
import cn.iocoder.yudao.module.system.controller.admin.oauth2.vo.token.OAuth2AccessTokenPageReqVO;
import cn.iocoder.yudao.module.system.dal.dataobject.oauth2.OAuth2AccessTokenDO;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

@Mapper
public interface OAuth2AccessTokenMapper extends BaseMapperX<OAuth2AccessTokenDO> {

    @TenantIgnore // 获取 token 的时候，需要忽略租户编号。原因是：一些场景下，可能不会传递 tenant-id 请求头，例如说文件上传、积木报表等等
    default OAuth2AccessTokenDO selectByAccessToken(String accessToken) {
        return selectOne(OAuth2AccessTokenDO::getAccessToken, accessToken);
    }

    @TenantIgnore
    default OAuth2AccessTokenDO selectLiveSession(Long id, Long tenant, Long user, Integer type) {
        var q = new LambdaQueryWrapperX<OAuth2AccessTokenDO>();
        q.select(OAuth2AccessTokenDO::getId, OAuth2AccessTokenDO::getTenantId, OAuth2AccessTokenDO::getUserId,
                        OAuth2AccessTokenDO::getUserType, OAuth2AccessTokenDO::getScopes,
                        OAuth2AccessTokenDO::getUserInfo, OAuth2AccessTokenDO::getExpiresTime)
                .eq(OAuth2AccessTokenDO::getId, id).eq(OAuth2AccessTokenDO::getUserId, user)
                .eq(OAuth2AccessTokenDO::getUserType, type).gt(OAuth2AccessTokenDO::getExpiresTime, LocalDateTime.now());
        q.eq(OAuth2AccessTokenDO::getTenantId, tenant == null ? 0L : tenant);
        return selectOne(q);
    }

    default List<OAuth2AccessTokenDO> selectListByRefreshToken(String refreshToken) {
        return selectList(new LambdaQueryWrapperX<OAuth2AccessTokenDO>()
                .eq(OAuth2AccessTokenDO::getRefreshToken, refreshToken)
                .orderByAsc(OAuth2AccessTokenDO::getId).last("FOR UPDATE"));
    }

    default PageResult<OAuth2AccessTokenDO> selectPage(OAuth2AccessTokenPageReqVO reqVO, Long tenantId) {
        var scope = new LambdaQueryWrapperX<OAuth2AccessTokenDO>();
        scope.eq(OAuth2AccessTokenDO::getTenantId, tenantId == null ? 0L : tenantId);
        return selectPage(reqVO, scope
                .eqIfPresent(OAuth2AccessTokenDO::getUserId, reqVO.getUserId())
                .eqIfPresent(OAuth2AccessTokenDO::getUserType, reqVO.getUserType())
                .likeIfPresent(OAuth2AccessTokenDO::getClientId, reqVO.getClientId())
                .gt(OAuth2AccessTokenDO::getExpiresTime, LocalDateTime.now())
                .orderByDesc(OAuth2AccessTokenDO::getId)
                .select(OAuth2AccessTokenDO::getId, OAuth2AccessTokenDO::getUserId, OAuth2AccessTokenDO::getUserType,
                        OAuth2AccessTokenDO::getClientId, OAuth2AccessTokenDO::getCreateTime, OAuth2AccessTokenDO::getExpiresTime));
    }

    default List<OAuth2AccessTokenDO> selectListByUserIdAndUserType(Long userId, Integer userType) {
        return selectList(OAuth2AccessTokenDO::getUserId, userId,
                OAuth2AccessTokenDO::getUserType, userType);
    }

    default List<OAuth2AccessTokenDO> selectListByUserIdsAndUserType(Collection<Long> userIds, Integer userType, long tenant) {
        return selectList(new LambdaQueryWrapperX<OAuth2AccessTokenDO>()
                .select(OAuth2AccessTokenDO::getId, OAuth2AccessTokenDO::getAccessToken, OAuth2AccessTokenDO::getRefreshToken)
                .eq(OAuth2AccessTokenDO::getTenantId, tenant)
                .in(OAuth2AccessTokenDO::getUserId, userIds)
                .eq(OAuth2AccessTokenDO::getUserType, userType).orderByAsc(OAuth2AccessTokenDO::getId).last("FOR UPDATE"));
    }

    /**
     * 物理删除指定过期时间之前的访问令牌
     *
     * @param expiresTime 最大时间
     * @param limit       删除条数，防止一次删除太多
     * @return 删除条数
     */
    @Delete("${@cn.iocoder.yudao.framework.mybatis.core.util.SqlDialectUtils@deleteBatchByLessThan('system_oauth2_access_token', 'expires_time', 'expiresTime', 'limit')}")
    Integer deleteByExpiresTimeLt(@Param("expiresTime") LocalDateTime expiresTime, @Param("limit") Integer limit);

}
