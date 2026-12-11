package cn.veryai.arcreactor.web.api;

import cn.veryai.arcreactor.actor.fip.model.ForwardingClaim;
import cn.veryai.arcreactor.entity.InstanceViewEntity;
import cn.veryai.arcreactor.exceptions.BaseException;
import cn.veryai.arcreactor.i18n.ErrorCode;
import cn.veryai.arcreactor.openstack.OpenStackClient;
import cn.veryai.arcreactor.service.InstanceQosService;
import cn.veryai.arcreactor.service.InstanceQueryService;
import cn.veryai.arcreactor.service.InstanceService;
import cn.veryai.arcreactor.vo.InstanceMutationResult;
import cn.veryai.arcreactor.vo.PortForwardingView;
import cn.veryai.arcreactor.vo.RespWrapper;
import cn.veryai.arcreactor.web.params.CreateUserForwardingParam;
import cn.veryai.arcreactor.web.params.UpdateInstanceQosParam;
import cn.veryai.arcreactor.web.params.UpdateInstanceRemarkParam;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CompletionStage;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.CurrentSecurityContext;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "实例管理", description = "创建、查询、重启和重建当前用户的实例，获取 VNC 地址，更新 QoS 并管理端口转发。")
@RestController
@RequestMapping("/api/v1/instances")
@RequiredArgsConstructor
public class InstanceController {
    private final InstanceService instanceService;
    private final InstanceQueryService instanceQueryService;
    private final InstanceQosService instanceQosService;
    private final OpenStackClient openStackClient;

    public record VNCURL(String url) {}

    @Operation(summary = "获取实例 VNC 地址", description = "获取当前用户实例的 noVNC 控制台地址。")
    @GetMapping("/{instanceId}/vnc")
    public CompletionStage<VNCURL> getVncUrl(
            @CurrentSecurityContext(expression = "authentication.name") String userId,
            @PathVariable("instanceId") String instanceId) {
        InstanceViewEntity instance = instanceQueryService.get(userId, instanceId);
        if (StringUtils.isBlank(instance.getOsNovaServerId())) {
            throw new BaseException(ErrorCode.INSTANCE_VNC_UNAVAILABLE);
        }
        OpenStackClient.ServerTarget target = new OpenStackClient.ServerTarget(
                instance.getClusterId(), instance.getOsProjectId(), instance.getRegionId());
        return openStackClient.getVncUrl(target, instance.getOsNovaServerId())
                .handle((url, error) -> {
                    if (error != null) throw new BaseException(ErrorCode.INSTANCE_VNC_UNAVAILABLE, error);
                    return new VNCURL(url);
                });
    }

    @Operation(summary = "修改实例备注", description = "修改当前用户的实例备注，传入空字符串可清空备注。")
    @PutMapping("/{instanceId}/remark")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void updateRemark(
            @CurrentSecurityContext(expression = "authentication.name") String userId,
            @PathVariable("instanceId") String instanceId,
            @Valid @RequestBody UpdateInstanceRemarkParam param) {
        instanceService.updateRemark(userId, instanceId, param.getRemark());
    }

    @Operation(
        summary = "查询实例端口转发",
        description = "查询实例的端口转发记录，过滤状态为 DELETED 的记录。SYSTEM 排在 USER 之前，同类型按内部端口升序排列。")
    @GetMapping("/{instanceId}/forwardings")
    public List<PortForwardingView> getForwardings(
            @CurrentSecurityContext(expression = "authentication.name") String userId,
            @PathVariable("instanceId") String instanceId) {
        return instanceQueryService.getForwardings(userId, instanceId).stream()
                .filter(forwarding -> forwarding.getPhase() != ForwardingClaim.Phase.DELETED)
                .map(PortForwardingView::from)
                .sorted(Comparator.comparing(PortForwardingView::getKind, Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(PortForwardingView::getInternalPort, Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
    }

    @Operation(
        summary = "重启实例",
        description = "提交当前用户实例的重启请求，后台执行重启操作。")
    @PostMapping("/{instanceId}/reboot")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public CompletionStage<InstanceMutationResult> rebootInstance(
            @CurrentSecurityContext(expression = "authentication.name") String userId,
            @PathVariable("instanceId") String instanceId) {
        return instanceService.reboot(userId, instanceId);
    }

    @Operation(
        summary = "重建实例",
        description = "提交当前用户实例的重建请求，后台执行重建操作。")
    @PostMapping("/{instanceId}/rebuild")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public CompletionStage<InstanceMutationResult> rebuildInstance(
            @CurrentSecurityContext(expression = "authentication.name") String userId,
            @PathVariable("instanceId") String instanceId) {
        return instanceService.rebuild(userId, instanceId);
    }

    @Operation(
        summary = "创建实例端口转发",
        description = "提交用户端口转发创建请求，后台分配外部端口并创建转发规则。")
    @PostMapping("/{instanceId}/forwardings")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public CompletionStage<InstanceMutationResult> createForwarding(
            @CurrentSecurityContext(expression = "authentication.name") String userId,
            @PathVariable("instanceId") String instanceId,
            @Valid @RequestBody CreateUserForwardingParam param) {
        return instanceService.createForwarding(userId, instanceId, param);
    }

    @Operation(
        summary = "删除实例端口转发",
        description = "提交指定端口转发的删除请求，后台清理转发规则及相应安全组规则。")
    @DeleteMapping("/{instanceId}/forwardings/{claimId}")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public CompletionStage<InstanceMutationResult> deleteForwarding(
            @CurrentSecurityContext(expression = "authentication.name") String userId,
            @PathVariable("instanceId") String instanceId,
            @PathVariable("claimId") String claimId) {
        return instanceService.deleteForwarding(userId, instanceId, claimId);
    }

    @Operation(
        summary = "更新实例 QoS",
        description = "更新当前用户 ACTIVE 实例的端口带宽。校验通过后，空更新直接返回成功，有变更时由后台执行更新和过期重置。")
    @PutMapping("/{instanceId}/qos")
    public CompletionStage<ResponseEntity<RespWrapper<InstanceMutationResult, Object>>> updateQos(
            @CurrentSecurityContext(expression = "authentication.name") String userId,
            @PathVariable("instanceId") String instanceId,
            @Valid @RequestBody UpdateInstanceQosParam param) {
        param.setSubPort(null);
        return instanceQosService.update(userId, instanceId, param).thenApply(result -> ResponseEntity
                .status(result.getOperationId() == null ? HttpStatus.OK : HttpStatus.ACCEPTED)
                .body(RespWrapper.success(result)));
    }
}
