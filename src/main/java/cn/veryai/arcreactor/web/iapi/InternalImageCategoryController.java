package cn.veryai.arcreactor.web.iapi;

import cn.veryai.arcreactor.entity.ImageCategoryEntity;
import cn.veryai.arcreactor.service.ImageCategoryService;
import cn.veryai.arcreactor.web.params.SaveImageCategoryParam;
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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "内部镜像分类管理", description = "供内部管理使用的镜像分类配置接口。")
@RestController
@RequestMapping("/iapi/v1/image-categories")
@RequiredArgsConstructor
public class InternalImageCategoryController {
    private final ImageCategoryService service;

    @Operation(
        summary = "创建镜像分类",
        description = "新增镜像分类配置并返回创建结果。")
    @PostMapping
    public ResponseEntity<ImageCategoryEntity> create(@Valid @RequestBody SaveImageCategoryParam param) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(param));
    }

    @Operation(
        summary = "查询镜像分类列表",
        description = "查询所有已配置的镜像分类，包括已禁用的分类。")
    @GetMapping
    public List<ImageCategoryEntity> list() {
        return service.list();
    }

    @Operation(
        summary = "更新镜像分类",
        description = "更新指定镜像分类的配置并返回更新结果。")
    @PutMapping("/{id}")
    public ImageCategoryEntity update(@PathVariable("id") String id,
                                      @Valid @RequestBody SaveImageCategoryParam param) {
        return service.update(id, param);
    }

    @Operation(
        summary = "删除镜像分类",
        description = "删除指定的镜像分类配置。")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable("id") String id) {
        service.delete(id);
    }
}
