package cn.veryai.arcreactor.web.api;

import cn.veryai.arcreactor.entity.InstanceViewEntity;
import cn.veryai.arcreactor.service.InstanceQueryService;
import cn.veryai.arcreactor.web.params.QueryUserInstancesParam;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.CurrentSecurityContext;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "用户实例查询", description = "查询当前用户的实例列表和实例资源详情。")
@RestController
@RequestMapping("/api/v1/me/instances")
@RequiredArgsConstructor
public class UserInstanceController {
    private final InstanceQueryService instanceQueryService;

    @Operation(
        summary = "查询当前用户实例列表",
        description = "查询当前用户的实例列表，支持按区域和实例阶段筛选。")
    @GetMapping
    public List<InstanceViewEntity> list(
            @CurrentSecurityContext(expression = "authentication.name") String userId,
            @Valid @ModelAttribute QueryUserInstancesParam param) {
        return instanceQueryService.list(userId, param.getRegionId(), param.getPhase());
    }

    @Operation(
        summary = "查询当前用户实例详情",
        description = "查询当前用户指定实例的资源配置、连接信息和生命周期状态。")
    @GetMapping("/{instanceId}")
    public InstanceViewEntity get(
            @CurrentSecurityContext(expression = "authentication.name") String userId,
            @PathVariable("instanceId") String instanceId) {
        return instanceQueryService.get(userId, instanceId);
    }
}
