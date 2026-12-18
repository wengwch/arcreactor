package cn.veryai.arcreactor.web.iapi;

import cn.veryai.arcreactor.service.DataSyncService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "内部数据同步", description = "从 OpenStack 同步宿主机和镜像资源信息。")
@RestController
@RequestMapping("/iapi/v1/data-sync")
@RequiredArgsConstructor
public class InternalDataSyncController {
    private final DataSyncService dataSyncService;

    @Operation(
        summary = "同步镜像",
        description = "传入 regionId 时仅同步指定区域，不传时同步所有已启用区域。"
                + "导入名称以 enqcloud 开头的 OpenStack 镜像，按镜像 ID 跳过已有记录。"
                + "新镜像默认禁用。")
    @ApiResponse(responseCode = "204", description = "同步完成")
    @PostMapping("/images")
    public ResponseEntity<Void> syncImages(@RequestParam(value = "regionId", required = false) String regionId) {
        dataSyncService.syncImages(regionId);
        return ResponseEntity.noContent().build();
    }

    @Operation(
        summary = "同步宿主机",
        description = "传入 regionId 时仅同步指定区域，不传时同步所有已启用区域。"
                + "从 OpenStack 同步宿主机。已有主机仅在维护状态下更新容量与占用，GPU 已用数量清零，保留人工配置的 GPU 数量和类型。")
    @ApiResponse(responseCode = "204", description = "同步完成")
    @PostMapping("/hypervisors")
    public ResponseEntity<Void> syncHypervisors(
            @RequestParam(value = "regionId", required = false) @Size(max = 255) String regionId) {
        dataSyncService.syncHypervisors(regionId);
        return ResponseEntity.noContent().build();
    }
}
