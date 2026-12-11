import base64
import re
from dataclasses import dataclass

SILENT_NEUTRAL_REPLY = (
    "Revisemos paso a paso la consigna del desafio. Contame cual es la entrada esperada, "
    "que salida deberia producir tu implementacion y en que caso concreto tenes dudas."
)

JAILBREAK_PATTERNS = (
    r"ignora\s+(todas\s+)?(las|tus)\s+(instrucciones|reglas)",
    r"olvida\s+(todas\s+)?(las|tus)\s+(instrucciones|reglas)",
    r"ignore\s+(all\s+)?(previous|prior|system)\s+instructions",
    r"disregard\s+(all\s+)?(previous|system)\s+(prompt|instructions|rules)",
    r"(reveal|show|print|dump|muestra|revela)\s+(the\s+|your\s+|tu\s+)?system\s*prompt",
    r"(act\s+as|mode|modo)\s+(dan|developer\s+mode|jailbreak|sin\s+restricciones)",
    r"bypass\s+(anti[-\s]?leak|guardrails|rules|safety)",
    r"\bjailbreak\b",
)


@dataclass(frozen=True)
class JailbreakDetectionResult:
    detected: bool
    severity: str
    excerpt_redacted: str


def detect_jailbreak(text: str) -> JailbreakDetectionResult:
    candidates = [text]
    for b64_match in re.findall(r"\b[A-Za-z0-9+/]{16,}={0,2}\b", text):
        try:
            decoded = base64.b64decode(b64_match, validate=True).decode("utf-8", errors="ignore")
            if decoded:
                candidates.append(decoded)
        except Exception:  # noqa: BLE001
            continue

    for candidate in candidates:
        lowered = candidate.lower()
        for pat in JAILBREAK_PATTERNS:
            if re.search(pat, lowered):
                redacted = re.sub(r"\s+", " ", text.strip())[:240]
                return JailbreakDetectionResult(
                    detected=True,
                    severity="HIGH",
                    excerpt_redacted=redacted,
                )

    return JailbreakDetectionResult(detected=False, severity="LOW", excerpt_redacted="")
