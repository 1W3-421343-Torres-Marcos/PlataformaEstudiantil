package com.codepath.gamification.domain.service;

import com.codepath.gamification.domain.model.CourseAuctionBidEntity;
import com.codepath.gamification.domain.model.CourseAuctionEntity;
import com.codepath.gamification.domain.model.CourseGamificationConfigEntity;
import com.codepath.gamification.domain.model.CourseStudentWalletEntity;
import com.codepath.gamification.domain.model.StudentCourseEquipmentEntity;
import com.codepath.gamification.domain.model.WalletLedgerEntity;
import com.codepath.gamification.domain.repository.CourseAuctionBidRepository;
import com.codepath.gamification.domain.repository.CourseAuctionRepository;
import com.codepath.gamification.domain.repository.CourseGamificationConfigRepository;
import com.codepath.gamification.domain.repository.CourseStudentWalletRepository;
import com.codepath.gamification.domain.repository.StudentCourseEquipmentRepository;
import com.codepath.gamification.domain.repository.WalletLedgerRepository;
import com.codepath.gamification.infrastructure.cache.ParameterCacheReader;
import com.codepath.gamification.infrastructure.ws.AuctionWebSocketHub;
import com.codepath.gamification.messaging.GamificationEventPublisher;
import com.codepath.gamification.security.AuthenticatedUser;
import com.codepath.gamification.security.Role;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Subastas atomicas aisladas por curso con bloqueo pesimista sobre coins (RF-INT-04..06).
 * Prohibe retirar o bajar pujas; libera inmediatamente al postor superado o ante cancelacion.
 */
@Service
public class AuctionService {

    private final CourseAuctionRepository auctionRepository;
    private final CourseAuctionBidRepository bidRepository;
    private final CourseStudentWalletRepository walletRepository;
    private final WalletLedgerRepository ledgerRepository;
    private final CourseGamificationConfigRepository courseConfigRepository;
    private final StudentCourseEquipmentRepository equipmentRepository;
    private final ParameterCacheReader parameterCacheReader;
    private final GamificationEventPublisher eventPublisher;
    private final AuctionWebSocketHub wsHub;
    private final ObjectMapper objectMapper;

    public AuctionService(
            CourseAuctionRepository auctionRepository,
            CourseAuctionBidRepository bidRepository,
            CourseStudentWalletRepository walletRepository,
            WalletLedgerRepository ledgerRepository,
            CourseGamificationConfigRepository courseConfigRepository,
            StudentCourseEquipmentRepository equipmentRepository,
            ParameterCacheReader parameterCacheReader,
            GamificationEventPublisher eventPublisher,
            AuctionWebSocketHub wsHub,
            ObjectMapper objectMapper
    ) {
        this.auctionRepository = auctionRepository;
        this.bidRepository = bidRepository;
        this.walletRepository = walletRepository;
        this.ledgerRepository = ledgerRepository;
        this.courseConfigRepository = courseConfigRepository;
        this.equipmentRepository = equipmentRepository;
        this.parameterCacheReader = parameterCacheReader;
        this.eventPublisher = eventPublisher;
        this.wsHub = wsHub;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public AuctionView createAuction(UUID courseId, CreateAuctionCommand cmd, AuthenticatedUser actor) {
        requireStaff(courseId, actor);
        String itemType = cmd.itemType() == null ? "" : cmd.itemType().trim().toUpperCase();
        if (!"EXTRA_LIFE".equals(itemType) && !"LIFE_SHIELD".equals(itemType)) {
            throw DomainException.badRequest("INVALID_AUCTION_ITEM", "Tipo de item invalido (EXTRA_LIFE o LIFE_SHIELD).");
        }
        String title = cmd.title() == null ? "" : cmd.title().trim();
        if (title.length() < 3) {
            throw DomainException.badRequest("INVALID_AUCTION_TITLE", "El titulo debe tener al menos 3 caracteres.");
        }
        Instant now = Instant.now();
        int durationMinutes = cmd.durationMinutes() > 0 ? Math.min(cmd.durationMinutes(), 10080) : 60;
        Instant endsAt = cmd.endsAt() != null ? cmd.endsAt() : now.plusSeconds(durationMinutes * 60L);
        if (!endsAt.isAfter(now)) {
            throw DomainException.badRequest("INVALID_AUCTION_END", "La fecha de cierre debe ser futura.");
        }
        CourseAuctionEntity saved = auctionRepository.save(CourseAuctionEntity.open(
                courseId, actor.userId(), itemType, title, cmd.description(),
                Math.max(1, cmd.minBidCoins()), endsAt, now
        ));
        AuctionView view = AuctionView.from(saved);
        wsHub.broadcastCourseUpdate(courseId, Map.of("type", "AUCTION_CREATED", "payload", view));
        return view;
    }

    @Transactional(readOnly = true)
    public List<AuctionView> listAuctions(UUID courseId) {
        return auctionRepository.findByCourseIdOrderByCreatedAtDesc(courseId).stream()
                .map(AuctionView::from)
                .toList();
    }

    @Transactional
    public AuctionView placeBid(UUID courseId, UUID auctionId, int amountCoins, AuthenticatedUser actor) {
        if (actor.role() != Role.ALUMNO) {
            throw DomainException.forbidden("STUDENT_BID_ONLY", "Solo alumnos pueden pujar en subastas.");
        }
        Instant now = Instant.now();
        CourseAuctionEntity auction = auctionRepository.findByIdAndCourseIdForUpdate(auctionId, courseId)
                .orElseThrow(() -> DomainException.notFound("AUCTION_NOT_FOUND", "Subasta no encontrada en este curso."));
        if (!"OPEN".equals(auction.getStatus())) {
            throw DomainException.conflict("AUCTION_NOT_OPEN", "La subasta ya no se encuentra abierta.");
        }
        if (!auction.getEndsAt().isAfter(now)) {
            throw DomainException.conflict("AUCTION_EXPIRED", "La subasta ya supero su horario de cierre.");
        }
        if (amountCoins < auction.getMinBidCoins() || amountCoins <= auction.getHighestBidCoins()) {
            throw DomainException.conflict(
                    "BID_MUST_EXCEED_CURRENT",
                    "No se permite bajar ni retirar pujas: la nueva oferta debe superar la actual."
            );
        }

        UUID prevLeaderId = auction.getHighestBidderUserId();
        int prevAmount = auction.getHighestBidCoins();
        boolean sameLeader = actor.userId().equals(prevLeaderId);

        CourseStudentWalletEntity bidderWallet;
        CourseStudentWalletEntity prevWallet = null;

        if (sameLeader || prevLeaderId == null) {
            bidderWallet = requireWalletForUpdate(courseId, actor.userId());
        } else {
            // Deterministic lock ordering by UUID to prevent deadlocks under concurrent bids.
            if (actor.userId().compareTo(prevLeaderId) < 0) {
                bidderWallet = requireWalletForUpdate(courseId, actor.userId());
                prevWallet = requireWalletForUpdate(courseId, prevLeaderId);
            } else {
                prevWallet = requireWalletForUpdate(courseId, prevLeaderId);
                bidderWallet = requireWalletForUpdate(courseId, actor.userId());
            }
        }

        int holdDelta = sameLeader ? (amountCoins - prevAmount) : amountCoins;
        if (bidderWallet.getAvailableCoins() < holdDelta) {
            throw DomainException.conflict("INSUFFICIENT_COINS", "Saldo disponible insuficiente en este curso.");
        }

        // Mark previous active hold released before storing the new leader hold.
        bidRepository.findFirstByAuctionIdAndStatusOrderByAmountCoinsDesc(auctionId, "ACTIVE_HOLD")
                .ifPresent(prevBid -> {
                    prevBid.markOutbidReleased();
                    bidRepository.save(prevBid);
                });

        if (!sameLeader && prevWallet != null && prevAmount > 0) {
            prevWallet.releaseHeldCoins(prevAmount, now);
            walletRepository.save(prevWallet);
            appendLedger(prevWallet, "AUCTION_BID_RELEASE", prevAmount, -prevAmount, auctionId, "OUTBID", now);
        }

        bidderWallet.holdCoinsForAuction(holdDelta, now);
        walletRepository.save(bidderWallet);
        appendLedger(bidderWallet, "AUCTION_BID_HOLD", -holdDelta, holdDelta, auctionId, sameLeader ? "RAISE_BID" : "NEW_BID", now);

        bidRepository.save(CourseAuctionBidEntity.hold(auctionId, courseId, actor.userId(), amountCoins, now));
        auction.updateLeader(actor.userId(), amountCoins);
        auctionRepository.save(auction);

        AuctionView view = AuctionView.from(auction);
        wsHub.broadcastCourseUpdate(courseId, Map.of("type", "AUCTION_BID", "payload", view));
        return view;
    }

    @Transactional
    public AuctionView closeAuction(UUID courseId, UUID auctionId, AuthenticatedUser actor) {
        if (actor != null) {
            requireStaff(courseId, actor);
        }
        return closeAuctionInternal(courseId, auctionId, Instant.now());
    }

    @Transactional
    public AuctionView cancelAuction(UUID courseId, UUID auctionId, AuthenticatedUser actor) {
        requireStaff(courseId, actor);
        Instant now = Instant.now();
        CourseAuctionEntity auction = auctionRepository.findByIdAndCourseIdForUpdate(auctionId, courseId)
                .orElseThrow(() -> DomainException.notFound("AUCTION_NOT_FOUND", "Subasta no encontrada."));
        if (!"OPEN".equals(auction.getStatus())) {
            throw DomainException.conflict("AUCTION_NOT_OPEN", "Solo se pueden cancelar subastas abiertas.");
        }

        bidRepository.findFirstByAuctionIdAndStatusOrderByAmountCoinsDesc(auctionId, "ACTIVE_HOLD")
                .ifPresent(activeBid -> {
                    CourseStudentWalletEntity wallet = requireWalletForUpdate(courseId, activeBid.getBidderUserId());
                    wallet.releaseHeldCoins(activeBid.getAmountCoins(), now);
                    walletRepository.save(wallet);
                    appendLedger(wallet, "AUCTION_CANCEL_RELEASE", activeBid.getAmountCoins(),
                            -activeBid.getAmountCoins(), auctionId, "CANCELLED", now);
                    activeBid.markCancelledReleased();
                    bidRepository.save(activeBid);
                });

        auction.cancel(now);
        auctionRepository.save(auction);
        eventPublisher.publishAuctionCancelled(courseId, auctionId);

        AuctionView view = AuctionView.from(auction);
        wsHub.broadcastCourseUpdate(courseId, Map.of("type", "AUCTION_CANCELLED", "payload", view));
        return view;
    }

    @Scheduled(fixedDelay = 15000)
    @Transactional
    public void closeExpiredAuctions() {
        Instant now = Instant.now();
        List<CourseAuctionEntity> expired = auctionRepository.findByStatusAndEndsAtBefore("OPEN", now);
        for (CourseAuctionEntity a : expired) {
            closeAuctionInternal(a.getCourseId(), a.getId(), now);
        }
    }

    private AuctionView closeAuctionInternal(UUID courseId, UUID auctionId, Instant now) {
        CourseAuctionEntity auction = auctionRepository.findByIdAndCourseIdForUpdate(auctionId, courseId)
                .orElseThrow(() -> DomainException.notFound("AUCTION_NOT_FOUND", "Subasta no encontrada."));
        if (!"OPEN".equals(auction.getStatus())) {
            throw DomainException.conflict("AUCTION_NOT_OPEN", "La subasta ya fue cerrada o cancelada.");
        }

        bidRepository.findFirstByAuctionIdAndStatusOrderByAmountCoinsDesc(auctionId, "ACTIVE_HOLD")
                .ifPresent(winningBid -> {
                    CourseStudentWalletEntity winnerWallet = requireWalletForUpdate(courseId, winningBid.getBidderUserId());
                    winnerWallet.captureHeldCoins(winningBid.getAmountCoins(), now);
                    WalletLedgerEntity ledger = appendLedger(winnerWallet, "AUCTION_WIN_CAPTURE", 0,
                            -winningBid.getAmountCoins(), auctionId, auction.getItemType(), now);

                    if ("EXTRA_LIFE".equals(auction.getItemType())) {
                        int maxLives = parameterCacheReader.getPar12LivesConfig().max();
                        if (winnerWallet.getCurrentLives() < maxLives) {
                            winnerWallet.purchaseExtraLife(0, now);
                        }
                    } else {
                        equipmentRepository.save(StudentCourseEquipmentEntity.createShield(
                                courseId, winnerWallet.getStudentUserId(), ledger.getId(), false, now
                        ));
                    }
                    walletRepository.save(winnerWallet);
                    winningBid.markWonCaptured();
                    bidRepository.save(winningBid);
                });

        auction.close(now);
        auctionRepository.save(auction);
        eventPublisher.publishAuctionClosed(
                courseId, auctionId, auction.getItemType(),
                auction.getWinnerUserId(), auction.getWinningBidCoins()
        );

        AuctionView view = AuctionView.from(auction);
        wsHub.broadcastCourseUpdate(courseId, Map.of("type", "AUCTION_CLOSED", "payload", view));
        return view;
    }

    private CourseStudentWalletEntity requireWalletForUpdate(UUID courseId, UUID userId) {
        return walletRepository.findByCourseIdAndStudentUserIdForUpdate(courseId, userId)
                .orElseThrow(() -> DomainException.conflict("WALLET_NOT_FOUND", "No tienes billetera en este curso."));
    }

    private void requireStaff(UUID courseId, AuthenticatedUser actor) {
        CourseGamificationConfigEntity cfg = courseConfigRepository.findById(courseId).orElse(null);
        if (cfg != null && "ARCHIVED".equalsIgnoreCase(cfg.getCourseStatus())) {
            throw DomainException.conflict("COURSE_ARCHIVED_READ_ONLY", "El curso esta archivado en modo solo lectura.");
        }
        if (actor.role() == Role.ADMIN) {
            return;
        }
        if (actor.role() != Role.PROFESOR || (cfg != null && cfg.getProfessorId() != null && !actor.userId().equals(cfg.getProfessorId()))) {
            throw DomainException.forbidden("AUCTION_STAFF_REQUIRED", "Solo el profesor titular o ADMIN pueden gestionar subastas.");
        }
    }

    private WalletLedgerEntity appendLedger(
            CourseStudentWalletEntity wallet,
            String entryType,
            int coinsDelta,
            int blockedDelta,
            UUID auctionId,
            String reason,
            Instant now
    ) {
        ObjectNode meta = objectMapper.createObjectNode();
        meta.put("reason", reason);
        return ledgerRepository.save(WalletLedgerEntity.append(
                wallet.getCourseId(),
                wallet.getStudentUserId(),
                UUID.randomUUID(),
                entryType,
                0,
                coinsDelta,
                blockedDelta,
                wallet.getTotalXp(),
                wallet.getAvailableCoins(),
                auctionId,
                meta,
                now
        ));
    }

    public record CreateAuctionCommand(
            String itemType,
            String title,
            String description,
            int minBidCoins,
            int durationMinutes,
            Instant endsAt
    ) {
    }

    public record AuctionView(
            UUID id,
            UUID courseId,
            String itemType,
            String title,
            String description,
            int minBidCoins,
            int highestBidCoins,
            UUID highestBidderUserId,
            String status,
            Instant endsAt,
            UUID winnerUserId,
            Integer winningBidCoins,
            Instant closedAt,
            Instant createdAt
    ) {
        public static AuctionView from(CourseAuctionEntity e) {
            return new AuctionView(
                    e.getId(), e.getCourseId(), e.getItemType(), e.getTitle(), e.getDescription(),
                    e.getMinBidCoins(), e.getHighestBidCoins(), e.getHighestBidderUserId(),
                    e.getStatus(), e.getEndsAt(), e.getWinnerUserId(), e.getWinningBidCoins(),
                    e.getClosedAt(), e.getCreatedAt()
            );
        }
    }
}
