package com.codepath.gamification.messaging;

import com.codepath.gamification.security.GatewayAuthFilter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.UUID;

@Component
public class GamificationEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(GamificationEventPublisher.class);

    public static final String ROUTING_WALLET_XP_UPDATED = "wallet.xp.updated";
    public static final String ROUTING_WALLET_LIVES_UPDATED = "wallet.lives.updated";
    public static final String ROUTING_RANKING_ZONE_CHANGED = "ranking.zone.changed";
    public static final String ROUTING_RANKING_P90_BORDER_UPDATED = "ranking.p90_border.updated";
    public static final String ROUTING_COURSE_GRADES_CONFIRMED = "course.grades.confirmed";
    public static final String ROUTING_BADGE_AWARDED = "badge.awarded";
    public static final String ROUTING_SHIELD_CONSUMED = "equipment.shield.consumed";
    public static final String ROUTING_AUCTION_CLOSED = "auction.closed";
    public static final String ROUTING_AUCTION_CANCELLED = "auction.cancelled";

    private final RabbitTemplate rabbitTemplate;
    private final String eventsExchange;

    public GamificationEventPublisher(
            RabbitTemplate rabbitTemplate,
            @Value("${app.messaging.events-exchange:codepath.events}") String eventsExchange
    ) {
        this.rabbitTemplate = rabbitTemplate;
        this.eventsExchange = eventsExchange;
    }

    public void publishWalletXpUpdated(
            UUID courseId,
            UUID studentUserId,
            int totalXp,
            int availableCoins,
            long walletVersion
    ) {
        String correlationId = MDC.get(GatewayAuthFilter.MDC_CORRELATION_ID);
        EventEnvelope envelope = EventEnvelope.of(ROUTING_WALLET_XP_UPDATED, correlationId, Map.of(
                "course_id", courseId.toString(),
                "user_id", studentUserId.toString(),
                "total_xp", totalXp,
                "available_coins", availableCoins,
                "wallet_version", walletVersion
        ));
        rabbitTemplate.convertAndSend(eventsExchange, ROUTING_WALLET_XP_UPDATED, envelope);
        log.info("Evento gamification publicado routingKey={} eventId={} courseId={} userId={}",
                ROUTING_WALLET_XP_UPDATED, envelope.event_id(), courseId, studentUserId);
    }

    public void publishWalletLivesUpdated(
            UUID courseId,
            UUID studentUserId,
            int currentLives,
            int maxLives,
            int historicalLivesLost,
            boolean recoveryRequired,
            long walletVersion
    ) {
        String correlationId = MDC.get(GatewayAuthFilter.MDC_CORRELATION_ID);
        EventEnvelope envelope = EventEnvelope.of(ROUTING_WALLET_LIVES_UPDATED, correlationId, Map.of(
                "course_id", courseId.toString(),
                "user_id", studentUserId.toString(),
                "current_lives", currentLives,
                "max_lives", maxLives,
                "historical_lives_lost", historicalLivesLost,
                "recovery_required", recoveryRequired,
                "wallet_version", walletVersion
        ));
        rabbitTemplate.convertAndSend(eventsExchange, ROUTING_WALLET_LIVES_UPDATED, envelope);
        log.info("Evento gamification publicado routingKey={} eventId={} courseId={} userId={} currentLives={} recoveryRequired={}",
                ROUTING_WALLET_LIVES_UPDATED, envelope.event_id(), courseId, studentUserId, currentLives, recoveryRequired);
    }

    public void publishRankingZoneChanged(
            UUID courseId,
            UUID studentUserId,
            String previousZone,
            String newZone,
            int position,
            int totalStudents
    ) {
        String correlationId = MDC.get(GatewayAuthFilter.MDC_CORRELATION_ID);
        EventEnvelope envelope = EventEnvelope.of(ROUTING_RANKING_ZONE_CHANGED, correlationId, Map.of(
                "course_id", courseId.toString(),
                "user_id", studentUserId.toString(),
                "previous_zone", previousZone,
                "new_zone", newZone,
                "position", position,
                "total_students", totalStudents
        ));
        rabbitTemplate.convertAndSend(eventsExchange, ROUTING_RANKING_ZONE_CHANGED, envelope);
        log.info("Evento gamification publicado routingKey={} eventId={} courseId={} userId={} {}->{}",
                ROUTING_RANKING_ZONE_CHANGED, envelope.event_id(), courseId, studentUserId, previousZone, newZone);
    }

    public void publishCourseGradesConfirmed(
            UUID courseId,
            UUID confirmedBy,
            int totalStudents,
            Map<String, Long> statusCounts,
            java.time.Instant confirmedAt
    ) {
        String correlationId = MDC.get(GatewayAuthFilter.MDC_CORRELATION_ID);
        EventEnvelope envelope = EventEnvelope.of(ROUTING_COURSE_GRADES_CONFIRMED, correlationId, Map.of(
                "course_id", courseId.toString(),
                "confirmed_by", confirmedBy.toString(),
                "total_students", totalStudents,
                "status_counts", statusCounts,
                "confirmed_at", confirmedAt.toString()
        ));
        rabbitTemplate.convertAndSend(eventsExchange, ROUTING_COURSE_GRADES_CONFIRMED, envelope);
        log.info("Evento gamification publicado routingKey={} eventId={} courseId={} totalStudents={}",
                ROUTING_COURSE_GRADES_CONFIRMED, envelope.event_id(), courseId, totalStudents);
    }

    public void publishBadgeAwarded(UUID courseId, UUID studentUserId, String badgeCode, String badgeName) {
        String correlationId = MDC.get(GatewayAuthFilter.MDC_CORRELATION_ID);
        EventEnvelope envelope = EventEnvelope.of(ROUTING_BADGE_AWARDED, correlationId, Map.of(
                "course_id", courseId.toString(),
                "user_id", studentUserId.toString(),
                "badge_code", badgeCode,
                "badge_name", badgeName != null ? badgeName : badgeCode
        ));
        rabbitTemplate.convertAndSend(eventsExchange, ROUTING_BADGE_AWARDED, envelope);
        log.info("Evento gamification publicado routingKey={} eventId={} courseId={} userId={} badge={}",
                ROUTING_BADGE_AWARDED, envelope.event_id(), courseId, studentUserId, badgeCode);
    }

    public void publishShieldConsumed(UUID courseId, UUID studentUserId, UUID equipmentId, UUID challengeId) {
        String correlationId = MDC.get(GatewayAuthFilter.MDC_CORRELATION_ID);
        EventEnvelope envelope = EventEnvelope.of(ROUTING_SHIELD_CONSUMED, correlationId, Map.of(
                "course_id", courseId.toString(),
                "user_id", studentUserId.toString(),
                "equipment_id", equipmentId.toString(),
                "challenge_id", challengeId != null ? challengeId.toString() : ""
        ));
        rabbitTemplate.convertAndSend(eventsExchange, ROUTING_SHIELD_CONSUMED, envelope);
        log.info("Evento gamification publicado routingKey={} eventId={} courseId={} userId={} equipmentId={}",
                ROUTING_SHIELD_CONSUMED, envelope.event_id(), courseId, studentUserId, equipmentId);
    }

    public void publishRankingP90BorderUpdated(
            UUID courseId,
            int totalStudents,
            int cutSize,
            java.util.List<UUID> borderStudentIds
    ) {
        String correlationId = MDC.get(GatewayAuthFilter.MDC_CORRELATION_ID);
        java.util.List<String> ids = borderStudentIds.stream().map(UUID::toString).toList();
        EventEnvelope envelope = EventEnvelope.of(ROUTING_RANKING_P90_BORDER_UPDATED, correlationId, Map.of(
                "course_id", courseId.toString(),
                "total_students", totalStudents,
                "cut_size", cutSize,
                "border_student_ids", ids
        ));
        rabbitTemplate.convertAndSend(eventsExchange, ROUTING_RANKING_P90_BORDER_UPDATED, envelope);
        log.info("Evento gamification publicado routingKey={} eventId={} courseId={} totalStudents={} borderCount={}",
                ROUTING_RANKING_P90_BORDER_UPDATED, envelope.event_id(), courseId, totalStudents, ids.size());
    }

    public void publishAuctionClosed(
            UUID courseId,
            UUID auctionId,
            String itemType,
            UUID winnerUserId,
            Integer winningBidCoins
    ) {
        String correlationId = MDC.get(GatewayAuthFilter.MDC_CORRELATION_ID);
        java.util.Map<String, Object> payload = new java.util.LinkedHashMap<>();
        payload.put("course_id", courseId.toString());
        payload.put("auction_id", auctionId.toString());
        payload.put("item_type", itemType);
        if (winnerUserId != null) {
            payload.put("winner_user_id", winnerUserId.toString());
            payload.put("winning_bid_coins", winningBidCoins != null ? winningBidCoins : 0);
        }
        EventEnvelope envelope = EventEnvelope.of(ROUTING_AUCTION_CLOSED, correlationId, payload);
        rabbitTemplate.convertAndSend(eventsExchange, ROUTING_AUCTION_CLOSED, envelope);
        log.info("Evento gamification publicado routingKey={} eventId={} courseId={} auctionId={}",
                ROUTING_AUCTION_CLOSED, envelope.event_id(), courseId, auctionId);
    }

    public void publishAuctionCancelled(UUID courseId, UUID auctionId) {
        String correlationId = MDC.get(GatewayAuthFilter.MDC_CORRELATION_ID);
        EventEnvelope envelope = EventEnvelope.of(ROUTING_AUCTION_CANCELLED, correlationId, Map.of(
                "course_id", courseId.toString(),
                "auction_id", auctionId.toString()
        ));
        rabbitTemplate.convertAndSend(eventsExchange, ROUTING_AUCTION_CANCELLED, envelope);
        log.info("Evento gamification publicado routingKey={} eventId={} courseId={} auctionId={}",
                ROUTING_AUCTION_CANCELLED, envelope.event_id(), courseId, auctionId);
    }
}
