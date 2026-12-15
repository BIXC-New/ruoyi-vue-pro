package cn.iocoder.yudao.module.trade.controller.app.cart;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.module.trade.controller.app.base.TradeAppProductLocalizer;
import cn.iocoder.yudao.module.trade.controller.app.cart.vo.*;
import cn.iocoder.yudao.module.trade.service.cart.CartService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.List;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;
import static cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils.getLoginUserId;

@Tag(name = "用户 App - 购物车", description = "供商城买家使用，涵盖购物车相关接口。涉及个人记录的操作按当前账户范围处理。")
@RestController
@RequestMapping("/trade/cart")
@RequiredArgsConstructor
@Validated
@Slf4j
public class AppCartController {

    @Resource
    private CartService cartService;
    @Resource
    private TradeAppProductLocalizer productLocalizer;

    @PostMapping("/add")
    @Operation(summary = "添加购物车商品", description = "添加购物车商品。按请求参数和购物车的当前业务规则处理。")
    public CommonResult<Long> addCart(@Valid @RequestBody AppCartAddReqVO addCountReqVO) {
        return success(cartService.addCart(getLoginUserId(), addCountReqVO));
    }

    @PutMapping("/update-count")
    @Operation(summary = "更新购物车商品数量", description = "对指定购物车应用请求中的变更，服务端校验对象及当前状态。")
    public CommonResult<Boolean> updateCartCount(@Valid @RequestBody AppCartUpdateCountReqVO updateReqVO) {
        cartService.updateCartCount(getLoginUserId(), updateReqVO);
        return success(true);
    }

    @PutMapping("/update-selected")
    @Operation(summary = "更新购物车商品选中", description = "对指定购物车应用请求中的变更，服务端校验对象及当前状态。")
    public CommonResult<Boolean> updateCartSelected(@Valid @RequestBody AppCartUpdateSelectedReqVO updateReqVO) {
        cartService.updateCartSelected(getLoginUserId(), updateReqVO);
        return success(true);
    }

    @PutMapping("/reset")
    @Operation(summary = "重置购物车商品", description = "重置购物车商品。按请求参数和购物车的当前业务规则处理。")
    public CommonResult<Boolean> resetCart(@Valid @RequestBody AppCartResetReqVO updateReqVO) {
        cartService.resetCart(getLoginUserId(), updateReqVO);
        return success(true);
    }

    @DeleteMapping("/delete")
    @Operation(summary = "删除购物车商品", description = "删除指定购物车；是否可操作由服务端校验。")
    @Parameter(name = "ids", description = "购物车商品编号", required = true, example = "1024,2048")
    public CommonResult<Boolean> deleteCart(@RequestParam("ids") List<Long> ids) {
        cartService.deleteCart(getLoginUserId(), ids);
        return success(true);
    }

    @GetMapping("get-count")
    @Operation(summary = "查询用户在购物车中的商品数量", description = "查询用户在购物车中的商品数量。按请求参数和购物车的当前业务规则处理。")
    public CommonResult<Integer> getCartCount() {
        return success(cartService.getCartCount(getLoginUserId()));
    }

    @GetMapping("/list")
    @Operation(summary = "查询用户的购物车列表", description = "查询购物车列表；返回符合请求条件的记录，供相关页面展示或选择。")
    public CommonResult<AppCartListRespVO> getCartList() {
        AppCartListRespVO result = cartService.getCartList(getLoginUserId());
        List<AppCartListRespVO.Cart> carts = new ArrayList<>(result.getValidList());
        carts.addAll(result.getInvalidList());
        productLocalizer.localize(carts, cart -> cart.getSpu() == null ? null : cart.getSpu().getId(),
                cart -> cart.getSpu() == null ? null : cart.getSpu().getName(),
                (cart, name) -> cart.getSpu().setName(name),
                cart -> cart.getSku() == null ? null : cart.getSku().getProperties());
        return success(result);
    }

}
