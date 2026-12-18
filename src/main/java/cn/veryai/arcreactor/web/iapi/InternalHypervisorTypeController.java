package cn.veryai.arcreactor.web.iapi;

import cn.veryai.arcreactor.entity.HypervisorTypeEntity;
import cn.veryai.arcreactor.service.HypervisorTypeService;
import cn.veryai.arcreactor.web.params.SaveHypervisorTypeParam;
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

@Tag(name = "内部宿主机类型管理", description = "供内部管理使用的宿主机类型配置接口。")
@RestController
@RequestMapping("/iapi/v1/hypervisor-types")
@RequiredArgsConstructor
public class InternalHypervisorTypeController {
    private final HypervisorTypeService service;

    @Operation(
        summary = "创建宿主机类型",
        description = "新增宿主机类型配置并返回创建结果。")
    @PostMapping
    public ResponseEntity<HypervisorTypeEntity> create(@Valid @RequestBody SaveHypervisorTypeParam param) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(param));
    }

    @Operation(
        summary = "查询宿主机类型列表",
        description = "可按宿主机类型自身的 madeInChina 筛选，省略时不限，按配置的排序值、名称和 ID 排序。")
    @GetMapping
    public List<HypervisorTypeEntity> list(
            @RequestParam(value = "madeInChina", required = false) Boolean madeInChina) {
        return service.list(madeInChina).stream()
                .sorted(Comparator.comparingInt(HypervisorTypeEntity::getOrderIdx)
                        .thenComparing(HypervisorTypeEntity::getName)
                        .thenComparing(HypervisorTypeEntity::getId))
                .toList();
    }

    @Operation(
        summary = "查询宿主机类型详情",
        description = "查询指定宿主机类型的配置详情。")
    @GetMapping("/{id}")
    public HypervisorTypeEntity get(@PathVariable("id") String id) {
        return service.get(id);
    }

    @Operation(
        summary = "更新宿主机类型",
        description = "更新指定宿主机类型的配置并返回更新结果。")
    @PutMapping("/{id}")
    public HypervisorTypeEntity update(@PathVariable("id") String id,
                                       @Valid @RequestBody SaveHypervisorTypeParam param) {
        return service.update(id, param);
    }

    @Operation(
        summary = "删除宿主机类型",
        description = "删除指定的宿主机类型配置。")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable("id") String id) {
        service.delete(id);
    }
}
