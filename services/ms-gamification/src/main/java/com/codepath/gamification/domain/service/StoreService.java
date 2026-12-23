package com.codepath.gamification.domain.service;

import com.codepath.gamification.domain.model.CourseGamificationConfigEntity;
import com.codepath.gamification.domain.model.CourseStudentWalletEntity;
import com.codepath.gamification.domain.model.StudentCourseEquipmentEntity;
import com.codepath.gamification.domain.model.WalletLedgerEntity;
import com.codepath.gamification.domain.repository.CourseGamificationConfigRepository;
import com.codepath.gamification.domain.repository.CourseStudentWalletRepository;
import com.codepath.gamification.domain.repository.StudentCourseEquipmentRepository;
import com.codepath.gamification.domain.repository.WalletLedgerRepository;
import com.codepath.gamification.infrastructure.cache.ParameterCacheReader;
import com.codepath.gamification.messaging.GamificationEventPublisher;
import com.codepath.gamification.security.AuthenticatedUser;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Tienda directa y equipamiento consumible estrictamente aislados por curso (RF-INT-01..03, PAR-06, PAR-07).
 */
@Service
public class StoreService {

    private final CourseGamificationConfigRepository courseConfigRepository;
    private final CourseStudentWalletRepository walletRepository;
    private final StudentCourseEquipmentRepository equipmentRepository;
    private final WalletLedgerRepository ledgerRepository;
    private final ParameterCacheReader parameterCacheReader;
    private final GamificationEventPublisher eventPublisher;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public StoreService(
            CourseGamificationConfigRepository courseConfigRepository,
            CourseStudentWalletRepository walletRepository,
            StudentCourseEquipmentRepository equipmentRepository,
            WalletLedgerRepository ledgerRepository,
            ParameterCacheReader parameterCacheReader,
            GamificationEventPublisher eventPublisher,
            ObjectMapper objectMapper,
            Clock clock
    ) {
        this.courseConfigRepository = courseConfigRepository;
        this.walletRepository = walletRepository;
        this.equipmentRepository = equipmentRepository;
        this.ledgerRepository = ledgerRepository;
        this.parameterCacheReader = parameterCacheReader;
        this.eventPublisher = eventPublisher;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public StoreCatalogView getCatalog(UUID courseId, AuthenticatedUser actor) {
        CourseGamificationConfigEntity cfg = courseConfigRepository.findById(courseId)
                .orElseThrow(() -> DomainException.notFound("COURSE_NOT_FOUND", "Curso no encontrado."));
        CourseStudentWalletEntity wallet = walletRepository.findByCourseIdAndStudentUserId(courseId, actor.userId())
                .orElseThrow(() -> DomainException.notFound("WALLET_NOT_FOUND", "Billetera no encontrada en este curso."));
        long owned = equipmentRepository.countByCourseIdAndStudentUserIdAndEquipmentTypeAndStatus(
                courseId, actor.userId(), "LIFE_SHIELD", "OWNED");
        long equipped = equipmentRepository.countByCourseIdAndStudentUserIdAndEquipmentTypeAndStatus(
                courseId, actor.userId(), "LIFE_SHIELD", "EQUIPPED");
        return new StoreCatalogView(
                courseId,
                cfg.getCourseStatus(),
                parameterCacheReader.getPar06LifeCostCoins(),
                parameterCacheReader.getPar07EquipmentCostCoins(),
                wallet.getAvailableCoins(),
                wallet.getCurrentLives(),
                wallet.getMaxLives(),
                owned,
                equipped
        );
    }

    @Transactional
    public PurchaseResultView purchase(UUID courseId, String rawItemType, boolean autoEquip, AuthenticatedUser actor) {
        String itemType = rawItemType != null ? rawItemType.trim().toUpperCase() : "";
        CourseGamificationConfigEntity cfg = courseConfigRepository.findById(courseId)
                .orElseThrow(() -> DomainException.notFound("COURSE_NOT_FOUND", "Curso no encontrado."));
        if (!"ACTIVE".equalsIgnoreCase(cfg.getCourseStatus())) {
            throw DomainException.conflict("COURSE_NOT_ACTIVE_FOR_STORE",
                    "Solo se pueden comprar recompensas en cursos activos.");
        }

        CourseStudentWalletEntity wallet = walletRepository.findByCourseIdAndStudentUserIdForUpdate(courseId, actor.userId())
                .orElseThrow(() -> DomainException.notFound("WALLET_NOT_FOUND", "Billetera no encontrada en este curso."));
        Instant now = clock.instant();
        UUID purchaseEventId = UUID.randomUUID();

        if ("EXTRA_LIFE".equals(itemType)) {
            if (wallet.getCurrentLives() >= wallet.getMaxLives()) {
                throw DomainException.conflict("LIVES_ALREADY_AT_MAX", "Ya tienes el maximo de vidas permitido (PAR-12).");
            }
            int cost = parameterCacheReader.getPar06LifeCostCoins();
            if (wallet.getAvailableCoins() < cost) {
                throw DomainException.conflict("INSUFFICIENT_COINS", "Monedas insuficientes en este curso.");
            }
            wallet.purchaseExtraLife(cost, now);
            CourseStudentWalletEntity saved = walletRepository.save(wallet);
            ObjectNode meta = objectMapper.createObjectNode();
            meta.put("itemType", "EXTRA_LIFE");
            meta.put("cost", cost);
            ledgerRepository.save(WalletLedgerEntity.append(
                    courseId, actor.userId(), purchaseEventId, "STORE_PURCHASE_LIFE",
                    0, -cost, 0, saved.getTotalXp(), saved.getAvailableCoins(), courseId, meta, now
            ));
            eventPublisher.publishWalletXpUpdated(courseId, actor.userId(), saved.getTotalXp(), saved.getAvailableCoins(), saved.getWalletVersion());
            eventPublisher.publishWalletLivesUpdated(courseId, actor.userId(), saved.getCurrentLives(), saved.getMaxLives(),
                    saved.getHistoricalLivesLost(), saved.isRecoveryRequired(), saved.getWalletVersion());
            return new PurchaseResultView("EXTRA_LIFE", cost, saved.getAvailableCoins(), saved.getCurrentLives(), null);
        }

        if ("LIFE_SHIELD".equals(itemType)) {
            int cost = parameterCacheReader.getPar07EquipmentCostCoins();
            if (wallet.getAvailableCoins() < cost) {
                throw DomainException.conflict("INSUFFICIENT_COINS", "Monedas insuficientes en este curso.");
            }
            wallet.debitCoins(cost, now);
            CourseStudentWalletEntity saved = walletRepository.save(wallet);
            ObjectNode meta = objectMapper.createObjectNode();
            meta.put("itemType", "LIFE_SHIELD");
            meta.put("cost", cost);
            WalletLedgerEntity ledger = ledgerRepository.save(WalletLedgerEntity.append(
                    courseId, actor.userId(), purchaseEventId, "STORE_PURCHASE_EQUIPMENT",
                    0, -cost, 0, saved.getTotalXp(), saved.getAvailableCoins(), courseId, meta, now
            ));
            long alreadyEquipped = equipmentRepository.countByCourseIdAndStudentUserIdAndEquipmentTypeAndStatus(
                    courseId, actor.userId(), "LIFE_SHIELD", "EQUIPPED");
            boolean equipNow = autoEquip && alreadyEquipped == 0;
            StudentCourseEquipmentEntity eq = equipmentRepository.save(
                    StudentCourseEquipmentEntity.createShield(courseId, actor.userId(), ledger.getId(), equipNow, now));
            eventPublisher.publishWalletXpUpdated(courseId, actor.userId(), saved.getTotalXp(), saved.getAvailableCoins(), saved.getWalletVersion());
            return new PurchaseResultView("LIFE_SHIELD", cost, saved.getAvailableCoins(), saved.getCurrentLives(), EquipmentView.from(eq));
        }

        throw DomainException.badRequest("INVALID_STORE_ITEM", "Articulo invalido. Use EXTRA_LIFE o LIFE_SHIELD.");
    }

    @Transactional(readOnly = true)
    public List<EquipmentView> listEquipment(UUID courseId, AuthenticatedUser actor) {
        return equipmentRepository.findByCourseIdAndStudentUserIdOrderByCreatedAtDesc(courseId, actor.userId()).stream()
                .map(EquipmentView::from)
                .toList();
    }

    @Transactional
    public EquipmentView equip(UUID courseId, UUID equipmentId, AuthenticatedUser actor) {
        CourseGamificationConfigEntity cfg = courseConfigRepository.findById(courseId)
                .orElseThrow(() -> DomainException.notFound("COURSE_NOT_FOUND", "Curso no encontrado."));
        if (!"ACTIVE".equalsIgnoreCase(cfg.getCourseStatus())) {
            throw DomainException.conflict("COURSE_NOT_ACTIVE_FOR_STORE", "No se puede equipar items en un curso no activo.");
        }
        StudentCourseEquipmentEntity eq = equipmentRepository
                .findByIdAndCourseIdAndStudentUserId(equipmentId, courseId, actor.userId())
                .orElseThrow(() -> DomainException.notFound("EQUIPMENT_NOT_FOUND", "Equipamiento no encontrado en este curso."));
        if ("CONSUMED".equals(eq.getStatus())) {
            throw DomainException.conflict("EQUIPMENT_ALREADY_CONSUMED", "Este equipamiento ya fue consumido.");
        }
        eq.equip(clock.instant());
        return EquipmentView.from(equipmentRepository.save(eq));
    }

    public record StoreCatalogView(
            UUID courseId,
            String courseStatus,
            int lifeCostCoins,
            int shieldCostCoins,
            int availableCoins,
            int currentLives,
            int maxLives,
            long ownedShieldsCount,
            long equippedShieldsCount
    ) {
    }

    public record EquipmentView(
            UUID id,
            UUID courseId,
            String equipmentType,
            String status,
            Instant equippedAt,
            Instant consumedAt,
            UUID consumedChallengeId,
            Instant createdAt
    ) {
        public static EquipmentView from(StudentCourseEquipmentEntity e) {
            return new EquipmentView(
                    e.getId(), e.getCourseId(), e.getEquipmentType(), e.getStatus(),
                    e.getEquippedAt(), e.getConsumedAt(), e.getConsumedChallengeId(), e.getCreatedAt()
            );
        }
    }

    public record PurchaseResultView(
            String itemType,
            int costCoins,
            int availableCoinsAfter,
            int currentLivesAfter,
            EquipmentView equipment
    ) {
    }
}
