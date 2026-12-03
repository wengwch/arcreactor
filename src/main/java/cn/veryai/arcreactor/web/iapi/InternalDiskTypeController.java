package cn.veryai.arcreactor.web.iapi;

import cn.veryai.arcreactor.entity.DiskTypeEntity;
import cn.veryai.arcreactor.service.DiskTypeService;
import cn.veryai.arcreactor.web.params.SaveDiskTypeParam;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Tag(name = "内部磁盘类型管理", description = "供内部管理使用的磁盘类型配置接口。")
@RestController
@RequestMapping("/iapi/v1/disk-types")
@RequiredArgsConstructor
public class InternalDiskTypeController {
    private final DiskTypeService service;

    @Operation(
        summary = "创建磁盘类型",
        description = "新增磁盘类型配置并返回创建结果。")
    @PostMapping
    public ResponseEntity<DiskTypeEntity> create(@Valid @RequestBody SaveDiskTypeParam param) {
        DiskTypeEntity entity = service.create(param);
        return ResponseEntity.status(HttpStatus.CREATED).body(entity);
    }

    @Operation(
        summary = "查询磁盘类型列表",
        description = "查询已配置的磁盘类型列表。")
    @GetMapping
    public List<DiskTypeEntity> list() {
        return service.list();
    }

    @Operation(
        summary = "查询磁盘类型详情",
        description = "查询指定磁盘类型的配置详情。")
    @GetMapping("/{id}")
    public DiskTypeEntity get(@PathVariable("id") String id) {
        return service.get(id);
    }

    @Operation(
        summary = "更新磁盘类型",
        description = "更新指定磁盘类型的配置并返回更新结果。")
    @PutMapping("/{id}")
    public DiskTypeEntity update(@PathVariable("id") String id,
                                 @Valid @RequestBody SaveDiskTypeParam param) {
        return service.update(id, param);
    }

    @Operation(
        summary = "删除磁盘类型",
        description = "删除指定的磁盘类型配置。")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable("id") String id) {
        service.delete(id);
    }
}
