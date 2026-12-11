package cn.veryai.arcreactor.web.api;

import cn.veryai.arcreactor.actor.lease.model.LeaseState;
import cn.veryai.arcreactor.exceptions.BaseException;
import cn.veryai.arcreactor.i18n.ErrorCode;
import cn.veryai.arcreactor.service.LeaseService;
import cn.veryai.arcreactor.vo.LeaseView;
import cn.veryai.arcreactor.vo.OrderView;
import cn.veryai.arcreactor.vo.RespWrapper;
import cn.veryai.arcreactor.web.LeaseResponses;
import cn.veryai.arcreactor.web.params.ChangeRenewalPlanParam;
import cn.veryai.arcreactor.web.params.ConfigureAutoRenewParam;
import cn.veryai.arcreactor.web.params.CreateLeaseParam;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CompletionStage;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.CurrentSecurityContext;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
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
        param.setUserId(userId);
        param.getInstance().setHostname(null);
        return leaseService.create(param);
    }

    @Operation(
        summary = "查询租约详情",
        description = "查询当前用户租约的状态、租期序号、续租方案、结算状态及关联实例信息。")
    @GetMapping("/{leaseId}")
    public LeaseView.WithInstance getLease(
            @CurrentSecurityContext(expression = "authentication.name") String userId,
            @PathVariable("leaseId") String leaseId) {
        return leaseService.getWithInstance(userId, leaseId);
    }

    @Operation(
        summary = "查询租约订单列表",
        description = "查询当前用户指定租约的全部订单，包含支付、结算状态和租期信息，按订单创建时间倒序排列。")
    @GetMapping("/{leaseId}/orders")
    public List<OrderView> listOrders(
            @CurrentSecurityContext(expression = "authentication.name") String userId,
            @PathVariable("leaseId") String leaseId) {
        return leaseService.listOrders(userId, leaseId);
    }

    @Operation(
        summary = "查询租约列表",
        description = "按更新时间查询当前用户的租约及关联实例，时间统一使用 ISO 8601 UTC 格式（如 2026-12-11T08:00:00.000Z），兼容带 UTC 偏移量的 ISO 8601 时间。包含开始时间，截止到结束时间之前。最多查询一年，terminated=true 查询已终止租约，terminated=false 查询其余阶段（含 TERMINATING），省略 terminated 查询全部。结果按创建时间倒序排列。")
    @GetMapping
    public List<LeaseView.WithInstance> listLeases(
            @CurrentSecurityContext(expression = "authentication.name") String userId,
            @RequestParam(name = "startTime", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant startTime,
            @RequestParam(name = "endTime", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant endTime,
            @RequestParam(name = "terminated", required = false) Boolean terminated) {
        Instant end = endTime == null ? Instant.now() : endTime;
        Instant earliestStart = end.atZone(ZoneOffset.UTC).minusYears(1).toInstant();
        Instant start = startTime == null ? earliestStart : startTime;
        if (start.isBefore(earliestStart)) {
            throw new BaseException(ErrorCode.LEASE_QUERY_RANGE_TOO_LONG);
        }
        if (!start.isBefore(end)) {
            throw new BaseException(ErrorCode.BAD_REQUEST);
        }

        List<LeaseState.Phase> phases = null;
        if (terminated != null) {
            phases = terminated ? List.of(LeaseState.Phase.TERMINATED)
                    : Arrays.stream(LeaseState.Phase.values())
                            .filter(value -> value != LeaseState.Phase.TERMINATED).toList();
        }
        return leaseService.listWithInstances(userId, start, end, phases).stream()
                .sorted(Comparator.comparing(
                        (LeaseView.WithInstance view) -> view.getLease().getCreatedAt(),
                        Comparator.reverseOrder()))
                .toList();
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
