package cn.veryai.arcreactor.web.api;

import cn.veryai.arcreactor.entity.CpuTypeEntity;
import cn.veryai.arcreactor.entity.GpuTypeEntity;
import cn.veryai.arcreactor.entity.HypervisorHostEntity;
import cn.veryai.arcreactor.entity.HypervisorTypeEntity;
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
import org.apache.commons.lang3.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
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
        description = "查询已启用的宿主机类型及其 CPU 和 GPU 详情，可按 regionId、gpuVendorCode 和宿主机类型自身的 madeInChina 筛选，按 orderIdx 升序排列。")
    @GetMapping
    public List<HypervisorTypeView> list(
            @RequestParam(value = "gpuVendorCode", required = false) String gpuVendorCode,
            @RequestParam(value = "regionId", required = false) String regionId,
            @RequestParam(value = "madeInChina", required = false) Boolean madeInChina) {
        String vendorCode = StringUtils.stripToNull(gpuVendorCode);
        String requestedRegionId = StringUtils.stripToNull(regionId);
        Map<String, Integer> availableGpuByType = maxAvailableGpuByType();
        return service.list(madeInChina).stream()
                .filter(HypervisorTypeEntity::isEnabled)
                .filter(type -> requestedRegionId == null || requestedRegionId.equals(type.getRegionId()))
                .sorted(Comparator.comparingInt(HypervisorTypeEntity::getOrderIdx))
                .map(type -> toView(type, availableGpuByType.getOrDefault(type.getId(), 0)))
                .filter(view -> vendorCode == null || vendorCode.equalsIgnoreCase(view.getGpuVendorCode()))
                .toList();
    }

    private Map<String, Integer> maxAvailableGpuByType() {
        return hostService.listGpuAvailability().stream()
                .filter(HypervisorHostEntity::hasAvailableGpu)
                .filter(host -> host.getHypervisorTypeId() != null)
                .collect(Collectors.toMap(HypervisorHostEntity::getHypervisorTypeId,
                        HypervisorHostEntity::getAvailableGpu, Integer::max));
    }

    private HypervisorTypeView toView(HypervisorTypeEntity type, int availableGpu) {
        CpuTypeEntity cpu = type.getCpuTypeId() == null ? null : cpuTypeService.findById(type.getCpuTypeId());
        GpuTypeEntity gpu = type.getGpuTypeId() == null ? null : gpuTypeService.findById(type.getGpuTypeId());
        return HypervisorTypeView.from(type, cpu, gpu, availableGpu);
    }
}
