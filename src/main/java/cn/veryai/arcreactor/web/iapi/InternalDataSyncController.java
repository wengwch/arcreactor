package cn.veryai.arcreactor.web.iapi;

import cn.veryai.arcreactor.service.DataSyncService;
import cn.veryai.arcreactor.service.DataSyncService.HypervisorSyncResult;
import cn.veryai.arcreactor.web.params.SyncHypervisorParam;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "内部数据同步", description = "从 OpenStack 同步宿主机资源信息。")
@RestController
@RequestMapping("/iapi/v1/data-sync")
@RequiredArgsConstructor
public class InternalDataSyncController {
    private final DataSyncService dataSyncService;

    @Operation(
        summary = "同步区域宿主机",
        description = "从 OpenStack 同步区域内的宿主机，更新维护状态下的容量和占用信息。")
    @PostMapping("/hypervisors")
    public HypervisorSyncResult syncHypervisors(@Valid @RequestBody SyncHypervisorParam param) {
        return dataSyncService.syncHypervisors(param.getRegionId());
    }
}
