package cn.veryai.arcreactor.web.iapi;

import cn.veryai.arcreactor.entity.CpuTypeEntity;
import cn.veryai.arcreactor.service.CpuTypeService;
import cn.veryai.arcreactor.web.params.SaveCpuTypeParam;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Tag(name = "内部CPU 类型管理", description = "供内部管理使用的CPU 类型配置接口。")
@RestController
@RequestMapping("/iapi/v1/cpu-types")
@RequiredArgsConstructor
public class InternalCpuTypeController {
    private final CpuTypeService service;

    @Operation(
        summary = "创建CPU 类型",
        description = "新增CPU 类型配置并返回创建结果。")
    @PostMapping
    public ResponseEntity<CpuTypeEntity> create(@Valid @RequestBody SaveCpuTypeParam param) {
        CpuTypeEntity entity = service.create(param);
        return ResponseEntity.status(HttpStatus.CREATED).body(entity);
    }

    @Operation(
        summary = "查询CPU 类型列表",
        description = "查询已配置的CPU 类型列表。")
    @GetMapping
    public List<CpuTypeEntity> list() {
        return service.list();
    }

    @Operation(
        summary = "查询CPU 类型详情",
        description = "查询指定CPU 类型的配置详情。")
    @GetMapping("/{id}")
    public CpuTypeEntity get(@PathVariable("id") String id) {
        return service.get(id);
    }

    @Operation(
        summary = "更新CPU 类型",
        description = "更新指定CPU 类型的配置并返回更新结果。")
    @PutMapping("/{id}")
    public CpuTypeEntity update(@PathVariable("id") String id,
                                @Valid @RequestBody SaveCpuTypeParam param) {
        return service.update(id, param);
    }

    @Operation(
        summary = "删除CPU 类型",
        description = "删除指定的CPU 类型配置。")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable("id") String id) {
        service.delete(id);
    }
}
