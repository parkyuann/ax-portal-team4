import json
import csv
import shutil
import tempfile
import unittest
import uuid
from pathlib import Path
from types import SimpleNamespace
from unittest.mock import Mock, patch

from ask_lab.audit import digest, SCHEMAS
from ask_lab.local_flow import LocalCatalog, LocalScope, LocalQuestionFlow


class LocalFlowTests(unittest.TestCase):
    def setUp(self):
        self.temp_parent = (Path(__file__).resolve().parent / ".tmp").resolve()
        self.temp_parent.mkdir(exist_ok=True)
        self.tmp = tempfile.TemporaryDirectory(dir=self.temp_parent)
        self.addCleanup(self.cleanup_fixture)
        self.pack = Path(self.tmp.name) / "pack"
        fixture = json.loads((Path(__file__).parent / "fixtures/catalog.json").read_text(encoding="utf-8"))
        for name, records in fixture["tables"].items():
            relative, columns = SCHEMAS[name]
            path = self.pack / relative
            path.parent.mkdir(parents=True, exist_ok=True)
            with path.open("w", encoding="utf-8", newline="") as stream:
                writer = csv.writer(stream)
                writer.writerow(columns.split(","))
                writer.writerows(records)
        settings = self.pack / "06_설정/settings.json"
        settings.parent.mkdir(parents=True)
        settings.write_text(json.dumps({"ask_confidence_threshold": .6, "ask_candidates": 3,
                                        "base_path": "/portal"}), encoding="utf-8")
        catalog = []
        for i, row in enumerate(fixture["tables"]["documents"], 1):
            path = self.pack / "08_문서" / row[4]
            # Hash/path tests only. These bytes are intentionally NOT valid PDFs;
            # the real PDF extractor/model is not exercised by this unit fixture.
            path.write_bytes(b"synthetic-unit-fixture-not-a-pdf")
            catalog.append({"doc_id": f"D{i:02}", "document_title": row[0], "file": row[4],
                            "business_raw": row[2], "status": "EXTRACTED", "page_count": 6,
                            "pdf_sha256": digest(path)})
        manifest = {"catalog": catalog, "files": {}}
        self.search = SimpleNamespace(manifest=manifest, version="synthetic-unit-index",
                                      search=Mock(return_value={"status": "RELATED_PASSAGES", "results": [{"doc_id": "D03", "page": 3}]}))
        self.catalog = LocalCatalog(self.pack, self.search)
        self.scope = LocalScope(self.catalog.content_version, frozenset(self.catalog.intents),
                                frozenset(self.catalog.qa), frozenset(["D01", "D02", "D03", "D04"]),
                                frozenset(["/my-tasks"]))

    def cleanup_fixture(self):
        target = Path(self.tmp.name).resolve()
        if not target.is_relative_to(self.temp_parent) or target == self.temp_parent:
            raise ValueError("Test cleanup escaped workspace")
        self.tmp.cleanup()

    def flow(self, key):
        factory = Mock(return_value=lambda q: [{"intent_key": key, "score": .9}])
        return LocalQuestionFlow(self.catalog, factory), factory

    def select(self, flow, key, scope=None):
        scope = scope or self.scope
        result = flow.begin("테스트 질문", scope)
        return flow.select(result["ticket"], key, scope)

    def test_privacy_before_scope_model_ticket_and_no_input_echo(self):
        flow, factory = self.flow("privacy")
        result = flow.begin("900101-1234567", None)
        self.assertEqual(result, {"status": "PRIVACY_WARNING", "candidates": []})
        self.assertIsNone(flow.pending)
        factory.assert_not_called()
        self.search.search.assert_not_called()

    def test_ranker_examples_are_filtered_and_unknown_output_rejected(self):
        flow, factory = self.flow("annual_leave")
        scope = LocalScope(self.scope.content_version, frozenset(["annual_leave"]), self.scope.qa_keys,
                           self.scope.doc_ids, self.scope.screen_paths)
        flow.begin("반차 규정", scope)
        self.assertTrue(all(r["intent_key"] == "annual_leave" for r in factory.call_args.args[0]))
        other, _ = self.flow("expense")
        with self.assertRaises(ValueError):
            other.begin("질문", scope)

    def test_qareference_and_invalid_source_page(self):
        flow, _ = self.flow("annual_leave")
        result = self.select(flow, "annual_leave")
        self.assertEqual(result["status"], "QA_REFERENCE")
        self.assertEqual(result["qa_reference"]["qa_key"], "QA-01")
        self.assertTrue(result["reference_only"])
        self.catalog.qa["QA-01"]["source_page"] = "999"
        with self.assertRaises(ValueError):
            self.select(flow, "annual_leave")

    def test_qa_source_scope_and_screen_scope_fail_closed(self):
        flow, _ = self.flow("annual_leave")
        scope = LocalScope(self.scope.content_version, self.scope.intent_keys, self.scope.qa_keys,
                           frozenset(["D02"]), self.scope.screen_paths)
        with self.assertRaises(PermissionError):
            self.select(flow, "annual_leave", scope)
        flow, _ = self.flow("my_tasks")
        no_screen = LocalScope(self.scope.content_version, self.scope.intent_keys, self.scope.qa_keys,
                               self.scope.doc_ids, frozenset())
        with self.assertRaises(PermissionError):
            self.select(flow, "my_tasks", no_screen)

    def test_trip_and_expense_never_return_default_qa(self):
        for key in ("expense", "business_trip"):
            flow, _ = self.flow(key)
            result = self.select(flow, key)
            self.assertEqual(result["status"], "REVIEW_REQUIRED")
            self.assertNotIn("qa_reference", result)

    def test_ticket_is_bound_to_offered_candidates_scope_and_single_use(self):
        flow, _ = self.flow("annual_leave")
        candidate = flow.begin("반차", self.scope)
        with self.assertRaises(PermissionError):
            flow.select(candidate["ticket"], "expense", self.scope)
        candidate = flow.begin("반차", self.scope)
        changed = LocalScope(self.scope.content_version, self.scope.intent_keys, self.scope.qa_keys,
                             frozenset(["D01"]), self.scope.screen_paths)
        with self.assertRaises(PermissionError):
            flow.select(candidate["ticket"], "annual_leave", changed)
        candidate = flow.begin("반차", self.scope)
        flow.select(candidate["ticket"], "annual_leave", self.scope)
        with self.assertRaises(PermissionError):
            flow.select(candidate["ticket"], "annual_leave", self.scope)

    def test_source_change_blocks_old_qa_and_document_errors_do_not_become_noanswer(self):
        flow, _ = self.flow("annual_leave")
        candidate = flow.begin("반차", self.scope)
        actual = digest
        with patch("ask_lab.local_flow.digest", side_effect=lambda p: "changed" if Path(p).name == "qa.csv" else actual(p)):
            with self.assertRaises(ValueError):
                flow.select(candidate["ticket"], "annual_leave", self.scope)
        flow, _ = self.flow("privacy")
        self.search.search.side_effect = RuntimeError("injected")
        with self.assertRaises(RuntimeError):
            self.select(flow, "privacy")

    def test_document_and_screen_reference_dispatch(self):
        flow, _ = self.flow("privacy")
        self.assertEqual(self.select(flow, "privacy")["status"], "DOCUMENT_REFERENCES")
        self.assertEqual(self.search.search.call_args.args[1], ["D03"])
        flow, _ = self.flow("my_tasks")
        self.assertEqual(self.select(flow, "my_tasks")["screen_path"], "/my-tasks")

    def test_empty_unknown_stale_scope_and_ranker_failure_do_not_create_ticket(self):
        flow, factory = self.flow("annual_leave")
        with self.assertRaises(PermissionError):
            flow.begin("질문", None)
        with self.assertRaises(ValueError):
            flow.begin("질문", LocalScope("stale", self.scope.intent_keys, self.scope.qa_keys,
                                         self.scope.doc_ids, self.scope.screen_paths))
        factory.side_effect = RuntimeError("model failed")
        with self.assertRaises(RuntimeError):
            flow.begin("질문", self.scope)
        self.assertIsNone(flow.pending)

    def test_copied_source_update_blocks_old_instance_and_new_instance_reads_new_reference(self):
        root = (Path("tests/.tmp") / ("flow-update-" + uuid.uuid4().hex)).resolve()
        if not root.is_relative_to(Path("tests/.tmp").resolve()):
            raise ValueError("Test path escaped workspace")
        try:
            pack = root / "pack"
            shutil.copytree(self.pack, pack)
            old = LocalCatalog(pack, self.search)
            scope = LocalScope(old.content_version, self.scope.intent_keys, self.scope.qa_keys,
                               self.scope.doc_ids, self.scope.screen_paths)
            flow = LocalQuestionFlow(old, lambda ex: lambda q: [{"intent_key": "annual_leave", "score": .9}])
            ticket = flow.begin("반차", scope)["ticket"]
            path = pack / "07_물어보기/qa.csv"
            with path.open(encoding="utf-8-sig", newline="") as stream:
                reader = csv.DictReader(stream)
                fields, records = reader.fieldnames, list(reader)
            records[0]["answer"] = "개발 복사본의 새 참고 자료"
            with path.open("w", encoding="utf-8-sig", newline="") as stream:
                writer = csv.DictWriter(stream, fieldnames=fields)
                writer.writeheader()
                writer.writerows(records)
            with self.assertRaises(ValueError):
                flow.select(ticket, "annual_leave", scope)
            new = LocalCatalog(pack, self.search)
            self.assertNotEqual(old.content_version, new.content_version)
            fresh_scope = LocalScope(new.content_version, scope.intent_keys, scope.qa_keys,
                                     scope.doc_ids, scope.screen_paths)
            self.assertEqual(new.qa_reference("QA-01", fresh_scope)["text"], records[0]["answer"])
        finally:
            if root.exists():
                if not root.resolve().is_relative_to(Path("tests/.tmp").resolve()):
                    raise ValueError("Test cleanup escaped workspace")
                shutil.rmtree(root)


if __name__ == "__main__":
    unittest.main()
