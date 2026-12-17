package cn.veryai.arcreactor.web.iapi;

import cn.veryai.arcreactor.actor.PekkoRuntime;
import cn.veryai.arcreactor.actor.instance.command.GetInstanceState;
import cn.veryai.arcreactor.actor.instance.command.UpdateInstanceQos;
import cn.veryai.arcreactor.actor.instance.command.WorkflowCommand;
import cn.veryai.arcreactor.actor.instance.model.InstancePhase;
import cn.veryai.arcreactor.actor.instance.model.InstanceWorkflowState;
import cn.veryai.arcreactor.actor.instance.model.PortBandwidthLimit;
import cn.veryai.arcreactor.entity.InstanceCurrentQosEntity;
import cn.veryai.arcreactor.entity.InstanceQosRecordEntity;
import cn.veryai.arcreactor.entity.InstanceViewEntity;
import cn.veryai.arcreactor.entity.PortForwardingEntity;
import cn.veryai.arcreactor.exceptions.BaseException;
import cn.veryai.arcreactor.i18n.ErrorCode;
import cn.veryai.arcreactor.service.InstanceQueryService;
import cn.veryai.arcreactor.service.InstanceService;
import cn.veryai.arcreactor.vo.CreateInstanceResult;
import cn.veryai.arcreactor.vo.InstanceMutationResult;
import cn.veryai.arcreactor.vo.RespWrapper;
import cn.veryai.arcreactor.web.params.CreateInstanceParam;
import cn.veryai.arcreactor.web.params.CreateUserForwardingParam;
import cn.veryai.arcreactor.web.params.InternalUpdateInstanceQosParam;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletionStage;
import lombok.RequiredArgsConstructor;
import org.apache.pekko.actor.typed.javadsl.AskPattern;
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
    private final InstanceQueryService instanceQueryService;
    private final PekkoRuntime runtime;

    @Operation(summary = "查询实例列表", description = "userId 可选；不传时查询所有用户的实例，支持按区域和实例阶段筛选。")
    @GetMapping
    public List<InstanceViewEntity> listInstances(
            @RequestParam(name = "userId", required = false) String userId,
            @RequestParam(name = "regionId", required = false) @Size(max = 255) String regionId,
            @RequestParam(name = "phase", required = false) InstancePhase phase) {
        return userId == null
                ? instanceQueryService.listAll(regionId, phase)
                : instanceQueryService.list(userId, regionId, phase);
    }

    @Operation(summary = "查询实例详情", description = "从实例投影读取指定用户实例的资源配置、连接信息和生命周期状态。")
    @GetMapping("/{instanceId}")
    public InstanceViewEntity getInstance(
            @RequestParam("userId") String userId, @PathVariable("instanceId") String instanceId) {
        return instanceQueryService.get(userId, instanceId);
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
    public List<PortForwardingEntity> getForwardings(
            @RequestParam("userId") String userId, @PathVariable("instanceId") String instanceId) {
        return instanceQueryService.getForwardings(userId, instanceId);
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

    @Operation(summary = "查询实例 QoS 历史", description = "查询 Service 登记的 QoS 目标历史及取消、过期状态，不包含内部直接执行记录。")
    @GetMapping("/{instanceId}/qos/history")
    public List<InstanceQosRecordEntity> getQosHistory(
            @RequestParam("userId") String userId, @PathVariable("instanceId") String instanceId) {
        return instanceQueryService.getQosHistory(userId, instanceId);
    }

    @Operation(summary = "查询实例当前 QoS", description = "查询最新登记的 QoS 目标，内部直接执行不会更新该记录；没有当前记录时返回空结果。")
    @GetMapping("/{instanceId}/qos/current")
    public RespWrapper<InstanceCurrentQosEntity, Object> getCurrentQos(
            @RequestParam("userId") String userId, @PathVariable("instanceId") String instanceId) {
        // Preserve a JSON null when there is no current QoS record.
        return RespWrapper.success(instanceQueryService.getCurrentQos(userId, instanceId));
    }

    @Operation(summary = "更新实例 QoS", description = "仅依据 Actor 状态校验实例存在和归属，不查询实例视图。"
            + "直接向实例 Actor 发送原始带宽目标，允许降速或取消限速，"
            + "不登记 QoS 业务记录或过期时间。非空更新发送后返回独立执行标识，空更新校验后直接返回成功。")
    @PutMapping("/{instanceId}/qos")
    public CompletionStage<ResponseEntity<RespWrapper<InstanceMutationResult, Object>>> updateQos(
            @RequestParam("userId") String userId, @PathVariable("instanceId") String instanceId,
            @Valid @RequestBody InternalUpdateInstanceQosParam param) {
        if (userId == null || userId.isBlank() || userId.length() > 255
                || instanceId == null || instanceId.isBlank() || instanceId.length() > 255) {
            throw new BaseException(ErrorCode.BAD_REQUEST);
        }
        var actor = runtime.instanceActor(instanceId);
        return AskPattern.<WorkflowCommand, InstanceWorkflowState>ask(actor, GetInstanceState::new,
                        runtime.getConfig().getAskTimeout(), runtime.getActorSystem().scheduler())
                .thenApply(state -> {
                    if (state.requestId() == null || !Objects.equals(userId, state.userId())) {
                        throw new BaseException(ErrorCode.RESOURCE_NOT_FOUND);
                    }
                    if (param.getParentPort() == null && param.getSubPort() == null) {
                        return new InstanceMutationResult(null);
                    }
                    if (state.phase() != InstancePhase.ACTIVE || state.hasPendingOperation()) {
                        throw new BaseException(ErrorCode.INSTANCE_MUTATION_REJECTED);
                    }
                    PortBandwidthLimit parentPort = param.getParentPort() == null
                            ? null : param.getParentPort().toLimit();
                    PortBandwidthLimit subPort = param.getSubPort() == null
                            ? null : param.getSubPort().toLimit();
                    String operationId = UUID.randomUUID().toString();
                    actor.tell(new UpdateInstanceQos(operationId, parentPort, subPort, state.stateVersion(),
                            runtime.getActorSystem().ignoreRef()));
                    return new InstanceMutationResult(operationId);
                }).thenApply(result -> ResponseEntity
                        .status(result.getOperationId() == null ? HttpStatus.OK : HttpStatus.ACCEPTED)
                        .body(RespWrapper.success(result)));
    }
}
