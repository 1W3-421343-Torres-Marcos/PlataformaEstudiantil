package com.codepath.academic.infrastructure.cache;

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
 * Lector de cache Redis para parametros globales PAR-* emitidos por ms-iam-config.
 */
@Component
public class ParameterCacheReader {

    private static final Logger log = LoggerFactory.getLogger(ParameterCacheReader.class);
    public static final String CACHE_KEY_PREFIX = "codepath:config:par:";
    private static final Duration CACHE_TTL = Duration.ofMinutes(30);

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;

    public ParameterCacheReader(StringRedisTemplate redisTemplate, ObjectMapper objectMapper) {
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
    }

    public int getPar08SectionXpThreshold() {
        return readInt("PAR-08", 500);
    }

    public int getPar13MaxRetries() {
        try {
            String raw = redisTemplate.opsForValue().get(CACHE_KEY_PREFIX + "PAR-13");
            if (!StringUtils.hasText(raw)) {
                return 3;
            }
            JsonNode node = unwrapValue(objectMapper.readTree(raw));
            if (node != null && node.isObject() && node.has("max")) {
                return Math.max(0, node.get("max").asInt(3));
            }
            if (node != null && node.isIntegralNumber()) {
                return Math.max(0, node.asInt(3));
            }
        } catch (Exception ex) {
            log.warn("Error leyendo PAR-13 desde Redis; usando default 3", ex);
        }
        return 3;
    }

    public int readInt(String code, int defaultValue) {
        try {
            String raw = redisTemplate.opsForValue().get(CACHE_KEY_PREFIX + code);
            if (!StringUtils.hasText(raw)) {
                return defaultValue;
            }
            JsonNode valueNode = unwrapValue(objectMapper.readTree(raw));
            if (valueNode != null && valueNode.isIntegralNumber()) {
                return valueNode.asInt();
            }
            if (valueNode != null && valueNode.isTextual()) {
                return Integer.parseInt(valueNode.asText().trim());
            }
        } catch (Exception ex) {
            log.warn("Error leyendo {} desde Redis; usando default {}", code, defaultValue, ex);
        }
        return defaultValue;
    }

    public void putParameterValue(String code, String rawJsonValue) {
        try {
            JsonNode parsedValue = objectMapper.readTree(rawJsonValue);
            String payload = objectMapper.writeValueAsString(Map.of("code", code, "value", parsedValue));
            redisTemplate.opsForValue().set(CACHE_KEY_PREFIX + code, payload, CACHE_TTL);
        } catch (Exception ex) {
            log.warn("No se pudo actualizar cache local Redis para {}", code, ex);
        }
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
