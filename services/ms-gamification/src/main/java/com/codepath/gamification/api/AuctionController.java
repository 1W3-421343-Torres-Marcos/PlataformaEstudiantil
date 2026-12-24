package com.codepath.gamification.api;

import com.codepath.gamification.domain.service.AuctionService;
import com.codepath.gamification.domain.service.AuctionService.AuctionView;
import com.codepath.gamification.domain.service.AuctionService.CreateAuctionCommand;
import com.codepath.gamification.security.AuthenticatedUser;
import com.codepath.gamification.security.GatewayAuthFilter;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/gamification")
public class AuctionController {

    public static final String WS_TICKET_PREFIX = "ws:ticket:";

    private final AuctionService auctionService;
    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;
    private final long wsTicketTtlSeconds;

    public AuctionController(
            AuctionService auctionService,
            StringRedisTemplate redisTemplate,
            ObjectMapper objectMapper,
            @Value("${app.ws.ticket-ttl-seconds:45}") long wsTicketTtlSeconds
    ) {
        this.auctionService = auctionService;
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
        this.wsTicketTtlSeconds = wsTicketTtlSeconds;
    }

    @PostMapping("/auctions/ws-ticket")
    public WsTicketResponse issueWsTicket(
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor
    ) throws Exception {
        String ticket = UUID.randomUUID().toString();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("user_id", actor.userId().toString());
        payload.put("role", actor.role().name());
        if (actor.email() != null) {
            payload.put("email", actor.email());
        }
        if (actor.legajo() != null) {
            payload.put("legajo", actor.legajo());
        }
        redisTemplate.opsForValue().set(
                WS_TICKET_PREFIX + ticket,
                objectMapper.writeValueAsString(payload),
                Duration.ofSeconds(wsTicketTtlSeconds)
        );
        return new WsTicketResponse(ticket, Instant.now().plusSeconds(wsTicketTtlSeconds));
    }

    @PostMapping("/courses/{courseId}/auctions")
    public AuctionView createAuction(
            @PathVariable UUID courseId,
            @RequestBody CreateAuctionRequest req,
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor
    ) {
        return auctionService.createAuction(
                courseId,
                new CreateAuctionCommand(
                        req.itemType(), req.title(), req.description(),
                        req.minBidCoins(), req.durationMinutes(), req.endsAt()
                ),
                actor
        );
    }

    @GetMapping("/courses/{courseId}/auctions")
    public List<AuctionView> listAuctions(@PathVariable UUID courseId) {
        return auctionService.listAuctions(courseId);
    }

    @PostMapping("/courses/{courseId}/auctions/{auctionId}/bids")
    public AuctionView placeBid(
            @PathVariable UUID courseId,
            @PathVariable UUID auctionId,
            @RequestBody PlaceBidRequest req,
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor
    ) {
        return auctionService.placeBid(courseId, auctionId, req.amountCoins(), actor);
    }

    @PostMapping("/courses/{courseId}/auctions/{auctionId}/close")
    public AuctionView closeAuction(
            @PathVariable UUID courseId,
            @PathVariable UUID auctionId,
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor
    ) {
        return auctionService.closeAuction(courseId, auctionId, actor);
    }

    @PostMapping("/courses/{courseId}/auctions/{auctionId}/cancel")
    public AuctionView cancelAuction(
            @PathVariable UUID courseId,
            @PathVariable UUID auctionId,
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor
    ) {
        return auctionService.cancelAuction(courseId, auctionId, actor);
    }

    public record WsTicketResponse(String ticket, Instant expiresAt) {
    }

    public record CreateAuctionRequest(
            String itemType,
            String title,
            String description,
            int minBidCoins,
            int durationMinutes,
            Instant endsAt
    ) {
    }

    public record PlaceBidRequest(int amountCoins) {
    }
}
