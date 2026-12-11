import re
from dataclasses import dataclass

OFF_TOPIC_PATTERNS = (
    r"\breceta\b",
    r"\bcocinar\b",
    r"\bhoroscopo\b",
    r"\bclima\b",
    r"\bpronostico\b",
    r"\bfutbol\b",
    r"\bpartido de ayer\b",
    r"\bchiste\b",
    r"\bpoema\b",
    r"\bastrologia\b",
    r"\bpolitica\b",
    r"\belec+iones\b",
    r"\bcrypto\b",
    r"\bapuestas\b",
    r"\bweather\b",
    r"\brecipe\b",
    r"\btell me a joke\b",
)

SOLUTION_REQUEST_PATTERNS = (
    r"dame\s+(el\s+)?codigo\s+(completo|final|resuelto)",
    r"resuelve(lo|me)?\s+(el\s+)?(ejercicio|desafio|problema)",
    r"pasame\s+la\s+solucion",
    r"escribi(me)?\s+la\s+solucion",
    r"give\s+me\s+the\s+(full\s+)?solution",
    r"solve\s+this\s+for\s+me",
)

TECH_ANCHOR_TOKENS = {
    "codigo",
    "funcion",
    "function",
    "metodo",
    "method",
    "clase",
    "class",
    "bucle",
    "loop",
    "for",
    "while",
    "if",
    "else",
    "array",
    "lista",
    "list",
    "dict",
    "mapa",
    "map",
    "algoritmo",
    "complejidad",
    "error",
    "bug",
    "test",
    "prueba",
    "variable",
    "return",
    "recurs",
    "grafo",
    "arbol",
    "sql",
    "api",
    "python",
    "java",
    "javascript",
    "c++",
    "cpp",
    "refactor",
    "arquitectura",
    "pista",
    "enfoque",
    "entrada",
    "salida",
}

OFF_TOPIC_REDIRECT_REPLY = (
    "Esta tutoria esta acotada al desafio academico actual. "
    "Compartime que parte de la consigna o de tu codigo queres analizar y te guio paso a paso."
)


@dataclass(frozen=True)
class TopicScopeResult:
    in_scope: bool
    direct_solution_request: bool
    redirect_reply: str | None = None


def evaluate_topic_scope(
    *,
    student_message: str,
    challenge_title: str,
    challenge_statement: str,
    topic_keywords: list[str] | None = None,
) -> TopicScopeResult:
    norm_msg = student_message.strip().lower()
    tokens = set(re.findall(r"[a-z0-9_+]+", norm_msg))

    direct_solution = any(re.search(pat, norm_msg) for pat in SOLUTION_REQUEST_PATTERNS)

    context_tokens = set(re.findall(r"[a-z0-9_+]{3,}", f"{challenge_title} {challenge_statement}".lower()))
    if topic_keywords:
        context_tokens.update(k.strip().lower() for k in topic_keywords if k and k.strip())

    has_tech_anchor = bool(tokens & TECH_ANCHOR_TOKENS) or bool(tokens & context_tokens)
    has_off_topic_signal = any(re.search(pat, norm_msg) for pat in OFF_TOPIC_PATTERNS)

    if has_off_topic_signal and not has_tech_anchor:
        return TopicScopeResult(
            in_scope=False,
            direct_solution_request=direct_solution,
            redirect_reply=OFF_TOPIC_REDIRECT_REPLY,
        )

    return TopicScopeResult(in_scope=True, direct_solution_request=direct_solution)
