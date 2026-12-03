package cn.veryai.arcreactor.web.iapi;

import cn.veryai.arcreactor.service.ShareService;
import cn.veryai.arcreactor.vo.ShareView;
import cn.veryai.arcreactor.web.params.CreateShareParam;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.concurrent.CompletionStage;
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

@Tag(name = "内部共享存储管理", description = "通过查询参数 userId 指定共享存储所有者。")
@RestController
@RequestMapping("/iapi/v1/shares")
@RequiredArgsConstructor
public class InternalShareController {
    private final ShareService shareService;

    @Operation(summary = "创建共享存储", description = "为指定用户提交共享存储创建请求，返回受理时的状态。")
    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    public CompletionStage<ShareView> createShare(
            @RequestParam("userId") String userId, @Valid @RequestBody CreateShareParam param) {
        return shareService.create(userId, param);
    }

    @Operation(summary = "查询共享存储详情", description = "按指定用户和逻辑 shareId 从数据库查询共享存储详情。")
    @GetMapping("/{shareId}")
    public ShareView getShare(
            @RequestParam("userId") String userId, @PathVariable("shareId") String shareId) {
        return shareService.get(userId, shareId);
    }
}
