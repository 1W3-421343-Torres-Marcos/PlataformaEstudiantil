package com.codepath.academic.infrastructure.client;

import com.codepath.academic.domain.port.AiCalibrationGateway;
import com.codepath.academic.domain.port.GamificationClosureGateway;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * Adaptador exclusivo del perfil dev-f1-stub para demo local F1 antes de implementar F2/F3.
 * Deshabilitado por defecto; nunca debe usarse en produccion.
 */
@Component
@Profile("dev-f1-stub")
public class DevF1LifecycleStubGateway implements AiCalibrationGateway, GamificationClosureGateway {

    private static final Logger log = LoggerFactory.getLogger(DevF1LifecycleStubGateway.class);

    @PostConstruct
    void warnActiveStub() {
        log.warn("PERFIL dev-f1-stub ACTIVO: hooks bloqueantes de ms-ai y ms-gamification simulados para demo local F1.");
    }

    @Override
    public boolean isCalibrationApproved(UUID courseId) {
        return true;
    }

    @Override
    public boolean hasPendingDeferredScores(UUID courseId) {
        return false;
    }

    @Override
    public boolean areFinalGradesConfirmed(UUID courseId) {
        return true;
    }
}
