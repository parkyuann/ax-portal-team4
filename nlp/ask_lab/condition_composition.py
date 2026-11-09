"""Finite reviewed literal combinations; no regex/NLP inference or LLM calls."""
import json
import math
from itertools import product

from .audit import digest
from .condition_rules import ExactConditionRules, expression_key


class ComposedConditionRules(ExactConditionRules):
    """Expand explicitly listed literal parts into full expressions at load time.

    Each resulting sentence remains an exact whole-expression match. Negation,
    missing parts, extra clauses and unseen paraphrases are not inferred. Rules
    retain the same source/version/scope checks and remain opt-in experiments.
    """
    MAX_COMBINATIONS_PER_TEMPLATE = 64
    MAX_EXPRESSIONS = 256

    def __init__(self, rule_file):
        super().__init__(rule_file)
        payload = json.loads(self.path.read_text(encoding="utf-8"))
        self.exact_keys = frozenset(self.expressions)
        for rule in payload["rules"]:
            for parts in rule.get("literal_templates", []):
                if not isinstance(parts, list) or not parts:
                    raise ValueError("Nonempty literal template parts required")
                if any(not isinstance(options, list) or not options
                       or any(not isinstance(text, str) or not text.strip() or len(text) > 1000
                              for text in options) for options in parts):
                    raise ValueError("Only nonempty literal alternatives are supported")
                if math.prod(len(options) for options in parts) > self.MAX_COMBINATIONS_PER_TEMPLATE:
                    raise ValueError("Literal combination limit exceeded")
                for chosen in product(*parts):
                    text = " ".join(chosen)
                    if len(text) > 1000:
                        raise ValueError("Composed expression exceeds question limit")
                    key = expression_key(text)
                    existing = self.expressions.get(key)
                    if existing is not None and existing["rule_id"] != rule["rule_id"]:
                        raise ValueError("Ambiguous literal composition")
                    self.expressions[key] = rule
                    if len(self.expressions) > self.MAX_EXPRESSIONS:
                        raise ValueError("Expression limit exceeded")
        if digest(self.path) != self.version:
            raise ValueError("Rule file changed during loading")

    def resolve(self, question, intent_key, catalog, scope):
        result = super().resolve(question, intent_key, catalog, scope)
        if result["status"] in ("QA_REFERENCE", "DOCUMENT_REFERENCES"):
            result["connection_method"] = "REVIEWED_LITERAL_COMPOSITION_AND_BOUND_SOURCE"
            result["matched_by"] = ("EXACT_FORM" if expression_key(question) in self.exact_keys
                                    else "LITERAL_COMPOSITION")
        return result
