package com.codepath.gamification.domain.repository;

import com.codepath.gamification.domain.model.CourseAuctionBidEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CourseAuctionBidRepository extends JpaRepository<CourseAuctionBidEntity, UUID> {

    Optional<CourseAuctionBidEntity> findFirstByAuctionIdAndStatusOrderByAmountCoinsDesc(UUID auctionId, String status);

    List<CourseAuctionBidEntity> findByAuctionIdOrderByAmountCoinsDesc(UUID auctionId);
}
