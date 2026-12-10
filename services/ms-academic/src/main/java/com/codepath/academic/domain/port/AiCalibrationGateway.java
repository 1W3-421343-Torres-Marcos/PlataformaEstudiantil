package com.codepath.academic.domain.port;

import java.util.UUID;

/**
 * Puerto bloqueante hacia ms-ai para transiciones de ciclo de vida del curso (RF-IA-36, RF-CUR-08b).
 */
public interface AiCalibrationGateway {

    boolean isCalibrationApproved(UUID courseId);

    boolean hasPendingDeferredScores(UUID courseId);
}
