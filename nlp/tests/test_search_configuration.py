import copy
import importlib.util
import json
import io
import re
from pathlib import Path
import tempfile
from types import SimpleNamespace
import unittest
from unittest.mock import patch, MagicMock

from ask_lab.supplies_expansion import configured_rules, expansion_for, load_rules, supported_intent_ids


ROOT = Path(__file__).resolve().parents[1]
spec = importlib.util.spec_from_file_location("scope_scores", ROOT / "tools/measure_ask_scope_scores.py")
scope_scores = importlib.util.module_from_spec(spec)
spec.loader.exec_module(scope_scores)


class SearchConfigurationTests(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.path = Path(self.temp.name) / "rules.json"
        self.defaults = json.loads((ROOT / "ask_lab/config/supplies_expansion.json").read_text(encoding="utf-8"))

    def write(self, value):
        self.path.write_text(json.dumps(value, ensure_ascii=False), encoding="utf-8")
        return self.path

    def test_custom_items_actions_and_anchors_need_no_code_change(self):
        custom = copy.deepcopy(self.defaults)
        custom.update(items=["widget"], anchorTerms=["equipment"],
                      replacementSuffix="equipment return replace", applicationSuffix="equipment request")
        custom["patterns"].update(replace="replace", apply="request")
        rules = load_rules(self.write(custom))
        self.assertEqual(expansion_for("widget replace", rules).suffix, "equipment return replace")
        self.assertEqual(expansion_for("widget request", rules).suffix, "equipment request")
        self.assertIsNone(expansion_for("의자 교체", rules).suffix)
        self.assertEqual(supported_intent_ids([dict(intentId="91", question="equipment request")], rules), {"91"})

    def test_external_configuration_path_is_used(self):
        self.write(self.defaults)
        with patch.dict("os.environ", {"NLP_SUPPLIES_EXPANSION_CONFIG": str(self.path)}):
            self.assertEqual(configured_rules(), load_rules(self.path))

    def test_missing_malformed_and_empty_matching_rules_are_rejected(self):
        with self.assertRaises(FileNotFoundError):
            load_rules(self.path)
        for mutate in (lambda d: d.pop("anchorTerms"),
                       lambda d: d.update(items=[]),
                       lambda d: d["patterns"].update(replace="["),
                       lambda d: d["patterns"].update(replace=".*")):
            data = copy.deepcopy(self.defaults)
            mutate(data)
            with self.subTest(data=data), self.assertRaises((ValueError, re.error)):
                load_rules(self.write(data))

    def test_probe_input_is_not_bound_to_existing_seed_keys(self):
        probes = [dict(group="supported", expectedIntentKey="new_equipment", question="widget request"),
                  dict(group="unsupported", expectedIntentKey=None, question="outside scope")]
        self.assertEqual(scope_scores.load_probes(self.write(probes)), probes)

    def test_invalid_probe_labels_and_questions_are_rejected(self):
        for probes in ([], [dict(group="supported", expectedIntentKey=None, question="request")],
                       [dict(group="unsupported", expectedIntentKey="some_key", question="request")],
                       [dict(group="supported", expectedIntentKey="some_key", question=" ")]):
            with self.subTest(probes=probes), self.assertRaises(ValueError):
                scope_scores.load_probes(self.write(probes))

    def test_measurement_uses_input_questions_labels_and_denominators(self):
        probes = [dict(group="supported", expectedIntentKey="new_key", question="new question"),
                  dict(group="unsupported", expectedIntentKey=None, question="outside one"),
                  dict(group="unsupported", expectedIntentKey=None, question="outside two")]
        self.write(probes)
        db = MagicMock()
        db.__enter__.return_value = db
        db.execute.side_effect = [[(91, "seed example")], [], [(91, "new_key")]]
        # A fresh readable response is needed for each request.
        def reply(*args, **kwargs):
            context = MagicMock()
            context.__enter__.return_value = io.StringIO(json.dumps(dict(
                contentVersion="snapshot", modelVersion="model", intents=[dict(intentId="91", score=.8)], passages=[])))
            return context
        output = io.StringIO()
        with patch.dict("sys.modules", {"psycopg": SimpleNamespace(connect=lambda **kw: db)}), \
             patch.dict("os.environ", dict(PGHOST="test", PGDATABASE="test", PGUSER="test", PGPASSWORD="test")), \
             patch("sys.argv", ["measure", "--business-id", "1", "--input", str(self.path)]), \
             patch.object(scope_scores.urllib.request, "urlopen", side_effect=reply) as http, \
             patch("sys.stdout", output):
            scope_scores.main()
        result = json.loads(output.getvalue())
        self.assertEqual((result["supported"], result["unsupported"]), (1, 2))
        self.assertEqual(result["rows"][0]["expectedIntentKey"], "new_key")
        self.assertEqual(json.loads(http.call_args_list[0].args[0].data)["question"], "new question")


if __name__ == "__main__":
    unittest.main()
