package cn.veryai.arcreactor.web.iapi;

import cn.veryai.arcreactor.actor.lease.model.LeaseState;
import cn.veryai.arcreactor.service.LeaseService;
import cn.veryai.arcreactor.vo.LeaseView;
import cn.veryai.arcreactor.vo.RespWrapper;
import cn.veryai.arcreactor.web.LeaseResponses;
import cn.veryai.arcreactor.web.params.ChangeRenewalPlanParam;
import cn.veryai.arcreactor.web.params.ConfigureAutoRenewParam;
import cn.veryai.arcreactor.web.params.CreateLeaseParam;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.concurrent.CompletionStage;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "内部租约管理", description = "通过查询参数 userId 指定租约所有者，创建、查询和管理其租约。")
@RestController
@RequestMapping("/iapi/v1/leases")
@RequiredArgsConstructor
public class InternalLeaseController {
    private final LeaseService leaseService;

    @Operation(summary = "创建租约", description = "为指定用户创建租约，异步推进首期订单支付和实例交付。")
    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    public CompletionStage<LeaseView.Created> createLease(
            @RequestParam("userId") String userId, @Valid @RequestBody CreateLeaseParam param) {
        param.setUserId(userId);
        return leaseService.create(param);
    }

    @Operation(summary = "查询租约详情")
    @GetMapping("/{leaseId}")
    public LeaseView getLease(
            @RequestParam("userId") String userId, @PathVariable("leaseId") String leaseId) {
        return leaseService.get(userId, leaseId);
    }

    @Operation(summary = "查询租约列表", description = "userId 可选；不传时查询所有用户的租约，可按租约阶段筛选。")
    @GetMapping
    public List<LeaseView> listLeases(
            @RequestParam(name = "userId", required = false) String userId,
            @RequestParam(name = "phase", required = false) LeaseState.Phase phase) {
        return leaseService.listInternal(userId, phase);
    }

    @Operation(summary = "修改续租方案")
    @PutMapping("/{leaseId}/renewal-plan")
    public CompletionStage<ResponseEntity<RespWrapper<LeaseView.Mutation, Object>>> changeRenewalPlan(
            @RequestParam("userId") String userId, @PathVariable("leaseId") String leaseId,
            @Valid @RequestBody ChangeRenewalPlanParam param) {
        return leaseService.changeRenewalPlan(userId, leaseId, param).thenApply(LeaseResponses::mutation);
    }

    @Operation(summary = "配置自动续租")
    @PutMapping("/{leaseId}/auto-renew")
    public CompletionStage<ResponseEntity<RespWrapper<LeaseView.Mutation, Object>>> configureAutoRenew(
            @RequestParam("userId") String userId, @PathVariable("leaseId") String leaseId,
            @RequestBody ConfigureAutoRenewParam param) {
        return leaseService.configureAutoRenew(userId, leaseId, param).thenApply(LeaseResponses::mutation);
    }

    @Operation(summary = "手动续租", description = "提交续租请求，返回是否受理及当前租约状态。")
    @PostMapping("/{leaseId}/renew")
    public CompletionStage<ResponseEntity<RespWrapper<LeaseView.Mutation, Object>>> renewLease(
            @RequestParam("userId") String userId, @PathVariable("leaseId") String leaseId) {
        return leaseService.renew(userId, leaseId).thenApply(LeaseResponses::mutation);
    }

    @Operation(summary = "恢复租约", description = "为暂停的租约提交恢复请求，重新检查实例和结算状态后推进购买流程。")
    @PostMapping("/{leaseId}/resume")
    public CompletionStage<ResponseEntity<RespWrapper<LeaseView.Mutation, Object>>> resumeLease(
            @RequestParam("userId") String userId, @PathVariable("leaseId") String leaseId) {
        return leaseService.resume(userId, leaseId).thenApply(LeaseResponses::mutation);
    }

    @Operation(summary = "退租", description = "提交租约终止请求，后台推进订单结算和实例资源清理。")
    @PostMapping("/{leaseId}/terminate")
    public CompletionStage<ResponseEntity<RespWrapper<LeaseView.Mutation, Object>>> terminateLease(
            @RequestParam("userId") String userId, @PathVariable("leaseId") String leaseId) {
        return leaseService.terminate(userId, leaseId).thenApply(LeaseResponses::mutation);
    }
}
