package cn.veryai.arcreactor.web.iapi;

import cn.veryai.arcreactor.entity.OpenstackClusterEntity;
import cn.veryai.arcreactor.service.OpenstackClusterService;
import cn.veryai.arcreactor.web.params.SaveOpenstackClusterParam;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Tag(name = "内部OpenStack 集群管理", description = "供内部管理使用的OpenStack 集群配置接口。")
@RestController
@RequestMapping("/iapi/v1/openstack-clusters")
@RequiredArgsConstructor
public class InternalOpenstackClusterController {
    private final OpenstackClusterService service;

    @Operation(
        summary = "创建OpenStack 集群",
        description = "新增OpenStack 集群配置并返回创建结果。")
    @PostMapping
    public ResponseEntity<OpenstackClusterEntity> create(@Valid @RequestBody SaveOpenstackClusterParam param) {
        OpenstackClusterEntity entity = service.create(param);
        return ResponseEntity.status(HttpStatus.CREATED).body(entity);
    }

    @Operation(
        summary = "查询OpenStack 集群列表",
        description = "查询已配置的OpenStack 集群列表。")
    @GetMapping
    public List<OpenstackClusterEntity> list() {
        return service.list();
    }

    @Operation(
        summary = "查询OpenStack 集群详情",
        description = "查询指定OpenStack 集群的配置详情。")
    @GetMapping("/{id}")
    public OpenstackClusterEntity get(@PathVariable("id") String id) {
        return service.get(id);
    }

    @Operation(
        summary = "更新OpenStack 集群",
        description = "更新指定OpenStack 集群的配置并返回更新结果。")
    @PutMapping("/{id}")
    public OpenstackClusterEntity update(@PathVariable("id") String id,
                                         @Valid @RequestBody SaveOpenstackClusterParam param) {
        return service.update(id, param);
    }

    @Operation(
        summary = "删除OpenStack 集群",
        description = "删除指定的OpenStack 集群配置。")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable("id") String id) {
        service.delete(id);
    }
}
