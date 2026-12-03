package cn.veryai.arcreactor.web.api;

import cn.veryai.arcreactor.service.LeaseService;
import cn.veryai.arcreactor.vo.OrderView;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.concurrent.CompletionStage;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.CurrentSecurityContext;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "订单查询", description = "查询当前用户的订单支付和结算状态。")
@RestController
@RequestMapping("/api/v1/orders")
@RequiredArgsConstructor
public class OrderController {
    private final LeaseService leaseService;

    @Operation(
        summary = "查询订单详情",
        description = "查询当前用户订单的金额、支付阶段、结算信息、错误原因，以及租期的开始时间、约定到期时间和实际结束时间。")
    @GetMapping("/{orderId}")
    public CompletionStage<OrderView> getOrder(
            @CurrentSecurityContext(expression = "authentication.name") String userId,
            @PathVariable("orderId") String orderId) {
        return leaseService.getOrder(userId, orderId);
    }
}
