package cn.veryai.arcreactor.web.api;

import cn.veryai.arcreactor.entity.CpuTypeEntity;
import cn.veryai.arcreactor.entity.GpuTypeEntity;
import cn.veryai.arcreactor.entity.HypervisorHostEntity;
import cn.veryai.arcreactor.entity.HypervisorTypeEntity;
import cn.veryai.arcreactor.enums.HypervisorStatus;
import cn.veryai.arcreactor.service.CpuTypeService;
import cn.veryai.arcreactor.service.GpuTypeService;
import cn.veryai.arcreactor.service.HypervisorHostService;
import cn.veryai.arcreactor.service.HypervisorTypeService;
import cn.veryai.arcreactor.vo.HypervisorTypeView;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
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
    private final HypervisorHostService hostService;
    private final CpuTypeService cpuTypeService;
    private final GpuTypeService gpuTypeService;

    @Operation(
        summary = "查询宿主机类型列表",
        description = "查询已启用的宿主机类型，包含 CPU 和 GPU 类型详情，按 orderIdx 升序排列。")
    @GetMapping
    public List<HypervisorTypeView> list() {
        Map<String, Integer> availableGpuByType = maxAvailableGpuByType();
        return service.list().stream()
                .filter(HypervisorTypeEntity::isEnabled)
                .sorted(Comparator.comparingInt(HypervisorTypeEntity::getOrderIdx))
                .map(type -> toView(type, availableGpuByType.getOrDefault(type.getId(), 0)))
                .toList();
    }

    @Operation(
        summary = "查询宿主机类型详情",
        description = "查询指定宿主机类型的 CPU、GPU 类型详情、硬件规格和价格配置。")
    @GetMapping("/{id}")
    public HypervisorTypeView get(@PathVariable("id") String id) {
        HypervisorTypeEntity type = service.get(id);
        return toView(type, maxAvailableGpuByType().getOrDefault(type.getId(), 0));
    }

    private Map<String, Integer> maxAvailableGpuByType() {
        return hostService.listGpuAvailability().stream()
                .filter(host -> host.getHypervisorStatus() == HypervisorStatus.ACTIVE)
                .filter(host -> host.getHypervisorType() != null && host.getAvailableGpu() > 0)
                .collect(Collectors.toMap(HypervisorHostEntity::getHypervisorType,
                        HypervisorHostEntity::getAvailableGpu, Integer::max));
    }

    private HypervisorTypeView toView(HypervisorTypeEntity type, int availableGpu) {
        CpuTypeEntity cpu = type.getCpuTypeId() == null ? null : cpuTypeService.findById(type.getCpuTypeId());
        GpuTypeEntity gpu = type.getGpuTypeId() == null ? null : gpuTypeService.findById(type.getGpuTypeId());
        return HypervisorTypeView.from(type, cpu, gpu, availableGpu);
    }
}
