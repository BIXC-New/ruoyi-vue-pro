package cn.iocoder.yudao.module.product.dal.mysql.source;

import cn.iocoder.yudao.framework.test.core.ut.BaseDbUnitTest;
import cn.iocoder.yudao.module.product.controller.admin.source.vo.ProductSourceTaskPageReqVO;
import cn.iocoder.yudao.module.product.dal.dataobject.source.ProductSourceTaskDO;
import jakarta.annotation.Resource;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

import static cn.iocoder.yudao.module.product.dal.dataobject.source.ProductSourceTaskDO.Status.*;
import static org.junit.jupiter.api.Assertions.*;

@Transactional
class ProductSourceTaskMapperTest extends BaseDbUnitTest {
    @Resource
    private ProductSourceTaskMapper tasks;

    @Test
    void staleWorkerCannotOverwriteReclaimedTaskAndListExcludesSnapshot() {
        ProductSourceTaskDO task = new ProductSourceTaskDO();
        task.setSource("example");
        task.setPlatformId(11L);
        task.setPlatformCode("generic");
        task.setBatchNo("batch");
        task.setAttempts(0);
        task.setStatus(PENDING);
        tasks.insert(task);

        LocalDateTime now = LocalDateTime.now();
        assertTrue(tasks.claim(task, now.minusMinutes(6)));
        assertFalse(tasks.claim(task, now));
        ProductSourceTaskDO expired = tasks.selectById(task.getId());
        assertTrue(expired.canRun(now));
        assertTrue(tasks.claim(expired, now));
        assertFalse(tasks.finish(task, "old", "old", 0, null));
        assertTrue(tasks.finish(expired, "new", "new", 1, null));
        assertEquals("new", tasks.selectById(task.getId()).getSnapshot());

        ProductSourceTaskPageReqVO query = new ProductSourceTaskPageReqVO();
        query.setPlatformId(11L);
        query.setStatus(READY);
        query.setBatchNo("batch");
        ProductSourceTaskDO row = tasks.selectTasks(query).getList().get(0);
        assertNull(row.getSnapshot());
        assertEquals(2, row.getAttempts());
        query.setPlatformId(12L);
        assertEquals(0L, tasks.selectTasks(query).getTotal());
    }
}
