package cn.veryai.arcreactor.vo;

import cn.veryai.arcreactor.entity.ImageCategoryEntity;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class ImageCategoryView {
    private String id;
    private String name;
    private String distro;
    private String version;

    public static ImageCategoryView from(ImageCategoryEntity category) {
        return new ImageCategoryView(category.getId(), category.getName(), category.getDistro(), category.getVersion());
    }
}
