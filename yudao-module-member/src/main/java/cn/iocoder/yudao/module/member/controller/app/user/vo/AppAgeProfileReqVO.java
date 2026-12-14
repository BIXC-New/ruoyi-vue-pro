package cn.iocoder.yudao.module.member.controller.app.user.vo;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.io.IOException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;

@Data
public class AppAgeProfileReqVO {

    @Schema(description = "出生日期 yyyy-MM-dd")
    @NotNull
    @JsonDeserialize(using = BirthdayReader.class)
    private LocalDate birthday;

    @Schema(description = "0 不愿透露，1 男，2 女")
    @NotNull
    @Min(0)
    @Max(2)
    @JsonDeserialize(using = SexReader.class)
    private Integer sex;

    // 不接受全局时间戳、数组、无效日历日期或 yyyy-MM-dd 以外的写法。
    public static class BirthdayReader extends JsonDeserializer<LocalDate> {
        @Override
        public LocalDate deserialize(JsonParser parser, DeserializationContext context) throws IOException {
            if (parser.hasToken(JsonToken.VALUE_STRING) && parser.getText().matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) {
                try {
                    return LocalDate.parse(parser.getText());
                } catch (DateTimeParseException ignored) {
                    // 不在异常中包含原始个人资料。
                }
            }
            throw JsonMappingException.from(parser, "出生日期格式应为 yyyy-MM-dd");
        }
    }

    public static class SexReader extends JsonDeserializer<Integer> {
        @Override
        public Integer deserialize(JsonParser parser, DeserializationContext context) throws IOException {
            if (!parser.hasToken(JsonToken.VALUE_NUMBER_INT)) {
                throw JsonMappingException.from(parser, "性别应为整数");
            }
            return parser.getIntValue();
        }
    }
}
