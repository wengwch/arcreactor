package cn.veryai.arcreactor.web.api;

import cn.veryai.arcreactor.entity.FlavorEntity;
import cn.veryai.arcreactor.entity.HypervisorHostEntity;
import cn.veryai.arcreactor.entity.HypervisorTypeEntity;
import cn.veryai.arcreactor.exceptions.BaseException;
import cn.veryai.arcreactor.i18n.ErrorCode;
import cn.veryai.arcreactor.service.FlavorService;
import cn.veryai.arcreactor.service.HypervisorHostService;
import cn.veryai.arcreactor.service.HypervisorTypeService;
import cn.veryai.arcreactor.vo.FlavorPriceView;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "实例规格", description = "查询实例规格及其硬件配置。")
@RestController
@RequestMapping("/api/v1/flavors")
@RequiredArgsConstructor
public class FlavorController {
  private final FlavorService service;
  private final HypervisorHostService hostService;
  private final HypervisorTypeService hypervisorTypeService;

  @Operation(
      summary = "查询实例规格列表",
      description = "按宿主机类型查询已启用的规格，规格的 GPU 数量不超过该类型单台 ACTIVE 宿主机的最大剩余 GPU 数。")
  @GetMapping
  public List<FlavorEntity> list(
      @RequestParam("hypervisorTypeId") @NotBlank @Size(max = 255) String hypervisorTypeId) {
    int availableGpu = hostService.listGpuAvailability(hypervisorTypeId).stream()
        .filter(HypervisorHostEntity::hasAvailableGpu)
        .mapToInt(HypervisorHostEntity::getAvailableGpu)
        .max()
        .orElse(0);
    return service.list().stream()
        .filter(FlavorEntity::isEnabled)
        .filter(flavor -> hypervisorTypeId.equals(flavor.getHypervisorType()))
        .filter(flavor -> flavor.getGpus() <= availableGpu)
        .toList();
  }

  @Operation(
      summary = "查询已启用的实例规格价格",
      description = "用规格的 GPU 数量乘以宿主机类型的单卡价格，返回小时、日、周和月的原价及折扣价。")
  @GetMapping("/{flavorId}/price")
  public FlavorPriceView getPrice(@PathVariable("flavorId") String flavorId) {
    FlavorEntity flavor = service.get(flavorId);
    if (!flavor.isEnabled()) {
      throw new BaseException(ErrorCode.FLAVOR_NOT_FOUND);
    }
    HypervisorTypeEntity type = hypervisorTypeService.get(flavor.getHypervisorType());
    return FlavorPriceView.from(type, flavor.getGpus());
  }
}
