import re
from dataclasses import dataclass
from difflib import SequenceMatcher

from tree_sitter import Language, Parser
import tree_sitter_cpp as tscpp
import tree_sitter_java as tsjava
import tree_sitter_javascript as tsjs
import tree_sitter_python as tspython

_LANGUAGES: dict[str, Language] = {
    "python": Language(tspython.language()),
    "py": Language(tspython.language()),
    "java": Language(tsjava.language()),
    "javascript": Language(tsjs.language()),
    "js": Language(tsjs.language()),
    "cpp": Language(tscpp.language()),
    "c++": Language(tscpp.language()),
}

_FENCE_RE = re.compile(r"```[a-zA-Z0-9_+-]*\n(.*?)```", re.DOTALL)


@dataclass(frozen=True)
class AntiLeakEvaluation:
    leak_detected: bool
    similarity_pct: float
    ast_similarity_pct: float
    text_similarity_pct: float
    reason: str


class AntiLeakFilter:
    """
    Filtro anti-fuga (RF-IA-20, PAR-11):
    Combina comparacion estructural AST via tree-sitter (normalizando identificadores/literales)
    y similitud de texto normalizado contra la solucion de referencia.
    """

    def evaluate(
        self,
        *,
        candidate_reply: str,
        reference_solution: str | None,
        language: str,
        risk_level: str,
        par11_threshold: float,
    ) -> AntiLeakEvaluation:
        code_blocks = self._extract_code_blocks(candidate_reply)

        if risk_level == "HIGH" and any(self._is_nontrivial_code(b) for b in code_blocks):
            return AntiLeakEvaluation(
                leak_detected=True,
                similarity_pct=100.0,
                ast_similarity_pct=100.0,
                text_similarity_pct=0.0,
                reason="HIGH_RISK_CODE_BLOCK_FORBIDDEN",
            )

        if not reference_solution or not reference_solution.strip():
            return AntiLeakEvaluation(
                leak_detected=False,
                similarity_pct=0.0,
                ast_similarity_pct=0.0,
                text_similarity_pct=0.0,
                reason="NO_REFERENCE",
            )

        candidate_code = "\n".join(code_blocks) if code_blocks else candidate_reply
        ast_sim = self._ast_similarity(candidate_code, reference_solution, language)
        text_sim = self._text_similarity(candidate_code, reference_solution)
        max_sim = round(max(ast_sim, text_sim), 2)

        if max_sim > par11_threshold:
            return AntiLeakEvaluation(
                leak_detected=True,
                similarity_pct=max_sim,
                ast_similarity_pct=round(ast_sim, 2),
                text_similarity_pct=round(text_sim, 2),
                reason="EXCEEDS_PAR11_THRESHOLD",
            )

        return AntiLeakEvaluation(
            leak_detected=False,
            similarity_pct=max_sim,
            ast_similarity_pct=round(ast_sim, 2),
            text_similarity_pct=round(text_sim, 2),
            reason="ALLOWED",
        )

    def _ast_similarity(self, candidate: str, reference: str, language: str) -> float:
        lang = _LANGUAGES.get(language.strip().lower())
        if lang is None:
            return 0.0

        parser = Parser(lang)
        cand_nodes = self._extract_ast_tokens(parser, candidate)
        ref_nodes = self._extract_ast_tokens(parser, reference)
        if not cand_nodes or not ref_nodes:
            return 0.0

        seq_ratio = SequenceMatcher(None, cand_nodes, ref_nodes).ratio()
        ngrams_a = set(zip(cand_nodes, cand_nodes[1:], cand_nodes[2:]))
        ngrams_b = set(zip(ref_nodes, ref_nodes[1:], ref_nodes[2:]))
        if ngrams_a and ngrams_b:
            jaccard = len(ngrams_a & ngrams_b) / len(ngrams_a | ngrams_b)
        else:
            jaccard = seq_ratio

        return max(seq_ratio, jaccard) * 100.0

    @staticmethod
    def _extract_ast_tokens(parser: Parser, code: str) -> list[str]:
        tree = parser.parse(code.encode("utf-8"))
        tokens: list[str] = []
        stack = [tree.root_node]
        skip_types = {"comment", "line_comment", "block_comment", "ERROR"}
        while stack:
            node = stack.pop()
            if node.type in skip_types:
                continue
            if node.is_named:
                tokens.append(node.type)
            for child in reversed(node.children):
                stack.append(child)
        return tokens

    @staticmethod
    def _text_similarity(candidate: str, reference: str) -> float:
        norm_a = AntiLeakFilter._normalize_text(candidate)
        norm_b = AntiLeakFilter._normalize_text(reference)
        if not norm_a or not norm_b:
            return 0.0
        seq_ratio = SequenceMatcher(None, norm_a, norm_b).ratio()
        tok_a = set(re.findall(r"[a-z0-9_]+", norm_a))
        tok_b = set(re.findall(r"[a-z0-9_]+", norm_b))
        jaccard = (len(tok_a & tok_b) / len(tok_a | tok_b)) if (tok_a and tok_b) else 0.0
        return max(seq_ratio, jaccard) * 100.0

    @staticmethod
    def _normalize_text(text: str) -> str:
        no_comments = re.sub(r"(#.*$|//.*$|/\*.*?\*/)", " ", text, flags=re.MULTILINE | re.DOTALL)
        return re.sub(r"\s+", " ", no_comments).strip().lower()

    @staticmethod
    def _extract_code_blocks(text: str) -> list[str]:
        return [m.strip() for m in _FENCE_RE.findall(text) if m.strip()]

    @staticmethod
    def _is_nontrivial_code(block: str) -> bool:
        lines = [ln.strip() for ln in block.splitlines() if ln.strip()]
        return len(lines) >= 2 or any(kw in block for kw in ("return ", "def ", "class ", "for ", "while "))
