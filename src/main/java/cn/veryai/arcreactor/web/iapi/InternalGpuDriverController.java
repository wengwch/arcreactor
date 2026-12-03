package cn.veryai.arcreactor.web.iapi;

import cn.veryai.arcreactor.entity.GpuDriverEntity;
import cn.veryai.arcreactor.service.GpuDriverService;
import cn.veryai.arcreactor.web.params.SaveGpuDriverParam;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Tag(name = "内部GPU 驱动管理", description = "供内部管理使用的GPU 驱动配置接口。")
@RestController
@RequestMapping("/iapi/v1/gpu-drivers")
@RequiredArgsConstructor
public class InternalGpuDriverController {
    private final GpuDriverService service;

    @Operation(
        summary = "创建GPU 驱动",
        description = "新增GPU 驱动配置并返回创建结果。")
    @PostMapping
    public ResponseEntity<GpuDriverEntity> create(@Valid @RequestBody SaveGpuDriverParam param) {
        GpuDriverEntity entity = service.create(param);
        return ResponseEntity.status(HttpStatus.CREATED).body(entity);
    }

    @Operation(
        summary = "查询GPU 驱动列表",
        description = "查询已配置的GPU 驱动列表。")
    @GetMapping
    public List<GpuDriverEntity> list() {
        return service.list();
    }

    @Operation(
        summary = "查询GPU 驱动详情",
        description = "查询指定GPU 驱动的配置详情。")
    @GetMapping("/{id}")
    public GpuDriverEntity get(@PathVariable("id") String id) {
        return service.get(id);
    }

    @Operation(
        summary = "更新GPU 驱动",
        description = "更新指定GPU 驱动的配置并返回更新结果。")
    @PutMapping("/{id}")
    public GpuDriverEntity update(@PathVariable("id") String id,
                                  @Valid @RequestBody SaveGpuDriverParam param) {
        return service.update(id, param);
    }

    @Operation(
        summary = "删除GPU 驱动",
        description = "删除指定的GPU 驱动配置。")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable("id") String id) {
        service.delete(id);
    }
}
