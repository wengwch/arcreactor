package cn.veryai.arcreactor.web.iapi;

import cn.veryai.arcreactor.entity.TrialVoucherEntity;
import cn.veryai.arcreactor.service.TrialVoucherService;
import cn.veryai.arcreactor.web.params.CreateTrialVoucherParam;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "内部体验券管理", description = "为指定用户发放、查询和禁用 GPU 体验券。")
@RestController
@RequestMapping("/iapi/v1/trial-vouchers")
@RequiredArgsConstructor
public class InternalTrialVoucherController {
    private final TrialVoucherService service;

    @Operation(summary = "发放体验券", description = "为请求体中 userId 指定的用户创建体验券。")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public TrialVoucherEntity create(@Valid @RequestBody CreateTrialVoucherParam param) {
        return service.create(param);
    }

    @Operation(summary = "查询体验券列表", description = "userId 可选；不传时查询所有用户的体验券，可按有效状态筛选。")
    @GetMapping
    public List<TrialVoucherEntity> list(
            @RequestParam(name = "userId", required = false) String userId,
            @RequestParam(name = "status", required = false) TrialVoucherEntity.Status status) {
        return service.listInternal(userId, status);
    }

    @Operation(summary = "查询指定用户的体验券详情")
    @GetMapping("/{id}")
    public TrialVoucherEntity get(
            @PathVariable("id") String id, @RequestParam("userId") String userId) {
        return service.get(userId, id);
    }

    @Operation(summary = "禁用体验券", description = "禁用指定用户尚未使用且仍在有效期内的体验券。")
    @PostMapping("/{id}/disable")
    public TrialVoucherEntity disable(
            @PathVariable("id") String id, @RequestParam("userId") String userId) {
        return service.disable(userId, id);
    }
}
