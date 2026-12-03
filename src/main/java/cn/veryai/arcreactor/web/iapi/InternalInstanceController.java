package cn.veryai.arcreactor.web.iapi;

import cn.veryai.arcreactor.entity.InstanceCurrentQosEntity;
import cn.veryai.arcreactor.entity.InstanceQosRecordEntity;
import cn.veryai.arcreactor.entity.PortForwardingEntity;
import cn.veryai.arcreactor.service.InstanceService;
import cn.veryai.arcreactor.vo.CreateInstanceResult;
import cn.veryai.arcreactor.vo.InstanceMutationResult;
import cn.veryai.arcreactor.vo.InstanceView;
import cn.veryai.arcreactor.vo.RespWrapper;
import cn.veryai.arcreactor.web.params.CreateInstanceParam;
import cn.veryai.arcreactor.web.params.CreateUserForwardingParam;
import cn.veryai.arcreactor.web.params.UpdateInstanceQosParam;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.concurrent.CompletionStage;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "内部实例管理", description = "通过查询参数 userId 指定实例所有者，管理实例、端口转发和 QoS。")
@RestController
@RequestMapping("/iapi/v1/instances")
@RequiredArgsConstructor
public class InternalInstanceController {
    private final InstanceService instanceService;

    @Operation(summary = "创建实例", description = "为指定用户创建实例，返回受理结果和初始连接凭据。")
    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    public CompletionStage<CreateInstanceResult> createInstance(
            @RequestParam("userId") String userId, @Valid @RequestBody CreateInstanceParam param) {
        param.setUserId(userId);
        return instanceService.create(param);
    }

    @Operation(summary = "查询实例详情", description = "查询实例的生命周期状态、连接信息和已确认资源。")
    @GetMapping("/{instanceId}")
    public CompletionStage<InstanceView> getInstance(
            @RequestParam("userId") String userId, @PathVariable("instanceId") String instanceId) {
        return instanceService.get(userId, instanceId);
    }

    @Operation(summary = "删除实例", description = "提交指定用户实例的删除请求，后台清理实例及关联资源。")
    @DeleteMapping("/{instanceId}")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public CompletionStage<Void> deleteInstance(
            @RequestParam("userId") String userId, @PathVariable("instanceId") String instanceId) {
        return instanceService.delete(userId, instanceId);
    }

    @Operation(summary = "重启实例")
    @PostMapping("/{instanceId}/reboot")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public CompletionStage<InstanceMutationResult> rebootInstance(
            @RequestParam("userId") String userId, @PathVariable("instanceId") String instanceId) {
        return instanceService.reboot(userId, instanceId);
    }

    @Operation(summary = "重建实例")
    @PostMapping("/{instanceId}/rebuild")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public CompletionStage<InstanceMutationResult> rebuildInstance(
            @RequestParam("userId") String userId, @PathVariable("instanceId") String instanceId) {
        return instanceService.rebuild(userId, instanceId);
    }

    @Operation(summary = "查询实例端口转发")
    @GetMapping("/{instanceId}/forwardings")
    public CompletionStage<List<PortForwardingEntity>> getForwardings(
            @RequestParam("userId") String userId, @PathVariable("instanceId") String instanceId) {
        return instanceService.getForwardings(userId, instanceId);
    }

    @Operation(summary = "创建实例端口转发")
    @PostMapping("/{instanceId}/forwardings")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public CompletionStage<InstanceMutationResult> createForwarding(
            @RequestParam("userId") String userId, @PathVariable("instanceId") String instanceId,
            @Valid @RequestBody CreateUserForwardingParam param) {
        return instanceService.createForwarding(userId, instanceId, param);
    }

    @Operation(summary = "删除实例端口转发")
    @DeleteMapping("/{instanceId}/forwardings/{claimId}")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public CompletionStage<InstanceMutationResult> deleteForwarding(
            @RequestParam("userId") String userId, @PathVariable("instanceId") String instanceId,
            @PathVariable("claimId") String claimId) {
        return instanceService.deleteForwarding(userId, instanceId, claimId);
    }

    @Operation(summary = "查询实例 QoS 历史", description = "查询实例 QoS 操作记录及其生效、失败、取消和过期状态。")
    @GetMapping("/{instanceId}/qos/history")
    public CompletionStage<List<InstanceQosRecordEntity>> getQosHistory(
            @RequestParam("userId") String userId, @PathVariable("instanceId") String instanceId) {
        return instanceService.getQosHistory(userId, instanceId);
    }

    @Operation(summary = "查询实例当前 QoS", description = "查询最近一次成功生效的 QoS 记录，没有当前记录时返回空结果。")
    @GetMapping("/{instanceId}/qos/current")
    public CompletionStage<RespWrapper<InstanceCurrentQosEntity, Object>> getCurrentQos(
            @RequestParam("userId") String userId, @PathVariable("instanceId") String instanceId) {
        // Preserve a JSON null when there is no current QoS record.
        return instanceService.getCurrentQos(userId, instanceId).thenApply(RespWrapper::success);
    }

    @Operation(summary = "更新实例 QoS", description = "提交实例端口带宽更新，空更新直接返回成功。")
    @PutMapping("/{instanceId}/qos")
    public CompletionStage<ResponseEntity<RespWrapper<InstanceMutationResult, Object>>> updateQos(
            @RequestParam("userId") String userId, @PathVariable("instanceId") String instanceId,
            @Valid @RequestBody UpdateInstanceQosParam param) {
        return instanceService.updateQos(userId, instanceId, param).thenApply(result -> ResponseEntity
                .status(result.operationId() == null ? HttpStatus.OK : HttpStatus.ACCEPTED)
                .body(RespWrapper.success(result)));
    }
}
