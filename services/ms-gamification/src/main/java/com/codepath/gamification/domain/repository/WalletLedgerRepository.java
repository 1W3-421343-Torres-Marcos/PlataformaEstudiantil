package com.codepath.gamification.domain.repository;

import com.codepath.gamification.domain.model.WalletLedgerEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface WalletLedgerRepository extends JpaRepository<WalletLedgerEntity, UUID> {

    List<WalletLedgerEntity> findByCourseIdAndStudentUserIdOrderByCreatedAtDesc(UUID courseId, UUID studentUserId);

    boolean existsByCourseIdAndStudentUserIdAndEntryType(UUID courseId, UUID studentUserId, String entryType);
}
