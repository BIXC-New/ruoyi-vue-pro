package cn.iocoder.yudao.module.trade.controller.admin.delivery.vo.auto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.ToString;

import java.math.BigDecimal;
import java.util.List;

@Data
@ToString(exclude = {"apiKey", "apiSecret", "customer", "senderMobile", "senderAddress"})
public class DeliveryAutoConfigReqVO {

    @NotBlank
    @Pattern(regexp = "[a-zA-Z0-9_-]{1,32}")
    private String provider;

    @NotNull
    private Boolean enabled;

    @NotNull
    @Min(0)
    @Max(9999)
    private Integer priority;

    @NotBlank
    @Size(max = 50)
    private String senderName;

    @NotBlank
    @Size(max = 32)
    private String senderMobile;

    @NotBlank
    @Size(max = 100)
    private String senderAddress;

    @NotBlank
    @Size(max = 150)
    @Pattern(regexp = "https://[^?#\\s]+[^/?#\\s]")
    private String callbackUrl;

    @NotNull
    @Positive
    private Long notifyUserId;

    @DecimalMin("0.001")
    @DecimalMax("999.999")
    @Digits(integer = 3, fraction = 3)
    private BigDecimal fallbackWeight;

    @NotEmpty
    @Size(max = 15)
    private List<@NotNull @Positive Long> expressIds;

    private String apiKey;
    private String apiSecret;
    private String customer;

}
