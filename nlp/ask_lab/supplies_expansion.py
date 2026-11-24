"""Conservative, opt-in item/action query expansion; never chooses a registered answer.

This is a small Korean rule set, not a general semantic parser. The caller retains
the original question and all authorization/snapshot boundaries. Health can explain
a replacement request; the presence of pain words alone is not an exclusion rule.
"""
from dataclasses import dataclass
import re
import json
import os
from functools import lru_cache
from pathlib import Path

PATTERN_KEYS = {"replace", "apply", "refund", "negated_after", "personal_shopping", "past_after", "medical_outcome"}


@dataclass(frozen=True)
class Rules:
    items: tuple[str, ...]
    anchor_terms: tuple[str, ...]
    replacement_suffix: str
    application_suffix: str
    strategy_version: str
    patterns: dict


def load_rules(path):
    """Load an explicit JSON configuration; invalid configuration must not widen matching."""
    data = json.loads(Path(path).read_text(encoding="utf-8"))
    required = {"items", "anchorTerms", "replacementSuffix", "applicationSuffix", "strategyVersion", "patterns"}
    if not isinstance(data, dict) or set(data) != required:
        raise ValueError("Invalid expansion configuration fields")
    for key in ("items", "anchorTerms"):
        if not isinstance(data[key], list) or not data[key] or any(not isinstance(v, str) or not v.strip() for v in data[key]):
            raise ValueError("Invalid expansion term list")
    for key in ("replacementSuffix", "applicationSuffix", "strategyVersion"):
        if not isinstance(data[key], str) or not data[key].strip():
            raise ValueError("Invalid expansion configuration string")
    patterns = data["patterns"]
    if not isinstance(patterns, dict) or set(patterns) != PATTERN_KEYS:
        raise ValueError("Invalid expansion pattern fields")
    if any(not isinstance(v, str) or not v.strip() for v in patterns.values()):
        raise ValueError("Invalid expansion pattern")
    compiled = {key: re.compile(value) for key, value in patterns.items()}
    if any(pattern.search("") for pattern in compiled.values()):
        raise ValueError("Expansion patterns must not match empty text")
    return Rules(tuple(data["items"]), tuple(data["anchorTerms"]), data["replacementSuffix"],
                 data["applicationSuffix"], data["strategyVersion"], compiled)


@lru_cache(maxsize=8)
def _cached_rules(path):
    return load_rules(path)


def configured_rules():
    path = os.environ.get("NLP_SUPPLIES_EXPANSION_CONFIG")
    return _cached_rules(str(Path(path) if path is not None else Path(__file__).parent / "config" / "supplies_expansion.json"))


@dataclass(frozen=True)
class Expansion:
    suffix: str | None
    reason: str


def _active(pattern, question, rules):
    """Reject negated or completed action mentions using configured patterns."""
    for match in pattern.finditer(question):
        tail = question[match.end():match.end()+18]
        if not rules.patterns["negated_after"].search(tail) and not rules.patterns["past_after"].search(tail):
            return True
    return False


def expansion_for(question, rules=None):
    rules = configured_rules() if rules is None else rules
    # Quoted mentions do not establish a requested action.
    text = re.sub(r'“[^”]*”|"[^"]*"|‘[^’]*’', " ", question)
    if not any(item in text for item in rules.items):
        return Expansion(None, "NO_KNOWN_ITEM")
    if rules.patterns["personal_shopping"].search(text):
        return Expansion(None, "PERSONAL_SHOPPING_OR_RECOMMENDATION")
    replacement = _active(rules.patterns["replace"], text, rules)
    application = _active(rules.patterns["apply"], text, rules)
    refund = _active(rules.patterns["refund"], text, rules)
    if refund:
        # Keep original candidates on explicit mixed requests too; do not displace expense.
        return Expansion(None, "REFUND_OR_MIXED_REQUEST")
    if rules.patterns["medical_outcome"].search(text):
        # Explicit treatment requests (including mixed requests) are not silently
        # reinterpreted as equipment policy. Pain as a reason does not match this.
        return Expansion(None, "MEDICAL_OR_MIXED_REQUEST")
    if replacement:
        return Expansion(rules.replacement_suffix, "REPLACEMENT_REQUEST")
    if application:
        return Expansion(rules.application_suffix, "APPLICATION_REQUEST")
    return Expansion(None, "NO_EXPLICIT_SUPPLIES_REQUEST")


def supported_intent_ids(rows, rules=None):
    """Resolve a unique supplies anchor from the current scoped examples, never a fixed ID.

    If the current examples contain no explicit supplies request or disagree on its
    intent, abstain rather than invent a mapping from the project-wide intent key.
    """
    rules = configured_rules() if rules is None else rules
    anchors = {row['intentId'] for row in rows
               if any(term in row['question'] for term in rules.anchor_terms)
               and not _active(rules.patterns["refund"], row['question'], rules)
               and (_active(rules.patterns["apply"], row['question'], rules) or _active(rules.patterns["replace"], row['question'], rules))}
    return anchors if len(anchors) == 1 else set()
