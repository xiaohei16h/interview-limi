package com.example.logistics.repository;

import com.example.logistics.entity.ShipFeeRule;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ShipFeeRuleRepository extends JpaRepository<ShipFeeRule, Long> {

    Optional<ShipFeeRule> findFirstByChannelIdAndTargetCountryAndWeightLowerGLessThanEqualAndWeightUpperGGreaterThan(
            Long channelId,
            String targetCountry,
            Double weightLowerG,
            Double weightUpperG
    );
}
