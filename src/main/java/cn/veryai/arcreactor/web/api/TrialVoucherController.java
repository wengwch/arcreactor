package cn.veryai.arcreactor.web.api;

import cn.veryai.arcreactor.entity.TrialVoucherEntity;
import cn.veryai.arcreactor.service.TrialVoucherService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.CurrentSecurityContext;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "体验券管理", description = "查询当前用户的 GPU 体验券。")
@RestController
@RequestMapping("/api/v1/trial-vouchers")
@RequiredArgsConstructor
public class TrialVoucherController {
    private final TrialVoucherService service;

    @Operation(
        summary = "查询体验券列表",
        description = "查询当前用户的体验券列表及可用、锁定、已使用等状态。")
    @GetMapping
    public List<TrialVoucherEntity> list(
            @CurrentSecurityContext(expression = "authentication.name") String userId) {
        return service.list(userId);
    }

    @Operation(
        summary = "查询体验券详情",
        description = "查询当前用户指定体验券的配置、有效期和使用状态。")
    @GetMapping("/{id}")
    public TrialVoucherEntity get(
            @CurrentSecurityContext(expression = "authentication.name") String userId,
            @PathVariable("id") String id) {
        return service.get(userId, id);
    }
}
