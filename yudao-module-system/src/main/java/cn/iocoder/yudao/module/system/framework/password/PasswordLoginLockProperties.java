package cn.iocoder.yudao.module.system.framework.password;

import com.google.common.net.InetAddresses;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Set;

/** 仅约束密码登录。阈值为滚动窗口内的失败次数；达到最高档后继续沿用最高档。 */
@Component
@ConfigurationProperties("yudao.password-login-lock")
@Getter
@Setter
public class PasswordLoginLockProperties {

    private Duration window = Duration.ofMinutes(15);
    private Duration resetAfter = Duration.ofHours(24);
    private int firstThreshold = 5;
    private int repeatThreshold = 3;
    private Duration firstLock = Duration.ofMinutes(30);
    private Duration secondLock = Duration.ofHours(1);
    private Duration maxLock = Duration.ofHours(2);
    private int ipPerMinute = 120;
    private Set<String> trustedProxies = Set.of();

    void validate() {
        if (firstThreshold < 1 || firstThreshold > 100 || repeatThreshold < 1 || repeatThreshold > firstThreshold
                || ipPerMinute < 1 || window.toMillis() < 1 || firstLock.toMillis() < 1
                || secondLock.compareTo(firstLock) < 0 || maxLock.compareTo(secondLock) < 0
                || resetAfter.compareTo(maxLock) <= 0 || resetAfter.compareTo(window) < 0
                || trustedProxies.stream().anyMatch(ip -> !InetAddresses.isInetAddress(ip))) {
            throw new IllegalArgumentException("Invalid yudao.password-login-lock configuration");
        }
    }
}
