package com.codepath.academic.messaging;

import com.codepath.academic.domain.model.ProcessedEventEntity;
import com.codepath.academic.domain.repository.ProcessedEventRepository;
import com.codepath.academic.infrastructure.cache.ParameterCacheReader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

/**
 * Consumidor idempotente (por event_id) de config.parameter.updated para refrescar cache PAR-* en ms-academic.
 */
@Component
public class ConfigParameterUpdatedHandler {

    private static final Logger log = LoggerFactory.getLogger(ConfigParameterUpdatedHandler.class);

    private final ProcessedEventRepository processedEventRepository;
    private final ParameterCacheReader parameterCacheReader;

    public ConfigParameterUpdatedHandler(
            ProcessedEventRepository processedEventRepository,
            ParameterCacheReader parameterCacheReader
    ) {
        this.processedEventRepository = processedEventRepository;
        this.parameterCacheReader = parameterCacheReader;
    }

    @Transactional
    public boolean handleEvent(EventEnvelope envelope) {
        if (envelope == null || envelope.event_id() == null) {
            return false;
        }
        if (processedEventRepository.existsById(envelope.event_id())) {
            log.info("Evento duplicado ignorado por idempotencia eventId={}", envelope.event_id());
            return false;
        }

        processedEventRepository.save(ProcessedEventEntity.of(envelope.event_id(), envelope.event_type()));

        Map<String, Object> payload = envelope.payload();
        if (payload != null && payload.get("parameter_code") != null && payload.get("new_value") != null) {
            String code = String.valueOf(payload.get("parameter_code")).trim().toUpperCase();
            String newValue = String.valueOf(payload.get("new_value"));
            parameterCacheReader.putParameterValue(code, newValue);
            log.info("Cache {} refrescado desde evento config.parameter.updated eventId={}", code, envelope.event_id());
        }
        return true;
    }
}
