package com.codepath.iam.domain.service;

import com.codepath.iam.domain.model.GlobalParameterEntity;
import com.codepath.iam.domain.model.GlobalParameterHistoryEntity;
import com.codepath.iam.domain.model.Role;
import com.codepath.iam.domain.repository.GlobalParameterHistoryRepository;
import com.codepath.iam.domain.repository.GlobalParameterRepository;
import com.codepath.iam.messaging.IamEventPublisher;
import com.codepath.iam.security.AuthenticatedUser;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Catalogo global PAR-01..18 exclusivo ADMIN, con vigencia hacia adelante, cache Redis y evento RabbitMQ (RF-CFG-01..06).
 */
@Service
public class GlobalParameterService {

    private static final Logger log = LoggerFactory.getLogger(GlobalParameterService.class);
    public static final String CACHE_KEY_ALL = "codepath:config:par:all";
    public static final String CACHE_KEY_PREFIX = "codepath:config:par:";
    private static final Duration CACHE_TTL = Duration.ofMinutes(30);

    private final GlobalParameterRepository parameterRepository;
    private final GlobalParameterHistoryRepository historyRepository;
    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;
    private final IamEventPublisher eventPublisher;
    private final AuditService auditService;
    private final Clock clock;

    public GlobalParameterService(
            GlobalParameterRepository parameterRepository,
            GlobalParameterHistoryRepository historyRepository,
            StringRedisTemplate redisTemplate,
            ObjectMapper objectMapper,
            IamEventPublisher eventPublisher,
            AuditService auditService,
            Clock clock
    ) {
        this.parameterRepository = parameterRepository;
        this.historyRepository = historyRepository;
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
        this.eventPublisher = eventPublisher;
        this.auditService = auditService;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<ParameterView> listAll() {
        String cached = redisTemplate.opsForValue().get(CACHE_KEY_ALL);
        if (StringUtils.hasText(cached)) {
            try {
                return objectMapper.readValue(cached, new TypeReference<>() {
                });
            } catch (Exception ex) {
                log.warn("No se pudo deserializar cache Redis {}; consultando db_iam", CACHE_KEY_ALL, ex);
            }
        }

        List<ParameterView> views = parameterRepository.findAllByOrderByCodeAsc().stream()
                .map(ParameterView::from)
                .toList();
        writeCache(CACHE_KEY_ALL, views);
        return views;
    }

    @Transactional(readOnly = true)
    public ParameterView getByCode(String rawCode) {
        String code = normalizeCode(rawCode);
        String cacheKey = CACHE_KEY_PREFIX + code;
        String cached = redisTemplate.opsForValue().get(cacheKey);
        if (StringUtils.hasText(cached)) {
            try {
                return objectMapper.readValue(cached, ParameterView.class);
            } catch (Exception ex) {
                log.warn("No se pudo deserializar cache Redis {}; consultando db_iam", cacheKey, ex);
            }
        }

        GlobalParameterEntity entity = parameterRepository.findById(code)
                .orElseThrow(() -> DomainException.notFound("PARAMETER_NOT_FOUND", "Parametro global no encontrado: " + code));
        ParameterView view = ParameterView.from(entity);
        writeCache(cacheKey, view);
        return view;
    }

    @Transactional
    public ParameterView updateParameter(AuthenticatedUser actor, String rawCode, JsonNode newValue) {
        requireAdmin(actor);
        String code = normalizeCode(rawCode);
        GlobalParameterEntity entity = parameterRepository.findById(code)
                .orElseThrow(() -> DomainException.notFound("PARAMETER_NOT_FOUND", "Parametro global no encontrado: " + code));

        validateParameterValue(entity.getCode(), entity.getValueType(), newValue);

        JsonNode previousValue = entity.getValueJson().deepCopy();
        Instant effectiveFrom = clock.instant();
        int nextVersion = entity.getVersion() + 1;

        entity.applyUpdate(newValue, actor.userId(), effectiveFrom);
        GlobalParameterEntity saved = parameterRepository.saveAndFlush(entity);

        historyRepository.save(GlobalParameterHistoryEntity.record(
                code,
                previousValue,
                newValue,
                effectiveFrom,
                actor.userId(),
                nextVersion
        ));

        auditService.recordInCurrentTransaction(
                actor.userId(),
                actor.role().name(),
                "CONFIG_PARAMETER_UPDATED",
                "GLOBAL_PARAMETER",
                code,
                Map.of(
                        "previousValue", previousValue.toString(),
                        "newValue", newValue.toString(),
                        "effectiveFrom", effectiveFrom.toString(),
                        "version", saved.getVersion()
                )
        );

        redisTemplate.delete(List.of(CACHE_KEY_PREFIX + code, CACHE_KEY_ALL));
        eventPublisher.publishConfigParameterUpdated(code, newValue.toString(), actor.userId(), effectiveFrom);

        return ParameterView.from(saved);
    }

    @Transactional(readOnly = true)
    public List<ParameterHistoryView> getHistory(AuthenticatedUser actor, String rawCode) {
        requireAdmin(actor);
        String code = normalizeCode(rawCode);
        if (!parameterRepository.existsById(code)) {
            throw DomainException.notFound("PARAMETER_NOT_FOUND", "Parametro global no encontrado: " + code);
        }
        return historyRepository.findByParameterCodeOrderByEffectiveFromDesc(code).stream()
                .map(ParameterHistoryView::from)
                .toList();
    }

    private void validateParameterValue(String code, String valueType, JsonNode value) {
        if (value == null || value.isNull()) {
            throw DomainException.badRequest("INVALID_PARAMETER_VALUE", "El valor del parametro no puede ser nulo.");
        }
        switch (valueType) {
            case "INT" -> {
                if (!value.isIntegralNumber()) {
                    throw invalid(code, "Debe ser un numero entero.");
                }
                int intVal = value.asInt();
                int min = ("PAR-16".equals(code) || "PAR-17".equals(code) || "PAR-18".equals(code)) ? 1 : 0;
                if (intVal < min) {
                    throw invalid(code, "Debe ser >= " + min + ".");
                }
            }
            case "PERCENT" -> {
                if (!value.isIntegralNumber()) {
                    throw invalid(code, "Debe ser un porcentaje entero.");
                }
                int pct = value.asInt();
                if (pct < 1 || pct > 100) {
                    throw invalid(code, "Debe estar entre 1 y 100.");
                }
            }
            case "STRING" -> {
                if (!value.isTextual() || !StringUtils.hasText(value.asText())) {
                    throw invalid(code, "Debe ser una cadena no vacia.");
                }
            }
            case "JSON_ARRAY" -> validateArrayParameter(code, value);
            case "JSON_OBJECT" -> validateObjectParameter(code, value);
            default -> throw invalid(code, "Tipo de parametro no soportado.");
        }
    }

    private void validateArrayParameter(String code, JsonNode value) {
        if (!value.isArray() || ("PAR-09".equals(code) && value.size() != 10)) {
            throw invalid(code, "PAR-09 requiere exactamente 10 umbrales de nivel.");
        }
        int prev = -1;
        for (JsonNode item : value) {
            if (!item.isIntegralNumber() || item.asInt() < 0 || item.asInt() < prev) {
                throw invalid(code, "La curva de niveles debe contener enteros no negativos en orden ascendente.");
            }
            prev = item.asInt();
        }
    }

    private void validateObjectParameter(String code, JsonNode value) {
        if (!value.isObject()) {
            throw invalid(code, "Debe ser un objeto JSON.");
        }
        switch (code) {
            case "PAR-01", "PAR-02" -> requireIntKeys(code, value, 0, "BASICO", "MEDIO", "AVANZADO");
            case "PAR-03" -> requireIntKeys(code, value, 0, "OBLIGATORIO", "OPCIONAL");
            case "PAR-12" -> {
                requireIntKeys(code, value, 1, "initial", "max");
                if (value.get("initial").asInt() > value.get("max").asInt()) {
                    throw invalid(code, "initial no puede superar max.");
                }
            }
            case "PAR-13" -> {
                requireIntKeys(code, value, 0, "max", "default");
                if (value.get("default").asInt() > value.get("max").asInt()) {
                    throw invalid(code, "default no puede superar max.");
                }
            }
            case "PAR-14" -> requireIntKeys(code, value, 0, "avgTolerance", "dimTolerance");
            default -> {
            }
        }
    }

    private void requireIntKeys(String code, JsonNode obj, int min, String... keys) {
        for (String key : keys) {
            JsonNode field = obj.get(key);
            if (field == null || !field.isIntegralNumber() || field.asInt() < min) {
                throw invalid(code, "Campo '" + key + "' requerido como entero >= " + min + ".");
            }
        }
    }

    private DomainException invalid(String code, String detail) {
        return DomainException.badRequest("INVALID_PARAMETER_VALUE", "Valor invalido para " + code + ": " + detail);
    }

    private void writeCache(String key, Object payload) {
        try {
            redisTemplate.opsForValue().set(key, objectMapper.writeValueAsString(payload), CACHE_TTL);
        } catch (Exception ex) {
            log.warn("No se pudo escribir cache Redis {}", key, ex);
        }
    }

    private String normalizeCode(String rawCode) {
        return rawCode.trim().toUpperCase();
    }

    private void requireAdmin(AuthenticatedUser actor) {
        if (actor == null || actor.role() != Role.ADMIN) {
            throw DomainException.forbidden("ADMIN_ROLE_REQUIRED", "Operacion restringida exclusivamente al rol ADMIN.");
        }
    }

    public record ParameterView(
            String code,
            String name,
            String description,
            String valueType,
            JsonNode value,
            JsonNode defaultValue,
            int version,
            UUID updatedBy,
            Instant updatedAt
    ) {
        public static ParameterView from(GlobalParameterEntity entity) {
            return new ParameterView(
                    entity.getCode(),
                    entity.getName(),
                    entity.getDescription(),
                    entity.getValueType(),
                    entity.getValueJson(),
                    entity.getDefaultValueJson(),
                    entity.getVersion(),
                    entity.getUpdatedBy(),
                    entity.getUpdatedAt()
            );
        }
    }

    public record ParameterHistoryView(
            UUID id,
            String parameterCode,
            JsonNode previousValue,
            JsonNode newValue,
            Instant effectiveFrom,
            UUID updatedBy,
            int version
    ) {
        public static ParameterHistoryView from(GlobalParameterHistoryEntity entity) {
            return new ParameterHistoryView(
                    entity.getId(),
                    entity.getParameterCode(),
                    entity.getPreviousValueJson(),
                    entity.getNewValueJson(),
                    entity.getEffectiveFrom(),
                    entity.getUpdatedBy(),
                    entity.getVersion()
            );
        }
    }
}
