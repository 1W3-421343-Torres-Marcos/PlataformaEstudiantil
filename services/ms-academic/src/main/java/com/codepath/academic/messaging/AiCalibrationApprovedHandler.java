package com.codepath.academic.messaging;

import com.codepath.academic.domain.model.ProcessedEventEntity;
import com.codepath.academic.domain.repository.ProcessedEventRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

/**
 * Consumidor idempotente informativo de ai.calibration.approved.
 * El gate bloqueante draft -> activo sigue siendo la consulta REST fail-closed a ms-ai.
 */
@Component
public class AiCalibrationApprovedHandler {

    private static final Logger log = LoggerFactory.getLogger(AiCalibrationApprovedHandler.class);

    private final ProcessedEventRepository processedEventRepository;

    public AiCalibrationApprovedHandler(ProcessedEventRepository processedEventRepository) {
        this.processedEventRepository = processedEventRepository;
    }

    @Transactional
    public boolean handleEvent(EventEnvelope envelope) {
        if (envelope == null || envelope.event_id() == null) {
            return false;
        }
        if (processedEventRepository.existsById(envelope.event_id())) {
            return false;
        }
        processedEventRepository.save(ProcessedEventEntity.of(
                envelope.event_id(), "ai.calibration.approved"));
        Map<String, Object> payload = envelope.payload();
        log.info("Calibracion IA aprobada registrada eventId={} courseId={}",
                envelope.event_id(), payload != null ? payload.get("course_id") : null);
        return true;
    }
}
