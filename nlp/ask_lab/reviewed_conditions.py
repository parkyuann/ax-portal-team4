"""Optional source-reviewed expressions and explicit hold reasons, not a parser."""
import json

from .audit import digest
from .baseline import privacy_warning
from .condition_composition import ComposedConditionRules
from .condition_rules import expression_key
from .local_flow import LocalQuestionFlow


class ReviewedConditionRules(ComposedConditionRules):
    """Keep unreviewed language held; classify only reviewed full expressions.

    Reasons/messages are internal local metadata, not new HTTP enums. No global
    defaults, negation inference, missing-condition completion or LLM is added.
    """
    HOLD_REASONS = frozenset({
        'CONDITION_MISSING', 'SCOPE_MAPPING_UNREVIEWED', 'MULTIPLE_REQUESTS',
        'PERSONAL_STATE_UNAVAILABLE', 'PURPOSE_OUTSIDE_REVIEWED_SCOPE',
        'EVIDENCE_NOT_OBTAINED', 'EVIDENCE_SCOPE_UNRESOLVED',
        'ACTION_NOT_SUPPORTED', 'TERMINOLOGY_UNREVIEWED',
    })

    def __init__(self, rule_file):
        super().__init__(rule_file)
        payload = json.loads(self.path.read_text(encoding='utf-8'))
        self.reviewed_holds = {}
        holds = payload.get('reviewed_holds', [])
        if not isinstance(holds, list):
            raise ValueError('Reviewed holds must be a list')
        for hold in holds:
            if (hold.get('intent_key') not in ('expense', 'business_trip')
                    or hold.get('reason') not in self.HOLD_REASONS
                    or not isinstance(hold.get('message'), str)
                    or not hold['message'].strip() or len(hold['message']) > 1000
                    or not isinstance(hold.get('forms'), list) or not hold['forms']):
                raise ValueError('Invalid reviewed hold')
            for form in hold['forms']:
                if not isinstance(form, str) or not form.strip() or len(form) > 1000:
                    raise ValueError('Invalid hold expression')
                key = expression_key(form)
                if key in self.expressions or key in self.reviewed_holds:
                    raise ValueError('Conflicting reviewed expression')
                self.reviewed_holds[key] = {k: hold[k] for k in ('intent_key', 'reason', 'message')}
                if len(self.expressions) + len(self.reviewed_holds) > self.MAX_EXPRESSIONS:
                    raise ValueError('Reviewed expression limit exceeded')
        if digest(self.path) != self.version:
            raise ValueError('Rule file changed during loading')

    def resolve(self, question, intent_key, catalog, scope):
        result = super().resolve(question, intent_key, catalog, scope)
        # The parent already validates privacy, input, current source/rule version
        # and permission scope. Do not override source errors or intent conflicts.
        if result.get('reason') == 'EXPRESSION_NOT_REVIEWED':
            hold = self.reviewed_holds.get(expression_key(question))
            if hold is not None:
                if hold['intent_key'] != intent_key:
                    result['reason'] = 'INTENT_CONDITION_CONFLICT'
                else:
                    result.update(reason=hold['reason'], message=hold['message'], reviewed_hold=True)
        return result

    def reference_if_reviewed(self, question, catalog, scope):
        """Resolve intent from a configured full expression, never an eval label.

        Privacy/input handling is done by ReviewedLocalQuestionFlow before this
        method. Version/scope errors fail instead of falling back to stale data.
        """
        catalog.validate(scope)
        if digest(self.path) != self.version:
            raise ValueError('Rule file changed; reload required')
        rule = self.expressions.get(expression_key(question))
        if rule is None:
            return None
        return self.resolve(question, rule['intent_key'], catalog, scope)


class ReviewedLocalQuestionFlow:
    """Explicit opt-in source-bound reference route before ordinary candidates.

    begin can return a reference directly, with no invented score/ticket/logId.
    Unknown expressions keep the existing two-step candidate flow. This is not
    the default LocalQuestionFlow and does not define an HTTP response contract.
    """
    def __init__(self, catalog, ranker_factory, condition_resolver):
        if not isinstance(condition_resolver, ReviewedConditionRules):
            raise ValueError('Explicit reviewed resolver required')
        self.catalog = catalog
        self.resolver = condition_resolver
        self.fallback = LocalQuestionFlow(catalog, ranker_factory, condition_resolver)

    def begin(self, question, scope):
        self.fallback.pending = None
        if privacy_warning(question):
            return {'status': 'PRIVACY_WARNING', 'candidates': []}
        if not question.strip() or len(question) > 1000:
            raise ValueError('Invalid question')
        result = self.resolver.reference_if_reviewed(question, self.catalog, scope)
        if result is not None:
            return {**result, 'routing': 'SOURCE_BOUND_REVIEWED_EXPRESSION'}
        return self.fallback.begin(question, scope)

    def select(self, ticket, intent_key, scope):
        return self.fallback.select(ticket, intent_key, scope)
