package com.codepath.gamification.infrastructure.cache;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Lector dual de cache Redis para parametros globales PAR-* emitidos por ms-iam-config:
 * 1) codepath:config:par:{code} (lectura individual / actualizacion por evento)
 * 2) fallback codepath:config:par:all (lista generada por GET /api/v1/iam/parameters)
 * 3) defaults PRD en memoria si Redis aun no esta poblado.
 */
@Component
public class ParameterCacheReader {

    private static final Logger log = LoggerFactory.getLogger(ParameterCacheReader.class);
    public static final String CACHE_KEY_PREFIX = "codepath:config:par:";
    public static final String CACHE_KEY_ALL = "codepath:config:par:all";
    private static final Duration CACHE_TTL = Duration.ofMinutes(30);

    private static final List<Integer> DEFAULT_PAR09_CURVE =
            List.of(0, 250, 600, 1100, 1800, 2800, 4200, 6000, 8500, 12000);

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;

    public ParameterCacheReader(StringRedisTemplate redisTemplate, ObjectMapper objectMapper) {
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
    }

    public int getPar01BaseXp(String difficulty) {
        String key = difficulty == null ? "BASICO" : difficulty.trim().toUpperCase();
        int fallback = switch (key) {
            case "MEDIO" -> 250;
            case "AVANZADO" -> 500;
            default -> 100;
        };
        JsonNode value = readParameterValue("PAR-01");
        if (value != null && value.isObject() && value.has(key) && value.get(key).isIntegralNumber()) {
            return Math.max(0, value.get(key).asInt(fallback));
        }
        return fallback;
    }

    public int getPar02LlmXp(String difficulty) {
        String key = difficulty == null ? "BASICO" : difficulty.trim().toUpperCase();
        int fallback = switch (key) {
            case "MEDIO" -> 20;
            case "AVANZADO" -> 30;
            default -> 10;
        };
        JsonNode value = readParameterValue("PAR-02");
        if (value != null && value.isObject() && value.has(key) && value.get(key).isIntegralNumber()) {
            return Math.max(0, value.get(key).asInt(fallback));
        }
        return fallback;
    }

    public int getPar03Coins(boolean mandatory) {
        String key = mandatory ? "OBLIGATORIO" : "OPCIONAL";
        int fallback = mandatory ? 100 : 50;
        JsonNode value = readParameterValue("PAR-03");
        if (value != null && value.isObject() && value.has(key) && value.get(key).isIntegralNumber()) {
            return Math.max(0, value.get(key).asInt(fallback));
        }
        return fallback;
    }

    public int getPar04VariationPercent() {
        JsonNode value = readParameterValue("PAR-04");
        if (value != null && value.isIntegralNumber()) {
            return Math.max(0, Math.min(100, value.asInt(15)));
        }
        if (value != null && value.isTextual()) {
            try {
                return Math.max(0, Math.min(100, Integer.parseInt(value.asText().trim())));
            } catch (NumberFormatException ignored) {
                return 15;
            }
        }
        return 15;
    }

    public int getPar05AiModifierPercent() {
        JsonNode value = readParameterValue("PAR-05");
        if (value != null && value.isNumber()) {
            return Math.max(0, Math.min(100, value.asInt(20)));
        }
        if (value != null && value.isTextual()) {
            try {
                return Math.max(0, Math.min(100, Integer.parseInt(value.asText().trim())));
            } catch (NumberFormatException ignored) {
                return 20;
            }
        }
        return 20;
    }

    public int getPar06LifeCostCoins() {
        return readPositiveInt("PAR-06", 300);
    }

    public int getPar07EquipmentCostCoins() {
        return readPositiveInt("PAR-07", 500);
    }

    private int readPositiveInt(String code, int fallback) {
        JsonNode value = readParameterValue(code);
        if (value != null && value.isNumber()) {
            return Math.max(0, value.asInt(fallback));
        }
        if (value != null && value.isTextual()) {
            try {
                return Math.max(0, Integer.parseInt(value.asText().trim()));
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        return fallback;
    }

    public List<Integer> getPar09LevelThresholds() {
        JsonNode value = readParameterValue("PAR-09");
        if (value != null && value.isArray() && !value.isEmpty()) {
            List<Integer> parsed = new ArrayList<>();
            for (JsonNode item : value) {
                if (item.isIntegralNumber()) {
                    parsed.add(Math.max(0, item.asInt()));
                }
            }
            if (!parsed.isEmpty()) {
                return parsed;
            }
        }
        return DEFAULT_PAR09_CURVE;
    }

    public LivesConfig getPar12LivesConfig() {
        JsonNode value = readParameterValue("PAR-12");
        if (value != null && value.isObject()) {
            int max = Math.max(1, value.path("max").asInt(3));
            int initial = Math.max(1, Math.min(max, value.path("initial").asInt(max)));
            return new LivesConfig(initial, max);
        }
        return new LivesConfig(3, 3);
    }

    public void putParameterValue(String code, String rawJsonValue) {
        try {
            JsonNode parsedValue = objectMapper.readTree(rawJsonValue);
            String payload = objectMapper.writeValueAsString(Map.of("code", code, "value", parsedValue));
            redisTemplate.opsForValue().set(CACHE_KEY_PREFIX + code, payload, CACHE_TTL);
        } catch (Exception ex) {
            log.warn("No se pudo actualizar cache Redis local para {}", code, ex);
        }
    }

    private JsonNode readParameterValue(String code) {
        try {
            String rawSingle = redisTemplate.opsForValue().get(CACHE_KEY_PREFIX + code);
            if (StringUtils.hasText(rawSingle)) {
                return unwrapValue(objectMapper.readTree(rawSingle));
            }
            String rawAll = redisTemplate.opsForValue().get(CACHE_KEY_ALL);
            if (StringUtils.hasText(rawAll)) {
                JsonNode array = objectMapper.readTree(rawAll);
                if (array != null && array.isArray()) {
                    for (JsonNode item : array) {
                        if (code.equalsIgnoreCase(item.path("code").asText())) {
                            return unwrapValue(item);
                        }
                    }
                }
            }
        } catch (Exception ex) {
            log.warn("Error leyendo {} desde cache Redis; usando default PRD", code, ex);
        }
        return null;
    }

    private JsonNode unwrapValue(JsonNode root) {
        if (root == null) {
            return null;
        }
        if (root.isObject() && root.has("value")) {
            return root.get("value");
        }
        return root;
    }

    public record LivesConfig(int initial, int max) {
    }
}
