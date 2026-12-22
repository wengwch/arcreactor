package cn.veryai.arcreactor.web.api;

import cn.veryai.arcreactor.entity.ImageCategoryEntity;
import cn.veryai.arcreactor.service.ImageCategoryService;
import cn.veryai.arcreactor.vo.ImageCategoryView;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.CurrentSecurityContext;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "镜像分类", description = "查询可供实例创建使用的镜像分类。")
@RestController
@RequestMapping("/api/v1/image-categories")
@RequiredArgsConstructor
public class ImageCategoryController {
    private final ImageCategoryService service;

    @Operation(
        summary = "查询镜像分类列表",
        description = "按宿主机类型查询已启用的镜像分类，仅返回用户白名单为空或包含当前认证用户的分类。")
    @GetMapping
    public List<ImageCategoryView> list(
            @RequestParam("hypervisorTypeId") @NotBlank @Size(max = 255) String hypervisorTypeId,
            @CurrentSecurityContext(expression = "authentication.name") String userId) {
        return service.list().stream()
                .filter(ImageCategoryEntity::isEnabled)
                .filter(category -> category.getHypervisorTypeIds().isEmpty()
                        || category.getHypervisorTypeIds().contains(hypervisorTypeId))
                .filter(category -> category.getUserWhitelist().isEmpty()
                        || category.getUserWhitelist().contains(userId))
                .map(ImageCategoryView::from)
                .toList();
    }

}
