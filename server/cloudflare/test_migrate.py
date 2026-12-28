"""Offline tests only. Run python3 -B -m unittest discover -s server/cloudflare -p test_migrate.py."""
import contextlib
import io
import json
from pathlib import Path
import sqlite3
import tempfile
import unittest
from unittest.mock import patch
from urllib.parse import parse_qs, urlparse

import migrate as m


def row(i, table="profiles"):
    return {"$id": f"r{i}", "$createdAt": "2026-01-01T00:00:00Z", "$updatedAt": "2026-01-02T00:00:00Z",
            "$tableId": table, "$databaseId": "openwatch", "$permissions": ["read"], "name": "sample ☕",
            "nested": [True, None, {"value": i}], "userId": f"u{i}"}


class Source(m.Appwrite):
    def __init__(self, size=61):
        self.tables = {"profiles": [row(i) for i in range(size)], "empty": []}
        shared = row(0, "shares")
        del shared["userId"]
        shared["ownerId"] = "one"
        self.tables["shares"] = [shared]

    def page(self, table=None, limit=m.PAGE, after=None):
        items = self.tables[table] if table else [{"$id": name} for name in self.tables]
        start = 0 if after is None else [r["$id"] for r in items].index(after) + 1
        # Deliberately short pages to exercise cursors on both table and row endpoints.
        return items[start:start + min(limit, 2)], len(items)


class Database:
    def __init__(self):
        self.db = sqlite3.connect(":memory:")
        self.db.row_factory = sqlite3.Row
        self.db.executescript(Path(__file__).with_name("schema.sql").read_text())
        self.inserts = 0

    def query(self, sql, params):
        assert sql.startswith(("INSERT INTO", "SELECT "))
        assert len(params) < 100
        if sql.startswith("INSERT"):
            self.inserts += 1
        return list(self.db.execute(sql, params))


class MigrationTest(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.file = Path(directory.name) / "test.ndjson"
        self.db = Database()
        self.addCleanup(self.db.db.close)
        network = patch.object(m, "request", side_effect=AssertionError("Network is disabled"))
        self.addCleanup(network.stop)
        network.start()

    def test_roundtrip_private_snapshot_and_idempotent_resume(self):
        expected = m.export(Source(), self.file)
        self.assertEqual(self.file.stat().st_mode & 0o777, 0o600)
        self.assertEqual(expected, {"profiles": 61, "empty": 0, "shares": 1})
        with self.file.open("rb") as stream:
            self.assertEqual(m.copy_rows(stream, self.db), (expected, 0))
            before = self.db.inserts
            self.assertEqual(m.copy_rows(stream, self.db), (expected, 62))
            self.assertEqual(self.db.inserts, before)
        self.assertNotIn("$permissions", self.file.read_text())
        records = self.db.query("SELECT * FROM openwatch_rows WHERE row_id=?", ["r0"])
        self.assertEqual(len(records), 2)
        by_table = {r["table_id"]: r for r in records}
        self.assertIsNone(by_table["shares"]["owner_id"])
        self.assertEqual(by_table["profiles"]["owner_id"], "u0")
        self.assertEqual(json.loads(by_table["profiles"]["data"])["nested"], row(0)["nested"])
        self.assertEqual(by_table["profiles"]["created_at"], row(0)["$createdAt"])

    def test_conflicts_abort_before_any_insert(self):
        m.export(Source(), self.file)
        self.db.query("INSERT INTO openwatch_rows VALUES (?,?,?,?,?,?)",
                      ["shares", "r0", None, "{}", "2026-01-01", "2026-01-02"])
        with self.file.open("rb") as stream, self.assertRaises(m.MigrationError):
            m.copy_rows(stream, self.db)
        self.assertEqual(self.db.inserts, 1)
        self.assertEqual(self.db.query("SELECT data FROM openwatch_rows", [])[0][0], "{}")

    def test_interrupted_import_is_restartable(self):
        m.export(Source(), self.file)
        with self.file.open("rb") as stream:
            original = self.db.query

            def interrupt(sql, params):
                if self.db.inserts and sql.startswith("INSERT"):
                    raise m.MigrationError("Interrupted")
                return original(sql, params)

            with patch.object(self.db, "query", side_effect=interrupt), self.assertRaises(m.MigrationError):
                m.copy_rows(stream, self.db)
            self.assertEqual(m.copy_rows(stream, self.db)[1], 12)

    def test_checksum_mismatch_or_partial_copy_aborts_before_target_access(self):
        m.export(Source(3), self.file)
        raw = self.file.read_bytes()
        for value in (raw.replace(b"sample", b"edited"), raw[:-17], raw + b"extra"):
            with patch.object(self.db, "query") as query, self.assertRaises((m.MigrationError, ValueError)):
                m.copy_rows(io.BytesIO(value), self.db)
            query.assert_not_called()

    def test_missing_rows_fail_verification_and_existing_export_is_preserved(self):
        m.export(Source(2), self.file)
        with self.file.open("rb") as stream, self.assertRaises(m.MigrationError):
            m.compare(self.db, *m.inspect(stream))
        saved = self.file.read_bytes()
        with self.assertRaises(FileExistsError):
            m.export(Source(0), self.file)
        self.assertEqual(saved, self.file.read_bytes())

    def test_pagination_detects_duplicates_and_missing_pages(self):
        for pages in [([row(1)], [row(1)]), ([row(1)], [])]:
            source = Source()
            with patch.object(source, "page", side_effect=[(page, 2) for page in pages]):
                with self.assertRaises(m.MigrationError):
                    list(source.pages("profiles"))

    def test_source_api_is_read_only_and_uses_opaque_cursors(self):
        source = m.Appwrite.__new__(m.Appwrite)
        source.headers = {}
        with patch.object(m, "request", return_value={"rows": [], "total": 0}) as call:
            source.page("profiles", after="r12")
        url, headers = call.call_args.args
        self.assertEqual(headers, {})
        self.assertEqual(url.split("?")[0], m.SOURCE + "/profiles/rows")
        queries = parse_qs(urlparse(url).query)["queries[]"]
        self.assertEqual(json.loads(queries[1]), {"method": "cursorAfter", "values": ["r12"]})

    def test_offline_verify_never_prints_row_values(self):
        m.export(Source(1), self.file)
        output = io.StringIO()
        with contextlib.redirect_stdout(output), contextlib.redirect_stderr(output):
            self.assertEqual(m.main(["verify", str(self.file), "--offline"]), 0)
            self.file.write_text("sample invalid private data")
            self.assertEqual(m.main(["verify", str(self.file), "--offline"]), 1)
        self.assertNotIn("sample", output.getvalue())
        self.assertNotIn(str(self.file), output.getvalue())


if __name__ == "__main__":
    unittest.main()
