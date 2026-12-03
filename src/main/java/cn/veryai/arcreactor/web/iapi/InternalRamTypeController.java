package cn.veryai.arcreactor.web.iapi;

import cn.veryai.arcreactor.entity.RamTypeEntity;
import cn.veryai.arcreactor.service.RamTypeService;
import cn.veryai.arcreactor.web.params.SaveRamTypeParam;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Tag(name = "内部内存类型管理", description = "供内部管理使用的内存类型配置接口。")
@RestController
@RequestMapping("/iapi/v1/ram-types")
@RequiredArgsConstructor
public class InternalRamTypeController {
    private final RamTypeService service;

    @Operation(
        summary = "创建内存类型",
        description = "新增内存类型配置并返回创建结果。")
    @PostMapping
    public ResponseEntity<RamTypeEntity> create(@Valid @RequestBody SaveRamTypeParam param) {
        RamTypeEntity entity = service.create(param);
        return ResponseEntity.status(HttpStatus.CREATED).body(entity);
    }

    @Operation(
        summary = "查询内存类型列表",
        description = "查询已配置的内存类型列表。")
    @GetMapping
    public List<RamTypeEntity> list() {
        return service.list();
    }

    @Operation(
        summary = "查询内存类型详情",
        description = "查询指定内存类型的配置详情。")
    @GetMapping("/{id}")
    public RamTypeEntity get(@PathVariable("id") String id) {
        return service.get(id);
    }

    @Operation(
        summary = "更新内存类型",
        description = "更新指定内存类型的配置并返回更新结果。")
    @PutMapping("/{id}")
    public RamTypeEntity update(@PathVariable("id") String id,
                                @Valid @RequestBody SaveRamTypeParam param) {
        return service.update(id, param);
    }

    @Operation(
        summary = "删除内存类型",
        description = "删除指定的内存类型配置。")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable("id") String id) {
        service.delete(id);
    }
}
