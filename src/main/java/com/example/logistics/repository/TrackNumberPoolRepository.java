package com.example.logistics.repository;

import com.example.logistics.entity.TrackNumberPool;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface TrackNumberPoolRepository extends JpaRepository<TrackNumberPool, Long> {

    Optional<TrackNumberPool> findFirstByChannelIdAndAllocatedFalseOrderByIdAsc(Long channelId);

    Optional<TrackNumberPool> findByTrackNumber(String trackNumber);
}
