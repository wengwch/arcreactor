package cn.veryai.arcreactor.web.api;

import cn.veryai.arcreactor.service.ShareService;
import cn.veryai.arcreactor.vo.ShareView;
import cn.veryai.arcreactor.web.params.CreateShareParam;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.concurrent.CompletionStage;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.CurrentSecurityContext;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "用户共享存储", description = "创建并查询当前用户的共享存储。")
@RestController
@RequestMapping("/api/v1/me/shares")
@RequiredArgsConstructor
public class ShareController {
    private final ShareService shareService;

    @Operation(
        summary = "创建共享存储",
        description = "为当前用户准备区域项目并提交共享存储创建请求，返回当前创建状态。")
    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    public CompletionStage<ShareView> create(
            @CurrentSecurityContext(expression = "authentication.name") String userId,
            @Valid @RequestBody CreateShareParam param) {
        return shareService.create(userId, param);
    }

    @Operation(
        summary = "查询共享存储详情",
        description = "查询当前用户共享存储的创建状态、容量和挂载路径。")
    @GetMapping("/{shareId}")
    public CompletionStage<ShareView> get(
            @CurrentSecurityContext(expression = "authentication.name") String userId,
            @PathVariable("shareId") String shareId) {
        return shareService.get(userId, shareId);
    }
}
