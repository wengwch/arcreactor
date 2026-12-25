package cn.veryai.arcreactor.web.iapi;

import cn.veryai.arcreactor.actor.fip.model.FloatingIpState.Status;
import cn.veryai.arcreactor.entity.FloatingIpEntity;
import cn.veryai.arcreactor.service.FloatingIpService;
import cn.veryai.arcreactor.vo.PortUsage;
import cn.veryai.arcreactor.web.params.SaveFloatingIpParam;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.ResponseStatus;

@Tag(name = "内部浮动 IP 管理", description = "创建、启用、禁用和销毁浮动 IP，查询其当前状态。")
@RestController
@RequestMapping("/iapi/v1/floating-ips")
@RequiredArgsConstructor
public class InternalFloatingIpController {
    private final FloatingIpService floatingIpService;

    @Operation(summary = "查询所有浮动 IP", description = "可按区域和状态筛选；不传筛选条件时包含已销毁记录。")
    @GetMapping
    public List<FloatingIpEntity> list(
            @RequestParam(name = "regionId", required = false) @Size(max = 255) String regionId,
            @RequestParam(name = "status", required = false) Status status) {
        return floatingIpService.list(regionId, status);
    }

    @Operation(
        summary = "创建浮动 IP",
        description = "创建浮动 IP 管理记录，并按配置初始化 OpenStack 资源。")
    @PostMapping
    public ResponseEntity<FloatingIpEntity> create(@Valid @RequestBody SaveFloatingIpParam param) {
        FloatingIpEntity entity = floatingIpService.create(param);
        return ResponseEntity.status(HttpStatus.CREATED).body(entity);
    }

    @Operation(
        summary = "启用浮动 IP",
        description = "提交指定浮动 IP 的启用请求。")
    @PutMapping("/{id}/enable")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void enable(@PathVariable("id") String id) {
        floatingIpService.enable(id);
    }

    @Operation(
        summary = "禁用浮动 IP",
        description = "提交指定浮动 IP 的禁用请求。")
    @PutMapping("/{id}/disable")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void disable(@PathVariable("id") String id) {
        floatingIpService.disable(id);
    }

    @Operation(
        summary = "删除浮动 IP",
        description = "提交指定浮动 IP 的删除请求，后台推进资源清理。")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void destroy(@PathVariable("id") String id) {
        floatingIpService.destroy(id);
    }

    @Operation(
        summary = "查询浮动 IP 状态",
        description = "查询登记表中已投影的浮动 IP 生命周期状态，包括已销毁状态。")
    @GetMapping("/{id}/status")
    public Status getStatus(@PathVariable("id") String id) {
        return floatingIpService.getStatus(id);
    }

    @Operation(
        summary = "查询浮动 IP 端口占用",
        description = "按内部浮动 IP ID 查询 Actor。result 包含端口总数、占用数、空闲数和 Base64 位图 portMask，"
                + "解码后位下标为公网端口号。Actor 未初始化或已销毁返回业务码 11804，等待回复失败或超时返回 11811。")
    @GetMapping("/{id}/port-usage")
    public PortUsage getPortUsage(@PathVariable("id") String id) {
        return floatingIpService.getPortUsage(id);
    }
}
