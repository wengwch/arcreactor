package cn.veryai.arcreactor.web.iapi;

import cn.veryai.arcreactor.entity.ImageEntity;
import cn.veryai.arcreactor.service.ImageService;
import cn.veryai.arcreactor.web.params.SaveImageParam;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "内部镜像管理", description = "供内部管理使用的镜像配置接口。")
@RestController
@RequestMapping("/iapi/v1/images")
@RequiredArgsConstructor
public class InternalImageController {
    private final ImageService service;

    @Operation(
        summary = "创建镜像",
        description = "新增镜像配置并返回创建结果。")
    @PostMapping
    public ResponseEntity<ImageEntity> create(@Valid @RequestBody SaveImageParam param) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(param));
    }

    @Operation(
        summary = "查询镜像列表",
        description = "查询已配置的镜像列表，支持按区域和镜像分类筛选，并兼容旧的分类筛选方式。")
    @GetMapping
    public List<ImageEntity> list(
            @RequestParam(value = "regionId", required = false) String regionId,
            @RequestParam(value = "imageCategoryId", required = false) String imageCategoryId,
            @RequestParam(value = "categoryId", required = false) String legacyCategoryId) {
        return service.list(regionId, imageCategoryId != null ? imageCategoryId : legacyCategoryId);
    }

    @Operation(
        summary = "查询镜像详情",
        description = "查询指定镜像的配置详情。")
    @GetMapping("/{id}")
    public ImageEntity get(@PathVariable("id") String id) {
        return service.get(id);
    }

    @Operation(
        summary = "更新镜像",
        description = "更新指定镜像的配置并返回更新结果。")
    @PutMapping("/{id}")
    public ImageEntity update(@PathVariable("id") String id, @Valid @RequestBody SaveImageParam param) {
        return service.update(id, param);
    }

    @Operation(
        summary = "删除镜像",
        description = "删除指定的镜像配置。")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable("id") String id) {
        service.delete(id);
    }
}
