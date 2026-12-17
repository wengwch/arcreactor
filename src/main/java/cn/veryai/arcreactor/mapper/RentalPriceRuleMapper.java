package cn.veryai.arcreactor.mapper;

import cn.veryai.arcreactor.entity.RentalPriceRuleEntity;
import java.time.Instant;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface RentalPriceRuleMapper {
    List<RentalPriceRuleEntity> findEffectiveRules(@Param("hypervisorTypeId") String hypervisorTypeId,
                                                    @Param("pricingAt") Instant pricingAt);

    List<RentalPriceRuleEntity> list(@Param("hypervisorTypeId") String hypervisorTypeId,
                                      @Param("enabled") Boolean enabled);

    RentalPriceRuleEntity findById(@Param("id") String id);

    RentalPriceRuleEntity findByIdForUpdate(@Param("id") String id);

    int insert(RentalPriceRuleEntity rule);

    int update(RentalPriceRuleEntity rule);

    int deleteById(@Param("id") String id);
}
