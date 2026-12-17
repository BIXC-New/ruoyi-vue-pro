package cn.iocoder.yudao.module.member.controller.app.address;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.apilog.core.annotation.ApiAccessLog;
import cn.iocoder.yudao.framework.common.enums.UserTypeEnum;
import cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.member.service.address.AddressSuggestionService;
import jakarta.servlet.http.HttpServletResponse;
import cn.iocoder.yudao.module.member.controller.app.address.vo.AppAddressCreateReqVO;
import cn.iocoder.yudao.module.member.controller.app.address.vo.AppAddressRespVO;
import cn.iocoder.yudao.module.member.controller.app.address.vo.AppAddressUpdateReqVO;
import cn.iocoder.yudao.module.member.convert.address.AddressConvert;
import cn.iocoder.yudao.module.member.dal.dataobject.address.MemberAddressDO;
import cn.iocoder.yudao.module.member.service.address.AddressService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;
import static cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils.getLoginUserId;

@Tag(name = "用户 APP - 用户收件地址", description = "维护本人收件地址及默认地址。")
@RestController
@RequestMapping("/member/address")
@Validated
public class AppAddressController {

    @Resource
    private AddressService addressService;

    @Resource
    private AddressSuggestionService suggestions;

    @GetMapping("/suggestions-enabled")
    @ApiAccessLog(enable = false)
    @Operation(summary = "查询地址地点搜索开关", description = "仅登录会员可用。根据当前租户服务配置决定是否提供地点搜索；不调用地图服务。")
    public CommonResult<Boolean> suggestionsEnabled(HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        return success(isMember() && suggestions.enabled(TenantContextHolder.getTenantId()));
    }

    @PostMapping("/suggestions")
    @ApiAccessLog(enable = false, requestEnable = false, responseEnable = false)
    @Operation(summary = "搜索已选区县内的地点", description = "仅登录会员可用。传入已选区县及地点关键词，不传收件人、电话或详细门牌；返回地点名称和短地址，不保存地址。不可用时返回空列表。")
    public CommonResult<List<AddressSuggestionService.Suggestion>> suggest(
            @RequestBody(required = false) SuggestionQuery query, HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        return success(!isMember() || query == null ? List.of() : suggestions.suggest(
                TenantContextHolder.getTenantId(), getLoginUserId(), query.areaId(), query.keyword()));
    }

    private static boolean isMember() {
        var user = SecurityFrameworkUtils.getLoginUser();
        return user != null && UserTypeEnum.MEMBER.getValue().equals(user.getUserType())
                && !TenantContextHolder.isIgnore() && user.getTenantId() != null
                && user.getTenantId().equals(TenantContextHolder.getTenantId());
    }

    public record SuggestionQuery(Integer areaId, String keyword) {}

    @PostMapping("/create")
    @Operation(summary = "创建用户收件地址", description = "按提交的字段创建记录，返回值与业务字段见响应模型。")
    public CommonResult<Long> createAddress(@Valid @RequestBody AppAddressCreateReqVO createReqVO) {
        return success(addressService.createAddress(getLoginUserId(), createReqVO));
    }

    @PutMapping("/update")
    @Operation(summary = "更新用户收件地址", description = "按请求内容更新对应业务信息，由服务端检查数据有效性。")
    public CommonResult<Boolean> updateAddress(@Valid @RequestBody AppAddressUpdateReqVO updateReqVO) {
        addressService.updateAddress(getLoginUserId(), updateReqVO);
        return success(true);
    }

    @DeleteMapping("/delete")
    @Operation(summary = "删除用户收件地址", description = "处理指定编号的移除请求；服务端检查当前状态及操作范围。")
    @Parameter(name = "id", description = "编号", required = true)
    public CommonResult<Boolean> deleteAddress(@RequestParam("id") Long id) {
        addressService.deleteAddress(getLoginUserId(), id);
        return success(true);
    }

    @GetMapping("/get")
    @Operation(summary = "获得用户收件地址", description = "读取相应记录或配置信息，具体返回字段见响应模型。")
    @Parameter(name = "id", description = "编号", required = true, example = "1024")
    public CommonResult<AppAddressRespVO> getAddress(@RequestParam("id") Long id) {
        MemberAddressDO address = addressService.getAddress(getLoginUserId(), id);
        return success(AddressConvert.INSTANCE.convert(address));
    }

    @GetMapping("/get-default")
    @Operation(summary = "获得默认的用户收件地址", description = "读取相应记录或配置信息，具体返回字段见响应模型。")
    public CommonResult<AppAddressRespVO> getDefaultUserAddress() {
        MemberAddressDO address = addressService.getDefaultUserAddress(getLoginUserId());
        return success(AddressConvert.INSTANCE.convert(address));
    }

    @GetMapping("/list")
    @Operation(summary = "获得用户收件地址列表", description = "返回当前条件可查看的记录列表，供客户端展示或选择。")
    public CommonResult<List<AppAddressRespVO>> getAddressList() {
        List<MemberAddressDO> list = addressService.getAddressList(getLoginUserId());
        return success(AddressConvert.INSTANCE.convertList(list));
    }

}
