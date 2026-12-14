package cn.veryai.arcreactor.mapper;

import cn.veryai.arcreactor.actor.user.model.ShareKind;
import cn.veryai.arcreactor.actor.user.model.UserShareState;
import cn.veryai.arcreactor.vo.ShareView;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface ShareViewMapper {
    ShareView findByUserAndId(@Param("userId") String userId, @Param("shareId") String shareId);

    List<ShareView> findAll(@Param("userId") String userId, @Param("regionId") String regionId,
                            @Param("kind") ShareKind kind, @Param("phase") UserShareState.Phase phase);
}
