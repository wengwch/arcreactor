package cn.veryai.arcreactor.web.iapi;

import cn.veryai.arcreactor.service.RentalPriceRuleService;
import cn.veryai.arcreactor.vo.RentalPriceRuleView;
import cn.veryai.arcreactor.web.params.SaveRentalPriceRuleParam;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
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

@Tag(name = "内部租赁时段价格管理", description = "每条规则可同时设置小时、日、周和月租折扣，各周期独立取最低价。")
@RestController
@RequestMapping("/iapi/v1/rental-price-rules")
@RequiredArgsConstructor
public class InternalRentalPriceRuleController {
    private final RentalPriceRuleService service;

    @Operation(summary = "创建时段价格规则", description = "折扣率省略或传 null 时默认为 1。跨午夜时段也只创建并返回一条规则。")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public RentalPriceRuleView create(@Valid @RequestBody SaveRentalPriceRuleParam param) {
        return service.create(param);
    }

    @Operation(summary = "查询规则列表", description = "可按启用开关筛选。按机型筛选时同时返回该机型规则和全局规则。")
    @GetMapping
    public List<RentalPriceRuleView> list(
            @RequestParam(name = "hypervisorTypeId", required = false) @Size(min = 1, max = 255) String typeId,
            @RequestParam(name = "enabled", required = false) Boolean enabled) {
        return service.list(typeId, enabled);
    }

    @Operation(summary = "查询单条时段价格规则")
    @GetMapping("/{id}")
    public RentalPriceRuleView get(@PathVariable("id") String id) {
        return service.get(id);
    }

    @Operation(summary = "修改时段价格规则", description = "按原 ID 保存完整配置。通过 enabled 启停规则，省略或传 null 的折扣率重置为 1。")
    @PutMapping("/{id}")
    public RentalPriceRuleView update(@PathVariable("id") String id,
                                      @Valid @RequestBody SaveRentalPriceRuleParam param) {
        return service.update(id, param);
    }

    @Operation(summary = "删除时段价格规则", description = "按 ID 永久删除规则，已保存支付快照的订单保留原成交价。")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable("id") String id) {
        service.delete(id);
    }
}
