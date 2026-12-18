package cn.veryai.arcreactor.web.api;

import cn.veryai.arcreactor.service.CouponService;
import cn.veryai.arcreactor.vo.TrialVoucherView;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.CurrentSecurityContext;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "体验券管理", description = "查询当前用户的 GPU 体验券。")
@RestController
@RequestMapping("/api/v1/trial-vouchers")
@RequiredArgsConstructor
public class TrialVoucherController {
    private final CouponService service;

    @Operation(
        summary = "查询体验券列表",
        description = "查询当前用户的体验券。available=true 仅返回当前可用的券，false 返回包括未生效在内的不可用券，省略则返回全部状态。"
                + "指定 flavorId 时，仅返回适用该规格 GPU 类型且券面 GPU 小时数不低于 GPU 数量的券。通用券也需满足卡时要求。")
    @GetMapping
    public List<TrialVoucherView> list(
            @CurrentSecurityContext(expression = "authentication.name") String userId,
            @RequestParam(name = "available", required = false) Boolean available,
            @RequestParam(name = "flavorId", required = false) String flavorId) {
        return service.list(userId, available, flavorId);
    }

    @Operation(
        summary = "查询体验券详情",
        description = "查询当前用户指定体验券的配置、有效期和使用状态。")
    @GetMapping("/{id}")
    public TrialVoucherView get(
            @CurrentSecurityContext(expression = "authentication.name") String userId,
            @PathVariable("id") String id) {
        return service.get(userId, id);
    }
}
