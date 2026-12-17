package cn.iocoder.yudao.module.infra.framework.quota;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@ConfigurationProperties("yudao.paid-media")
@Data
public class MediaQuotaProperties implements PaidQuotaSource {
    private int uploadMib = 2048;
    private int presignMinute = 600;
    private int qrDay = 2000;

    @Override
    public List<Rule> quotaRules() {
        return List.of(new Rule("upload", "会员上传", "MiB/24小时", uploadMib),
                new Rule("presign", "管理端预签名", "次/分钟", presignMinute),
                new Rule("qr", "小程序码", qrDay));
    }
}
