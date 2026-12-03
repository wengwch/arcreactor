package cn.veryai.arcreactor.web.iapi;

import cn.veryai.arcreactor.entity.SysNetworkEntity;
import cn.veryai.arcreactor.service.SysNetworkService;
import cn.veryai.arcreactor.web.params.SaveSysNetworkParam;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Tag(name = "内部系统网络管理", description = "供内部管理创建、查询和删除系统网络。")
@RestController
@RequestMapping("/iapi/v1/sys-networks")
@RequiredArgsConstructor
public class InternalSysNetworkController {
    private final SysNetworkService sysNetworkService;

    @Operation(
        summary = "创建系统网络",
        description = "创建系统网络配置，并按配置初始化 OpenStack 网络资源。")
    @PostMapping
    public ResponseEntity<SysNetworkEntity> create(@Valid @RequestBody SaveSysNetworkParam param) {
        SysNetworkEntity entity = sysNetworkService.create(param);
        return ResponseEntity.status(HttpStatus.CREATED).body(entity);
    }

    @Operation(
        summary = "查询系统网络列表",
        description = "查询系统网络列表，支持按区域筛选。")
    @GetMapping
    public List<SysNetworkEntity> list(@RequestParam(value = "regionId", required = false) String regionId) {
        return sysNetworkService.list(regionId);
    }

    @Operation(
        summary = "查询系统网络详情",
        description = "查询指定系统网络的地址配置和 OpenStack 资源关联信息。")
    @GetMapping("/{id}")
    public SysNetworkEntity get(@PathVariable("id") String id) {
        return sysNetworkService.get(id);
    }

    @Operation(
        summary = "删除系统网络",
        description = "删除指定系统网络及相关资源配置。")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable("id") String id) {
        sysNetworkService.delete(id);
    }
}
