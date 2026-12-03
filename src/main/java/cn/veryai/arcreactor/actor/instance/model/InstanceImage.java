package cn.veryai.arcreactor.actor.instance.model;

import com.fasterxml.jackson.annotation.JsonAlias;
import java.io.Serializable;

/** Local catalog identity and display name captured when an image is selected. */
public record InstanceImage(
    @JsonAlias("categoryId") String imageCategoryId, String imageId, String imageName) implements Serializable {}
