package com.codepath.gamification.api;

import com.codepath.gamification.domain.service.BadgeService;
import com.codepath.gamification.domain.service.BadgeService.StudentBadgeView;
import com.codepath.gamification.domain.service.StoreService;
import com.codepath.gamification.domain.service.StoreService.EquipmentView;
import com.codepath.gamification.domain.service.StoreService.PurchaseResultView;
import com.codepath.gamification.domain.service.StoreService.StoreCatalogView;
import com.codepath.gamification.security.AuthenticatedUser;
import com.codepath.gamification.security.GatewayAuthFilter;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/gamification/courses/{courseId}")
public class BadgeAndStoreController {

    private final BadgeService badgeService;
    private final StoreService storeService;

    public BadgeAndStoreController(BadgeService badgeService, StoreService storeService) {
        this.badgeService = badgeService;
        this.storeService = storeService;
    }

    @GetMapping("/badges")
    public List<StudentBadgeView> listBadges(
            @PathVariable UUID courseId,
            @RequestParam(required = false) UUID studentUserId,
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor
    ) {
        return badgeService.listStudentBadges(courseId, studentUserId, actor);
    }

    @PostMapping("/badges/award")
    public StudentBadgeView awardBadge(
            @PathVariable UUID courseId,
            @RequestBody AwardBadgeRequest request,
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor
    ) {
        return badgeService.awardByTeacher(courseId, request.studentUserId(), request.badgeCode(), actor);
    }

    @PutMapping("/badges/{badgeCode}/featured")
    public StudentBadgeView setFeatured(
            @PathVariable UUID courseId,
            @PathVariable String badgeCode,
            @RequestBody FeaturedRequest request,
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor
    ) {
        return badgeService.setFeatured(courseId, badgeCode, request.featured(), actor);
    }

    @GetMapping("/store")
    public StoreCatalogView getStore(
            @PathVariable UUID courseId,
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor
    ) {
        return storeService.getCatalog(courseId, actor);
    }

    @PostMapping("/store/purchase")
    public PurchaseResultView purchase(
            @PathVariable UUID courseId,
            @RequestBody PurchaseRequest request,
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor
    ) {
        return storeService.purchase(courseId, request.itemType(), request.autoEquip(), actor);
    }

    @GetMapping("/equipment")
    public List<EquipmentView> listEquipment(
            @PathVariable UUID courseId,
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor
    ) {
        return storeService.listEquipment(courseId, actor);
    }

    @PostMapping("/equipment/{equipmentId}/equip")
    public EquipmentView equip(
            @PathVariable UUID courseId,
            @PathVariable UUID equipmentId,
            @RequestAttribute(GatewayAuthFilter.ATTR_AUTHENTICATED_USER) AuthenticatedUser actor
    ) {
        return storeService.equip(courseId, equipmentId, actor);
    }

    public record AwardBadgeRequest(UUID studentUserId, String badgeCode) {
    }

    public record FeaturedRequest(boolean featured) {
    }

    public record PurchaseRequest(String itemType, boolean autoEquip) {
    }
}
