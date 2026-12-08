package cn.veryai.arcreactor.vo;

import cn.veryai.arcreactor.entity.ImageCategoryEntity;

public record ImageCategoryView(String id, String name, String distro, String version) {
    public static ImageCategoryView from(ImageCategoryEntity category) {
        return new ImageCategoryView(category.getId(), category.getName(), category.getDistro(), category.getVersion());
    }
}
