package cn.iocoder.yudao.module.product.service.source;

import cn.hutool.core.util.StrUtil;
import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.framework.common.util.json.JsonUtils;
import cn.iocoder.yudao.module.product.controller.admin.source.vo.ProductSourceTaskPageReqVO;
import cn.iocoder.yudao.module.product.controller.admin.spu.vo.ProductSpuImportRespVO;
import cn.iocoder.yudao.module.product.dal.dataobject.source.ProductSourcePlatformDO;
import cn.iocoder.yudao.module.product.dal.dataobject.source.ProductSourceTaskDO;
import cn.iocoder.yudao.module.product.dal.mysql.source.ProductSourceTaskMapper;
import cn.iocoder.yudao.module.product.framework.source.ProductSourceFetcherFactory;
import cn.iocoder.yudao.module.product.framework.source.model.ProductSourceNormalizedProduct;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.module.product.dal.dataobject.source.ProductSourceTaskDO.Status.*;
import static cn.iocoder.yudao.module.product.enums.ErrorCodeConstants.*;

@Service
@RequiredArgsConstructor
public class ProductSourceTaskService {

    private final ProductSourceTaskMapper tasks;
    private final ProductSourcePlatformService platforms;
    private final ProductSourceFetcherFactory fetchers;
    private final ProductSourceImportService importer;

    @Transactional(rollbackFor = Exception.class)
    public List<Long> create(Long platformId, List<String> sources) {
        ProductSourcePlatformDO platform = platforms.validatePlatformEnabled(platformId);
        String batch = UUID.randomUUID().toString().replace("-", "");
        List<Long> ids = new ArrayList<>();
        for (String source : sources.stream().map(String::strip).distinct().toList()) {
            ProductSourceTaskDO task = new ProductSourceTaskDO();
            task.setBatchNo(batch);
            task.setPlatformId(platformId);
            task.setPlatformCode(platform.getPlatformCode());
            task.setSource(source);
            task.setStatus(PENDING);
            task.setAttempts(0);
            tasks.insert(task);
            ids.add(task.getId());
        }
        return ids;
    }

    public PageResult<ProductSourceTaskDO> page(ProductSourceTaskPageReqVO query) {
        return tasks.selectTasks(query);
    }

    public boolean run(Long id) {
        ProductSourceTaskDO task = requireTask(id);
        ProductSourcePlatformDO platform = requirePlatform(task);
        LocalDateTime now = LocalDateTime.now();
        if (!task.canRun(now) || !tasks.claim(task, now)) {
            throw exception(SOURCE_TASK_INVALID);
        }

        ProductSourceNormalizedProduct product;
        String snapshot;
        try {
            product = fetchers.getFetcher(platform).fetch(platform, task.getSource());
            if (product == null || StrUtil.isBlank(product.getName())) {
                return fail(task, "未识别到商品名称，请检查字段映射");
            }
            product.setRawSummary(null);
            snapshot = JsonUtils.toJsonString(product);
            if (snapshot.getBytes(StandardCharsets.UTF_8).length > 2 * 1024 * 1024) {
                return fail(task, "商品快照超过 2 MB，请精简商品详情");
            }
        } catch (ServiceException ex) {
            if (SOURCE_URL_INVALID.getCode().equals(ex.getCode())) {
                return fail(task, "请检查商品链接或编号");
            }
            if (SOURCE_API_PAYLOAD_INVALID.getCode().equals(ex.getCode())) {
                return fail(task, "请检查返回格式和字段映射");
            }
            return fail(task, "采集失败，请检查平台授权和连接");
        } catch (RuntimeException ex) {
            return fail(task, "采集异常，请检查配置后重试");
        }
        if (!tasks.finish(task, snapshot, StrUtil.subPre(product.getName(), 512),
                product.getSkus() == null ? 0 : product.getSkus().size(), null)) {
            throw exception(SOURCE_TASK_INVALID);
        }
        return true;
    }

    private boolean fail(ProductSourceTaskDO task, String reason) {
        if (!tasks.finish(task, null, null, null, reason)) {
            throw exception(SOURCE_TASK_INVALID);
        }
        return false;
    }

    @Transactional(rollbackFor = Exception.class)
    public ProductSpuImportRespVO preview(Long id) {
        ProductSourceTaskDO task = requireTask(id);
        if (task.getStatus() != READY || StrUtil.isBlank(task.getSnapshot())) {
            throw exception(SOURCE_TASK_INVALID);
        }
        return importer.buildPreview(requirePlatform(task),
                JsonUtils.parseObject(task.getSnapshot(), ProductSourceNormalizedProduct.class), false);
    }

    private ProductSourceTaskDO requireTask(Long id) {
        ProductSourceTaskDO task = tasks.selectById(id);
        if (task == null) {
            throw exception(SOURCE_TASK_INVALID);
        }
        return task;
    }

    private ProductSourcePlatformDO requirePlatform(ProductSourceTaskDO task) {
        ProductSourcePlatformDO platform = platforms.validatePlatformEnabled(task.getPlatformId());
        if (!task.getPlatformCode().equals(platform.getPlatformCode())) {
            throw exception(SOURCE_TASK_PLATFORM_CHANGED);
        }
        return platform;
    }
}
