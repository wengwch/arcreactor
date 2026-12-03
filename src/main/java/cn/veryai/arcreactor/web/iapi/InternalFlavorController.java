package cn.veryai.arcreactor.web.iapi;

import cn.veryai.arcreactor.entity.FlavorEntity;
import cn.veryai.arcreactor.service.FlavorService;
import cn.veryai.arcreactor.web.params.SaveFlavorParam;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "内部实例规格管理", description = "供内部管理使用的实例规格配置接口。")
@RestController
@RequestMapping("/iapi/v1/flavors")
@RequiredArgsConstructor
public class InternalFlavorController {
  private final FlavorService service;

  @Operation(
      summary = "创建实例规格",
      description = "新增实例规格配置并返回创建结果。")
  @PostMapping
  public ResponseEntity<FlavorEntity> create(@Valid @RequestBody SaveFlavorParam param) {
    return ResponseEntity.status(HttpStatus.CREATED).body(service.create(param));
  }

  @Operation(
      summary = "查询实例规格列表",
      description = "查询已配置的实例规格列表，支持按区域筛选。")
  @GetMapping
  public List<FlavorEntity> list(
      @RequestParam(value = "regionId", required = false) String regionId) {
    return service.list(regionId);
  }

  @Operation(
      summary = "查询实例规格详情",
      description = "查询指定实例规格的配置详情。")
  @GetMapping("/{id}")
  public FlavorEntity get(@PathVariable("id") String id) {
    return service.get(id);
  }

  @Operation(
      summary = "删除实例规格",
      description = "删除指定的实例规格配置。")
  @DeleteMapping("/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void delete(@PathVariable("id") String id) {
    service.delete(id);
  }
}
