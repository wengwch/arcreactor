package cn.veryai.arcreactor.web.api;

import cn.veryai.arcreactor.entity.RegionEntity;
import cn.veryai.arcreactor.service.RegionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "区域", description = "查询 OpenStack 区域及其所属集群。")
@RestController
@RequestMapping("/api/v1/regions")
@RequiredArgsConstructor
public class RegionController {
    private final RegionService service;

    @Operation(
        summary = "查询区域列表",
        description = "查询区域列表，支持按所属集群筛选。")
    @GetMapping
    public List<RegionEntity> list(@RequestParam(value = "clusterId", required = false) String clusterId) {
        return service.list(clusterId);
    }

    @Operation(
        summary = "查询区域详情",
        description = "查询指定区域的名称、所属集群和启用状态。")
    @GetMapping("/{id}")
    public RegionEntity get(@PathVariable("id") String id) {
        return service.get(id);
    }
}
