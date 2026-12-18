package cn.veryai.arcreactor.web.api;

import cn.veryai.arcreactor.service.GpuTypeService;
import cn.veryai.arcreactor.vo.GpuTypeView;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "GPU 类型", description = "查询 GPU 类型及其硬件规格。")
@RestController
@RequestMapping("/api/v1/gpu-types")
@RequiredArgsConstructor
public class GpuTypeController {
    private final GpuTypeService service;

    @Operation(summary = "查询 GPU 类型列表", description = "可按 madeInChina 筛选 GPU 类型，省略时不限，按名称和 ID 升序排列。")
    @GetMapping
    public List<GpuTypeView> list(
            @RequestParam(value = "madeInChina", required = false) Boolean madeInChina) {
        return service.list(madeInChina).stream().map(GpuTypeView::from).toList();
    }
}
