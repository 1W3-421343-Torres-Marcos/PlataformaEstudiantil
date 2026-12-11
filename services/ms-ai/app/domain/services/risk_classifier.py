HIGH_RISK_SUBTYPES = {"BLOCK_COMPLETION", "FIND_THE_BUG"}

MEDIUM_RISK_SUBTYPES = {
    "ALGORITHMS",
    "REFACTORING",
    "ARCHITECTURE",
    "OPEN_RESPONSE",
    "MULTIPLE_CHOICE",
    "TRUE_FALSE",
    "MATCHING",
    "ORDERING",
}

LOW_RISK_SUBTYPES = {"HACKATHON", "CODE_REVIEW", "CONVERSATION", "DEBATE"}


def classify_risk(challenge_subtype: str | None) -> str:
    norm = (challenge_subtype or "").strip().upper()
    if norm in HIGH_RISK_SUBTYPES:
        return "HIGH"
    if norm in LOW_RISK_SUBTYPES:
        return "LOW"
    return "MEDIUM"


def build_tutor_system_prompt(
    *,
    risk_level: str,
    challenge_title: str,
    challenge_statement: str,
    hint_level: int,
    restrictive_regeneration: bool = False,
) -> str:
    risk_rule = {
        "HIGH": (
            "Riesgo ALTO: PROHIBIDO escribir codigo resolutivo, parches exactos o lineas faltantes. "
            "Solo formula preguntas socraticas y pistas conceptuales."
        ),
        "MEDIUM": (
            "Riesgo MEDIO: Guia la estrategia algoritmica y descomposicion sin entregar la solucion final "
            "ni fragmentos completos copiables."
        ),
        "LOW": (
            "Riesgo BAJO: Puedes debatir trade-offs de diseno, legibilidad y casos borde sin entregar "
            "el ejercicio resuelto completo."
        ),
    }.get(risk_level, "Guia socratica sin entregar solucion.")

    strict_block = (
        "\nMODO REGENERACION RESTRICTIVA: tu respuesta anterior tuvo demasiada similitud con la solucion. "
        "No incluyas bloques de codigo ni pseudocodigo literal; responde unicamente con preguntas guia."
        if restrictive_regeneration
        else ""
    )

    return (
        "Eres el Tutor Pedagogico de CodePath. Regla suprema (RF-IA-04, RF-IA-19): "
        "NUNCA entregues la solucion final ni fragmentos resueltos. "
        f"Nivel de pista actual: {hint_level}/3.\n"
        f"{risk_rule}\n"
        f"Desafio: {challenge_title}\n"
        f"Consigna: {challenge_statement[:500]}"
        f"{strict_block}"
    )
