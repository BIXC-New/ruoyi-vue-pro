package cn.iocoder.yudao.module.infra.dal.mysql.file;

import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.framework.mybatis.core.mapper.BaseMapperX;
import cn.iocoder.yudao.framework.mybatis.core.query.LambdaQueryWrapperX;
import cn.iocoder.yudao.module.infra.controller.admin.file.vo.file.FilePageReqVO;
import cn.iocoder.yudao.module.infra.dal.dataobject.file.FileDO;
import org.apache.ibatis.annotations.Mapper;

/**
 * 文件操作 Mapper
 *
 * @author 芋道源码
 */
@Mapper
public interface FileMapper extends BaseMapperX<FileDO> {
    default java.util.List<FileDO> selectListByUrls(long tenantId, java.util.Collection<String> urls) {
        return selectList(new LambdaQueryWrapperX<FileDO>().eq(FileDO::getOwnerTenantId, tenantId).in(FileDO::getUrl, urls).orderByDesc(FileDO::getId));
    }


    default PageResult<FileDO> selectPage(long tenantId, FilePageReqVO reqVO) {
        return selectPage(reqVO, new LambdaQueryWrapperX<FileDO>()
                .eq(FileDO::getOwnerTenantId, tenantId)
                .likeIfPresent(FileDO::getPath, reqVO.getPath())
                .likeIfPresent(FileDO::getType, reqVO.getType())
                .betweenIfPresent(FileDO::getCreateTime, reqVO.getCreateTime())
                .orderByDesc(FileDO::getId));
    }

    default FileDO selectOwned(long tenantId, Long id) {
        return selectOne(new LambdaQueryWrapperX<FileDO>().eq(FileDO::getOwnerTenantId, tenantId).eq(FileDO::getId, id));
    }

    default java.util.List<FileDO> selectOwned(long tenantId, java.util.Set<Long> ids) {
        return selectList(new LambdaQueryWrapperX<FileDO>().eq(FileDO::getOwnerTenantId, tenantId).in(FileDO::getId, ids));
    }

    default int deleteOwned(long tenantId, Long id) {
        return delete(new LambdaQueryWrapperX<FileDO>().eq(FileDO::getOwnerTenantId, tenantId).eq(FileDO::getId, id));
    }

    /** 仅用于已经通过公开存储下载检查后的输出文件名，不用于文件管理。 */
    default FileDO selectLatestByConfigIdAndPath(Long configId, String path) {
        return selectLastOne(new LambdaQueryWrapperX<FileDO>()
                .eq(FileDO::getConfigId, configId)
                .eq(FileDO::getPath, path)
                .orderByAsc(FileDO::getId));
    }

}
