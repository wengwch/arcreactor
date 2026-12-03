package cn.veryai.arcreactor.web.iapi;

import cn.veryai.arcreactor.entity.SysRouterEntity;
import cn.veryai.arcreactor.service.SysRouterService;
import cn.veryai.arcreactor.web.params.SaveSysRouterParam;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Tag(name = "内部系统路由器管理", description = "供内部管理创建、查询和删除系统路由器。")
@RestController
@RequestMapping("/iapi/v1/sys-routers")
@RequiredArgsConstructor
public class InternalSysRouterController {
    private final SysRouterService service;

    @Operation(
        summary = "创建系统路由器",
        description = "创建系统路由器配置，并按配置初始化 OpenStack 路由资源。")
    @PostMapping
    public ResponseEntity<SysRouterEntity> create(@Valid @RequestBody SaveSysRouterParam param) {
        SysRouterEntity entity = service.create(param);
        return ResponseEntity.status(HttpStatus.CREATED).body(entity);
    }

    @Operation(
        summary = "查询系统路由器列表",
        description = "查询系统路由器列表，支持按区域筛选。")
    @GetMapping
    public List<SysRouterEntity> list(@RequestParam(value = "regionId", required = false) String regionId) {
        return service.list(regionId);
    }

    @Operation(
        summary = "查询系统路由器详情",
        description = "查询指定系统路由器及其外部网络、共享网络关联信息。")
    @GetMapping("/{id}")
    public SysRouterEntity get(@PathVariable("id") String id) {
        return service.get(id);
    }

    @Operation(
        summary = "删除系统路由器",
        description = "删除指定系统路由器及相关资源配置。")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable("id") String id) {
        service.delete(id);
    }
}
