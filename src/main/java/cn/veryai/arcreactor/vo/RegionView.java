package cn.veryai.arcreactor.vo;

import cn.veryai.arcreactor.entity.RegionEntity;

public record RegionView(String id, String name, String desc, boolean enabled) {
    public static RegionView from(RegionEntity region) {
        return new RegionView(region.getId(), region.getName(), region.getDesc(), region.isEnabled());
    }
}
