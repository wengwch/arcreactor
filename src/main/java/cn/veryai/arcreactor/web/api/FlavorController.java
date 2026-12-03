package cn.veryai.arcreactor.web.api;

import cn.veryai.arcreactor.entity.FlavorEntity;
import cn.veryai.arcreactor.service.FlavorService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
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

  @Operation(
      summary = "查询实例规格列表",
      description = "查询实例规格列表，支持按区域筛选。")
  @GetMapping
  public List<FlavorEntity> list(
      @RequestParam(value = "regionId", required = false) String regionId) {
    return service.list(regionId);
  }

  @Operation(
      summary = "查询实例规格详情",
      description = "查询指定实例规格的硬件配置和关联信息。")
  @GetMapping("/{id}")
  public FlavorEntity get(@PathVariable("id") String id) {
    return service.get(id);
  }
}
