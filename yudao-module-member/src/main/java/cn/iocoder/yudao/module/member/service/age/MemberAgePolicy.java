package cn.iocoder.yudao.module.member.service.age;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;

import static cn.iocoder.yudao.framework.common.exception.enums.GlobalErrorCodeConstants.BAD_REQUEST;
import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.module.member.enums.ErrorCodeConstants.*;

@Component
public class MemberAgePolicy {
    public enum Status { REQUIRED, UNDERAGE, VERIFIED }
    public record Result(Status status, int minimumAge) {}

    private final int minimumAge;
    private final Clock clock;

    @Autowired
    public MemberAgePolicy(@Value("${yudao.member.minimum-age:18}") int minimumAge) {
        this(minimumAge, Clock.systemUTC());
    }

    MemberAgePolicy(int minimumAge, Clock clock) {
        if (minimumAge < 18 || minimumAge > 120) {
            throw new IllegalArgumentException("yudao.member.minimum-age 超出范围");
        }
        this.minimumAge = minimumAge;
        this.clock = clock.withZone(ZoneId.of("Asia/Shanghai"));
    }

    public int minimumAge() {
        return minimumAge;
    }

    public Result evaluate(LocalDate birthday) {
        if (birthday == null) {
            return new Result(Status.REQUIRED, minimumAge);
        }
        // 按自然日倒推；闰日出生者在非闰年 3 月 1 日达龄。
        LocalDate cutoff = LocalDate.now(clock).minusYears(minimumAge);
        return new Result(birthday.getYear() < 1000 || birthday.isAfter(cutoff)
                ? Status.UNDERAGE : Status.VERIFIED, minimumAge);
    }

    public void validateOptionalProfile(LocalDate birthday, Integer sex) {
        if (birthday != null && (birthday.getYear() < 1000 || birthday.isAfter(LocalDate.now(clock)))) {
            throw exception(AGE_INVALID);
        }
        if (sex != null && (sex < 0 || sex > 2)) {
            throw exception(BAD_REQUEST);
        }
    }

    public Result validate(LocalDate birthday, Integer sex) {
        if (birthday == null || sex == null) {
            throw exception(BAD_REQUEST);
        }
        validateOptionalProfile(birthday, sex);
        return evaluate(birthday);
    }
}
