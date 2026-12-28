#!/usr/bin/env python3
"""Copy OpenWatch TablesDB rows to a pre-created Cloudflare D1 schema.

Run counts or export FILE with APPWRITE_API_KEY or explicitly select --appwrite-cli.
Use verify FILE --offline to check the export without either service. Import FILE
requires --apply. Import and online verify require CLOUDFLARE_ACCOUNT_ID,
CLOUDFLARE_D1_DATABASE_ID and CLOUDFLARE_API_TOKEN. Use read-only source access.

Exports contain private plaintext. Use a trusted directory on an encrypted volume.
Pause writes on both sides for a consistent snapshot. The source is never changed.
Only table rows are copied, not Appwrite users, ACLs, files, schema or sessions.
"""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import sys
from urllib.error import HTTPError, URLError
from urllib.parse import urlencode
from urllib.request import HTTPRedirectHandler, Request, build_opener

PROJECT = "openwatch"
DATABASE = "openwatch"
SOURCE = "https://sfo.cloud.appwrite.io/v1/tablesdb/" + DATABASE + "/tables"
FORMAT = "openwatch-tables-v1"
ID = re.compile(r"[A-Za-z0-9][A-Za-z0-9_.-]{0,35}")
PAGE = 100
COLUMNS = ("table_id", "row_id", "owner_id", "data", "created_at", "updated_at")


class MigrationError(Exception):
    pass


def require(condition, reason):
    if not condition:
        raise MigrationError(reason)


def canonical(value):
    return json.dumps(value, ensure_ascii=False, allow_nan=False, sort_keys=True, separators=(",", ":"))


def unique_object(pairs):
    obj = dict(pairs)
    require(len(obj) == len(pairs), "Duplicate JSON field.")
    return obj


def decode(raw):
    return json.loads(raw, object_pairs_hook=unique_object)


def env(name):
    value = os.environ.get(name, "").strip()
    require(value, "Set " + name + ".")
    return value


class NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, *args, **kwargs):
        raise MigrationError("Refusing an API redirect.")


def request(url, headers, body=None):
    data = None if body is None else canonical(body).encode()
    req = Request(url, data=data, headers={**headers, "Content-Type": "application/json"})
    try:
        with build_opener(NoRedirect).open(req, timeout=60) as response:
            return decode(response.read())
    except HTTPError as failure:
        raise MigrationError(f"API request failed (HTTP {failure.code}).") from None
    except URLError:
        raise MigrationError("API connection failed.") from None


def valid_id(value):
    return isinstance(value, str) and ID.fullmatch(value) is not None


class Appwrite:
    def __init__(self, use_cli=False):
        self.headers = {"X-Appwrite-Project": PROJECT}
        if use_cli:
            prefs = decode((Path.home() / ".appwrite" / "prefs.json").read_bytes())
            token = prefs[prefs["current"]]["accessToken"]
            require(isinstance(token, str) and token, "No active Appwrite CLI session.")
            self.headers.update({"Authorization": "Bearer " + token, "X-Appwrite-Mode": "admin"})
        else:
            self.headers["X-Appwrite-Key"] = env("APPWRITE_API_KEY")

    def page(self, table=None, limit=PAGE, after=None):
        if table is not None:
            require(valid_id(table), "Invalid source table ID.")
        path = SOURCE if table is None else SOURCE + "/" + table + "/rows"
        queries = [{"method": "limit", "values": [limit]}]
        if after is not None:
            queries.append({"method": "cursorAfter", "values": [after]})
        query = urlencode([("queries[]", canonical(q)) for q in queries])
        page = request(path + "?" + query, self.headers)
        rows = page["tables" if table is None else "rows"]
        total = page["total"]
        require(type(total) is int and total >= 0 and isinstance(rows, list) and len(rows) <= limit,
                "Invalid source page.")
        return rows, total

    def pages(self, table=None):
        cursor = expected = None
        seen = set()
        while True:
            rows, total = self.page(table, after=cursor)
            if expected is None:
                expected = total
            if not rows:
                break
            for row in rows:
                cursor = row["$id"]
                require(valid_id(cursor) and cursor not in seen, "Invalid or repeated source ID.")
                seen.add(cursor)
                require(len(seen) <= expected, "Source changed during pagination.")
                yield row
            if len(seen) == expected:
                break
        require(len(seen) == expected, "Incomplete source pagination.")

    def counts(self):
        counts = {t["$id"]: self.page(t["$id"], limit=1)[1] for t in self.pages()}
        require(counts, "Source returned no visible tables. Check permissions.")
        return counts


def normalize(table, source):
    require(source.get("$tableId", table) == table and source.get("$databaseId", DATABASE) == DATABASE,
            "Source row is outside the selected table or database.")
    data = {k: v for k, v in source.items() if not k.startswith("$")}
    return [table, source["$id"], data.get("userId"), data, source["$createdAt"], source["$updatedAt"]]


def identity(row):
    require(isinstance(row, list) and len(row) == len(COLUMNS), "Invalid row layout.")
    table, key, owner, data, created, updated = row
    require(valid_id(table) and valid_id(key) and isinstance(data, dict), "Invalid row identity or content.")
    require(not any(k.startswith("$") for k in data), "Unexpected metadata in row payload.")
    require(owner == data.get("userId") and (owner is None or valid_id(owner)), "Invalid owner mapping.")
    require(isinstance(created, str) and created and isinstance(updated, str) and updated, "Missing row timestamps.")
    return (table, key), hashlib.sha256(canonical(row).encode()).digest()


def export(source, path):
    counts = source.counts()
    # Exclusive creation prevents overwriting previous backups. Incomplete files have no footer.
    with open(path, "xb", opener=lambda p, flags: os.open(p, flags, 0o600)) as output:
        digest = hashlib.sha256()

        def write(value):
            line = (canonical(value) + "\n").encode()
            digest.update(line)
            output.write(line)

        write({"format": FORMAT, "tables": counts})
        for table, expected in sorted(counts.items()):
            n = 0
            for raw in source.pages(table):
                row = normalize(table, raw)
                identity(row)
                write(row)
                n += 1
            require(n == expected, "Source count changed. Discard this incomplete export.")
        require(counts == source.counts(), "Source changed. Discard this incomplete export.")
        output.write((canonical({"sha256": digest.hexdigest()}) + "\n").encode())
        output.flush()
        os.fsync(output.fileno())
    return counts


def inspect(stream):
    stream.seek(0)
    line = stream.readline()
    header = decode(line)
    require(header["format"] == FORMAT, "Unknown snapshot format.")
    counts = header["tables"]
    require(isinstance(counts, dict) and counts and all(valid_id(k) and type(v) is int and v >= 0
            for k, v in counts.items()), "Invalid snapshot table counts.")
    digest = hashlib.sha256(line)
    index = {}
    for table, count in sorted(counts.items()):
        for _ in range(count):
            line = stream.readline()
            digest.update(line)
            key, fingerprint = identity(decode(line))
            require(key[0] == table and key not in index, "Unexpected or duplicate snapshot row.")
            index[key] = fingerprint
    require(decode(stream.readline()) == {"sha256": digest.hexdigest()} and not stream.read(1),
            "Snapshot checksum or length mismatch.")
    return counts, index


class D1:
    def __init__(self):
        account = env("CLOUDFLARE_ACCOUNT_ID")
        database = env("CLOUDFLARE_D1_DATABASE_ID")
        require(re.fullmatch("[0-9a-fA-F]{32}", account) and
                re.fullmatch("[0-9a-fA-F]{8}(?:-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}", database),
                "Invalid Cloudflare account or D1 database ID.")
        self.url = f"https://api.cloudflare.com/client/v4/accounts/{account}/d1/database/{database}/query"
        self.headers = {"Authorization": "Bearer " + env("CLOUDFLARE_API_TOKEN")}

    def query(self, sql, params):
        reply = request(self.url, self.headers, {"sql": sql, "params": params})
        require(reply.get("success") is True and len(reply["result"]) == 1, "D1 rejected the query.")
        result = reply["result"][0]
        require(result.get("success") is True and isinstance(result.get("results"), list),
                "Invalid D1 query response.")
        return result["results"]


def compare(target, counts, index, require_all=True):
    # Scope verification to exported tables. New tables owned by the target are left alone.
    found = set()
    for table in sorted(counts):
        cursor = ""
        while True:
            records = target.query(
                "SELECT table_id,row_id,owner_id,data,created_at,updated_at FROM openwatch_rows "
                "WHERE table_id=? AND row_id>? ORDER BY row_id LIMIT ?", [table, cursor, 25])
            if not records:
                break
            for record in records:
                row = [record[c] for c in COLUMNS]
                row[3] = decode(row[3])
                key, fingerprint = identity(row)
                require(key[0] == table and key[1] > cursor, "Invalid D1 pagination.")
                require(index.get(key) == fingerprint, "Conflicting or unexpected D1 row. No rows overwritten.")
                found.add(key)
                cursor = key[1]
    if require_all:
        require(len(found) == len(index), "D1 is missing exported rows.")
    return found


def copy_rows(stream, target):
    counts, index = inspect(stream)
    found = compare(target, counts, index, require_all=False)
    stream.seek(0)
    stream.readline()
    params = []

    def flush():
        if not params:
            return
        placeholders = ",".join(["(?,?,?,?,?,?)"] * (len(params) // len(COLUMNS)))
        target.query("INSERT INTO openwatch_rows(table_id,row_id,owner_id,data,created_at,updated_at) VALUES "
                     + placeholders + " ON CONFLICT(table_id,row_id) DO NOTHING", params.copy())
        params.clear()

    for _ in range(len(index)):
        row = decode(stream.readline())
        key, fingerprint = identity(row)
        require(index.get(key) == fingerprint, "Snapshot changed during import.")
        if key in found:
            continue
        row[3] = canonical(row[3])
        params.extend(row)
        # Six parameters per row. Keep the batch under D1's parameter limit.
        if len(params) >= 12 * len(COLUMNS):
            flush()
    flush()
    compare(target, counts, index)
    return counts, len(found)


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    commands = parser.add_subparsers(dest="command", required=True)
    for name in ("counts", "export", "import", "verify"):
        sub = commands.add_parser(name)
        if name != "counts":
            sub.add_argument("file", type=Path)
        if name in ("counts", "export"):
            sub.add_argument("--appwrite-cli", action="store_true", help="Use the current Appwrite CLI session explicitly.")
        if name == "import":
            sub.add_argument("--apply", action="store_true", required=True, help="Insert missing rows only.")
        if name == "verify":
            sub.add_argument("--offline", action="store_true", help="Check snapshot integrity without calling D1.")
    args = parser.parse_args(argv)
    try:
        if args.command == "counts":
            counts = Appwrite(args.appwrite_cli).counts()
            print(canonical(counts))
            return 0
        if args.command == "export":
            counts = export(Appwrite(args.appwrite_cli), args.file)
            status = "Export complete"
        else:
            with args.file.open("rb") as stream:
                if args.command == "import":
                    counts, skipped = copy_rows(stream, D1())
                    status = f"Import verified ({skipped} already identical)"
                else:
                    counts, index = inspect(stream)
                    status = "Snapshot checksum verified"
                    if not args.offline:
                        compare(D1(), counts, index)
                        status = "D1 row digests verified"
        print(f"{status}. Tables: {len(counts)}, rows: {sum(counts.values())}.")
        return 0
    except MigrationError as failure:
        print(str(failure), file=sys.stderr)
    except Exception:
        # No tracebacks, response bodies, filenames or identifiers in logs.
        print("Migration stopped. Check the input, permissions and service availability.", file=sys.stderr)
    return 1


if __name__ == "__main__":
    sys.exit(main())
