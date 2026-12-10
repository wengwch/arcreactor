package cn.veryai.arcreactor.web.iapi;

import cn.veryai.arcreactor.entity.HypervisorHostEntity;
import cn.veryai.arcreactor.service.DataSyncService;
import cn.veryai.arcreactor.service.HypervisorHostService;
import cn.veryai.arcreactor.web.params.SetHypervisorMaintenancePlanParam;
import cn.veryai.arcreactor.web.params.UpdateHypervisorHostParam;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Tag(name = "内部宿主机管理", description = "查询宿主机资源，管理维护计划、启用状态和硬件配置。")
@RestController
@RequestMapping("/iapi/v1/hypervisor-hosts")
@RequiredArgsConstructor
public class InternalHypervisorHostController {
  private final HypervisorHostService hypervisorHostService;
  private final DataSyncService dataSyncService;

  @Operation(
      summary = "查询宿主机列表",
      description = "查询宿主机列表及资源容量、占用和维护状态。")
  @GetMapping
  public List<HypervisorHostEntity> list() {
    return hypervisorHostService.list();
  }

  @Operation(
      summary = "查询宿主机详情",
      description = "查询指定宿主机的硬件配置、资源使用情况和维护状态。")
  @GetMapping("/{id}")
  public HypervisorHostEntity get(@PathVariable("id") String id) {
    return hypervisorHostService.get(id);
  }

  @Operation(
      summary = "同步宿主机资源",
      description = "从 OpenStack 同步指定宿主机的容量和占用信息；仅维护状态下执行同步。")
  @ApiResponse(responseCode = "204", description = "请求处理完成，无响应体")
  @PostMapping("/{id}/sync")
  public ResponseEntity<Void> sync(@PathVariable("id") String id) {
    dataSyncService.syncHypervisor(id);
    return ResponseEntity.noContent().build();
  }

  @Operation(
      summary = "设置宿主机维护计划",
      description = "提交宿主机排空请求，保存预计维护时间并停止接受新的资源分配。")
  @PutMapping("/{id}/maintenance-plan")
  @ResponseStatus(HttpStatus.ACCEPTED)
  public void setMaintenancePlan(
      @PathVariable("id") String id,
      @Valid @RequestBody SetHypervisorMaintenancePlanParam param) {
    hypervisorHostService.setMaintenancePlan(id, param.getExpectedMaintenanceTime());
  }

  @Operation(
      summary = "将宿主机切换至维护状态",
      description = "提交进入维护状态的请求，由宿主机资源管理流程校验并执行状态切换。")
  @PutMapping("/{id}/maintenance")
  @ResponseStatus(HttpStatus.ACCEPTED)
  public void setMaintenance(@PathVariable("id") String id) {
    hypervisorHostService.setMaintenance(id);
  }

  @Operation(
      summary = "启用宿主机",
      description = "校验维护状态下的硬件配置和资源容量后启用宿主机。")
  @PutMapping("/{id}/enable")
  @ResponseStatus(HttpStatus.ACCEPTED)
  public void enable(@PathVariable("id") String id) {
    hypervisorHostService.enable(id);
  }

  @Operation(
      summary = "更新宿主机配置",
      description = "更新宿主机名称、描述、硬件类型和 GPU 数量等配置。")
  @PutMapping("/{id}")
  public HypervisorHostEntity update(
      @PathVariable("id") String id, @Valid @RequestBody UpdateHypervisorHostParam param) {
    return hypervisorHostService.update(id, param);
  }

  @Operation(
      summary = "删除宿主机",
      description = "删除指定宿主机的管理记录。")
  @DeleteMapping("/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void delete(@PathVariable("id") String id) {
    hypervisorHostService.delete(id);
  }
}
