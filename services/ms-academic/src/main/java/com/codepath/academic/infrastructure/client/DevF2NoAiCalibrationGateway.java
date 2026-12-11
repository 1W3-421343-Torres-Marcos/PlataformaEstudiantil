package com.codepath.academic.infrastructure.client;

import com.codepath.academic.domain.port.AiCalibrationGateway;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * Adaptador exclusivo del perfil dev-f2-no-ai para probar F2 sin ms-ai levantado:
 * simula calibracion aprobada y cero evaluaciones diferidas pendientes, manteniendo real
 * RestGamificationClosureGateway contra ms-gamification.
 * IMPORTANTE (F3.4+): en ejecucion real con ms-ai levantado en :8084, ms-academic debe
 * arrancar SIN el perfil dev-f2-no-ai para usar RestAiCalibrationGateway fail-closed real.
 */
@Component
@Profile("dev-f2-no-ai")
public class DevF2NoAiCalibrationGateway implements AiCalibrationGateway {

    private static final Logger log = LoggerFactory.getLogger(DevF2NoAiCalibrationGateway.class);

    @PostConstruct
    void warnActiveProfile() {
        log.warn("PERFIL dev-f2-no-ai ACTIVO: ms-ai simulado (calibracion=true); cierre contra ms-gamification permanece REAL.");
    }

    @Override
    public boolean isCalibrationApproved(UUID courseId) {
        return true;
    }

    @Override
    public boolean hasPendingDeferredScores(UUID courseId) {
        return false;
    }
}
