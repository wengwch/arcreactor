package cn.veryai.arcreactor.web.api;

import cn.veryai.arcreactor.entity.ImageCategoryEntity;
import cn.veryai.arcreactor.service.ImageCategoryService;
import cn.veryai.arcreactor.web.params.QueryImageCategoriesParam;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Tag(name = "镜像分类", description = "查询可供实例创建使用的镜像分类。")
@RestController
@RequestMapping("/api/v1/image-categories")
@RequiredArgsConstructor
public class ImageCategoryController {
    private final ImageCategoryService service;

    @Operation(
        summary = "查询镜像分类列表",
        description = "查询与指定宿主机类型关联的镜像分类。")
    @GetMapping
    public List<ImageCategoryEntity> list(@Valid @ModelAttribute QueryImageCategoriesParam param) {
        return service.list(param.getHypervisorTypeId());
    }

    @Operation(
        summary = "查询镜像分类详情",
        description = "查询指定镜像分类的系统版本、默认用户和关联配置。")
    @GetMapping("/{id}")
    public ImageCategoryEntity get(@PathVariable("id") String id) {
        return service.get(id);
    }
}
