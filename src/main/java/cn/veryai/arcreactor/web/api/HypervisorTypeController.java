package cn.veryai.arcreactor.web.api;

import cn.veryai.arcreactor.entity.HypervisorTypeEntity;
import cn.veryai.arcreactor.service.HypervisorTypeService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "宿主机类型", description = "查询宿主机类型及其硬件和价格配置。")
@RestController
@RequestMapping("/api/v1/hypervisor-types")
@RequiredArgsConstructor
public class HypervisorTypeController {
    private final HypervisorTypeService service;

    @Operation(
        summary = "查询宿主机类型列表",
        description = "查询宿主机类型列表，按配置的排序值、名称和 ID 排序。")
    @GetMapping
    public List<HypervisorTypeEntity> list() {
        return service.list();
    }

    @Operation(
        summary = "查询宿主机类型详情",
        description = "查询指定宿主机类型的硬件规格和价格配置。")
    @GetMapping("/{id}")
    public HypervisorTypeEntity get(@PathVariable("id") String id) {
        return service.get(id);
    }
}
