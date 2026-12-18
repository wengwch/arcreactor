package cn.veryai.arcreactor.web.iapi;

import cn.veryai.arcreactor.entity.GpuTypeEntity;
import cn.veryai.arcreactor.service.GpuTypeService;
import cn.veryai.arcreactor.web.params.SaveGpuTypeParam;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Tag(name = "内部GPU 类型管理", description = "供内部管理使用的GPU 类型配置接口。")
@RestController
@RequestMapping("/iapi/v1/gpu-types")
@RequiredArgsConstructor
public class InternalGpuTypeController {
    private final GpuTypeService service;

    @Operation(
        summary = "创建GPU 类型",
        description = "新增GPU 类型配置并返回创建结果。")
    @PostMapping
    public ResponseEntity<GpuTypeEntity> create(@Valid @RequestBody SaveGpuTypeParam param) {
        GpuTypeEntity entity = service.create(param);
        return ResponseEntity.status(HttpStatus.CREATED).body(entity);
    }

    @Operation(
        summary = "查询GPU 类型列表",
        description = "查询已配置的 GPU 类型，可按 madeInChina 筛选，省略时不限。")
    @GetMapping
    public List<GpuTypeEntity> list(
            @RequestParam(value = "madeInChina", required = false) Boolean madeInChina) {
        return service.list(madeInChina);
    }

    @Operation(
        summary = "查询GPU 类型详情",
        description = "查询指定GPU 类型的配置详情。")
    @GetMapping("/{id}")
    public GpuTypeEntity get(@PathVariable("id") String id) {
        return service.get(id);
    }

    @Operation(
        summary = "更新GPU 类型",
        description = "更新指定GPU 类型的配置并返回更新结果。")
    @PutMapping("/{id}")
    public GpuTypeEntity update(@PathVariable("id") String id,
                                @Valid @RequestBody SaveGpuTypeParam param) {
        return service.update(id, param);
    }

    @Operation(
        summary = "删除GPU 类型",
        description = "删除指定的GPU 类型配置。")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable("id") String id) {
        service.delete(id);
    }
}
