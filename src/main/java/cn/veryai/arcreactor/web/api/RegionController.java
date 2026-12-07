package cn.veryai.arcreactor.web.api;

import cn.veryai.arcreactor.entity.RegionEntity;
import cn.veryai.arcreactor.exceptions.BaseException;
import cn.veryai.arcreactor.i18n.ErrorCode;
import cn.veryai.arcreactor.service.RegionService;
import cn.veryai.arcreactor.vo.RegionView;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.Comparator;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "区域", description = "查询已启用的 OpenStack 区域。")
@RestController
@RequestMapping("/api/v1/regions")
@RequiredArgsConstructor
public class RegionController {
    private final RegionService service;

    @Operation(
        summary = "查询区域列表",
        description = "查询所有已启用的区域，按 orderIdx 升序排列。")
    @GetMapping
    public List<RegionView> list() {
        return service.list().stream()
                .filter(RegionEntity::isEnabled)
                .sorted(Comparator.comparingInt(RegionEntity::getOrderIdx))
                .map(RegionView::from)
                .toList();
    }

    @Operation(
        summary = "查询区域详情",
        description = "按 ID 查询已启用的区域。")
    @GetMapping("/{id}")
    public RegionView get(@PathVariable("id") String id) {
        RegionEntity region = service.get(id);
        if (!region.isEnabled()) {
            throw new BaseException(ErrorCode.REGION_NOT_FOUND);
        }
        return RegionView.from(region);
    }
}
