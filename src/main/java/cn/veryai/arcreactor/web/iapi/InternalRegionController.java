package cn.veryai.arcreactor.web.iapi;

import cn.veryai.arcreactor.entity.RegionEntity;
import cn.veryai.arcreactor.service.RegionService;
import cn.veryai.arcreactor.web.params.CreateRegionParam;
import cn.veryai.arcreactor.web.params.SaveRegionParam;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.Comparator;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "内部区域管理", description = "供内部管理使用的区域配置接口。")
@RestController
@RequestMapping("/iapi/v1/regions")
@RequiredArgsConstructor
public class InternalRegionController {
    private final RegionService service;

    @Operation(
        summary = "创建区域",
        description = "新增区域配置并返回创建结果。")
    @PostMapping
    public ResponseEntity<RegionEntity> create(@Valid @RequestBody CreateRegionParam param) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(param));
    }

    @Operation(
        summary = "查询区域列表",
        description = "查询已配置的区域，支持按所属集群筛选。按 orderIdx 升序排列。")
    @GetMapping
    public List<RegionEntity> list(@RequestParam(value = "clusterId", required = false) String clusterId) {
        if (clusterId != null) {
            service.requireCluster(clusterId);
        }
        return service.list().stream()
                .filter(region -> clusterId == null || clusterId.equals(region.getClusterId()))
                .sorted(Comparator.comparingInt(RegionEntity::getOrderIdx))
                .toList();
    }

    @Operation(
        summary = "查询区域详情",
        description = "查询指定区域的配置详情。")
    @GetMapping("/{id}")
    public RegionEntity get(@PathVariable("id") String id) {
        return service.get(id);
    }

    @Operation(
        summary = "更新区域",
        description = "更新指定区域的配置并返回更新结果。")
    @PutMapping("/{id}")
    public RegionEntity update(@PathVariable("id") String id, @Valid @RequestBody SaveRegionParam param) {
        return service.update(id, param);
    }

    @Operation(
        summary = "删除区域",
        description = "删除指定的区域配置。")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable("id") String id) {
        service.delete(id);
    }
}
