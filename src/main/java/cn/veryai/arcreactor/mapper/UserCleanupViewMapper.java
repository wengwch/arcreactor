package cn.veryai.arcreactor.mapper;

import cn.veryai.arcreactor.vo.UserCleanupView;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface UserCleanupViewMapper {
    UserCleanupView findByUser(@Param("userId") String userId);
}
