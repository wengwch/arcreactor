package cn.veryai.arcreactor.vo;

import cn.veryai.arcreactor.entity.RegionEntity;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class RegionView {
    private String id;
    private String name;
    private String desc;
    private boolean enabled;

    public static RegionView from(RegionEntity region) {
        return new RegionView(region.getId(), region.getName(), region.getDesc(), region.isEnabled());
    }
}
