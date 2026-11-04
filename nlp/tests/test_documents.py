import unittest
import json
import shutil
import uuid
from pathlib import Path
from unittest.mock import Mock, patch

from ask_lab.documents import DocumentSearch, split_page, main


class CharacterTokenizer:
    def encode(self, text, **kwargs):
        return list(text)


class DocumentTests(unittest.TestCase):
    def test_setup_failure_retains_all_rows_and_does_not_log_error_message(self):
        root = Path("tests/.tmp") / ("documents-" + uuid.uuid4().hex)
        root.mkdir(parents=True)
        try:
            dataset = root / "cases.csv"
            dataset.write_text("case_id,policy\na,SUPPORTED\nb,UNSUPPORTED\n", encoding="utf-8")
            output = root / "output"
            with patch("sys.argv", ["documents", "evaluate", "--index", str(root / "index"),
                                     "--dataset", str(dataset), "--output", str(output)]), \
                 patch("ask_lab.documents.DocumentSearch", side_effect=RuntimeError("sensitive detail")):
                self.assertEqual(main(), 1)
            data = (output / "predictions.json").read_text(encoding="utf-8")
            self.assertNotIn("sensitive detail", data)
            self.assertEqual(len(json.loads(data)), 4)
            self.assertTrue(all(r["status"] == "ERROR" for r in json.loads(data)))
        finally:
            resolved = root.resolve()
            if not resolved.is_relative_to(Path("tests/.tmp").resolve()):
                raise ValueError("Temporary test path escaped workspace")
            shutil.rmtree(resolved)

    def make_search(self):
        search = DocumentSearch.__new__(DocumentSearch)
        search.version = "version"
        search.known_docs = {"D01", "D02"}
        search.chunks = [{"doc_id": "D01", "chunk_id": "a", "text": "휴가"},
                         {"doc_id": "D02", "chunk_id": "b", "text": "출장"}]
        from ask_lab.baseline import features
        search.lexical = [features(c["text"]) for c in search.chunks]
        search.encoder = Mock()
        search.encoder.tokenizer = CharacterTokenizer()
        return search

    def test_scope_is_applied_before_ranking_and_not_relaxed(self):
        search = self.make_search()
        result = search.search("출장", ["D01"], "version", "keyword")
        self.assertEqual([r["doc_id"] for r in result["results"]], ["D01"])
        self.assertEqual(search.search("출장", [], "version")["status"], "ACCESS_DENIED")
        for scope in (None, ["unknown"]):
            with self.assertRaises(PermissionError):
                search.search("출장", scope, "version")
        with self.assertRaises(ValueError):
            search.search("출장", ["D01"], "stale")
        search.encoder.encode.assert_not_called()

    def test_privacy_blocks_before_encoder_and_does_not_echo(self):
        search = self.make_search()
        result = search.search("900101-1234567", None, "stale")
        self.assertEqual(result, {"status": "PRIVACY_WARNING", "results": []})
        search.encoder.encode.assert_not_called()
        result = search.search("주민번호 처리 규정", ["D01"], "version", "keyword")
        self.assertEqual(result["status"], "RELATED_PASSAGES")

    def test_nonfinite_scores_and_overlong_questions_are_errors(self):
        search = self.make_search()
        with patch("ask_lab.documents.cosine", return_value=float("nan")):
            with self.assertRaises(ValueError):
                search.search("출장", ["D01"], "version", "keyword")
        with self.assertRaises(ValueError):
            search.search("가" * 513, ["D01"], "version")
        search.encoder.encode.assert_not_called()

    def test_split_preserves_offsets_page_and_all_body_characters_without_truncation(self):
        body = "가" * 90 + "\n" + "나" * 70 + "\n"
        page = {"doc_id": "D02", "document_title": "doc", "document_version": "abcdef" * 12,
                "pdf_sha256": "sha", "business_raw": "", "page": 3, "text_sha256": "textsha",
                "text": "doc |  가상의 예시 문서\n3 쪽\n" + body}
        chunks = split_page(page, CharacterTokenizer(), limit=40)
        self.assertGreater(len(chunks), 1)
        self.assertEqual("".join(c["text"] for c in chunks), body)
        for c in chunks:
            self.assertEqual(c["page"], 3)
            self.assertEqual(c["text"], page["text"][c["start"]:c["end"]])
            self.assertLessEqual(c["token_count"], 40)


if __name__ == "__main__":
    unittest.main()
