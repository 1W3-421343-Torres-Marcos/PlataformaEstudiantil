package com.codepath.engagement.infrastructure.cache;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.util.Map;

/**
 * Lector dual de cache Redis para parametros globales PAR-* emitidos por ms-iam-config:
 * 1) codepath:config:par:{code}
 * 2) fallback codepath:config:par:all
 * 3) default PRD en memoria (PAR-18 = 5).
 */
@Component
public class ParameterCacheReader {

    private static final Logger log = LoggerFactory.getLogger(ParameterCacheReader.class);
    public static final String CACHE_KEY_PREFIX = "codepath:config:par:";
    public static final String CACHE_KEY_ALL = "codepath:config:par:all";
    private static final Duration CACHE_TTL = Duration.ofMinutes(30);
    private static final int DEFAULT_PAR_18 = 5;

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;

    public ParameterCacheReader(StringRedisTemplate redisTemplate, ObjectMapper objectMapper) {
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
    }

    public int getPar18MinSurveyResponses() {
        JsonNode value = readParameterValue("PAR-18");
        if (value != null && value.isIntegralNumber()) {
            return Math.max(1, value.asInt(DEFAULT_PAR_18));
        }
        if (value != null && value.isTextual()) {
            try {
                return Math.max(1, Integer.parseInt(value.asText().trim()));
            } catch (NumberFormatException ignored) {
                return DEFAULT_PAR_18;
            }
        }
        return DEFAULT_PAR_18;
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
}
