package com.codepath.academic.domain.port;

import java.util.UUID;

/**
 * Puerto bloqueante hacia ms-gamification para confirmar notas finales antes de archivar (RF-CUR-08b).
 */
public interface GamificationClosureGateway {

    boolean areFinalGradesConfirmed(UUID courseId);
}
