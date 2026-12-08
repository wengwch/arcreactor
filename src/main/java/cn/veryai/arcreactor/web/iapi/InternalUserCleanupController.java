package cn.veryai.arcreactor.web.iapi;

import cn.veryai.arcreactor.service.UserCleanupService;
import cn.veryai.arcreactor.vo.UserCleanupView;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.concurrent.CompletionStage;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "内部用户资源清理", description = "服务客户端通过路径参数 userId 指定目标应用用户，提交或查询其资源清理任务。")
@RestController
@RequestMapping("/iapi/v1/users/{userId}/cleanup")
@RequiredArgsConstructor
public class InternalUserCleanupController {
    private final UserCleanupService userCleanupService;

    @Operation(
        summary = "清理用户资源",
        description = "提交指定用户的网络、共享存储和项目清理请求，返回当前清理进度。")
    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    public CompletionStage<UserCleanupView> cleanup(
            @PathVariable("userId") String userId) {
        return userCleanupService.cleanup(userId);
    }

    @Operation(
        summary = "查询资源清理进度",
        description = "从 UserActor 查询当前清理阶段、正在处理的资源、剩余资源数量和失败信息。")
    @GetMapping
    public CompletionStage<UserCleanupView> get(
            @PathVariable("userId") String userId) {
        return userCleanupService.getCleanup(userId);
    }
}
