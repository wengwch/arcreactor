package cn.veryai.arcreactor.web.api;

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
import org.springframework.security.core.annotation.CurrentSecurityContext;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "租约管理", description = "创建和查询当前用户的租约，修改续租方案和自动续租设置。")
@RestController
@RequestMapping("/api/v1/leases")
@RequiredArgsConstructor
public class LeaseController {
    private final LeaseService leaseService;

    @Operation(
        summary = "创建租约",
        description = "为当前用户创建租约，异步推进首期订单支付和实例交付。")
    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    public CompletionStage<LeaseView.Created> createLease(
            @CurrentSecurityContext(expression = "authentication.name") String userId,
            @Valid @RequestBody CreateLeaseParam param) {
        param.instance().setUserId(userId);
        return leaseService.create(param);
    }

    @Operation(
        summary = "查询租约详情",
        description = "查询当前用户租约的生命周期状态、租期、续租方案及待处理订单。")
    @GetMapping("/{leaseId}")
    public CompletionStage<LeaseView> getLease(
            @CurrentSecurityContext(expression = "authentication.name") String userId,
            @PathVariable("leaseId") String leaseId) {
        return leaseService.get(userId, leaseId);
    }

    @Operation(
        summary = "查询租约列表",
        description = "查询当前用户的租约列表及其当前状态。")
    @GetMapping
    public List<LeaseView> listLeases(
            @CurrentSecurityContext(expression = "authentication.name") String userId) {
        return leaseService.list(userId);
    }

    @Operation(
        summary = "修改续租方案",
        description = "修改后续租期使用的续租方案，返回是否受理及当前租约状态。")
    @PutMapping("/{leaseId}/renewal-plan")
    public CompletionStage<ResponseEntity<RespWrapper<LeaseView.Mutation, Object>>> changeRenewalPlan(
            @CurrentSecurityContext(expression = "authentication.name") String userId,
            @PathVariable("leaseId") String leaseId, @Valid @RequestBody ChangeRenewalPlanParam param) {
        return leaseService.changeRenewalPlan(userId, leaseId, param).thenApply(LeaseResponses::mutation);
    }

    @Operation(
        summary = "配置自动续租",
        description = "开启或关闭租约的自动续租，返回是否受理及当前租约状态。")
    @PutMapping("/{leaseId}/auto-renew")
    public CompletionStage<ResponseEntity<RespWrapper<LeaseView.Mutation, Object>>> configureAutoRenew(
            @CurrentSecurityContext(expression = "authentication.name") String userId,
            @PathVariable("leaseId") String leaseId, @RequestBody ConfigureAutoRenewParam param) {
        return leaseService.configureAutoRenew(userId, leaseId, param).thenApply(LeaseResponses::mutation);
    }
}
