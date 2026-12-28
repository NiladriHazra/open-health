#!/usr/bin/env python3
"""
Creates or updates everything OpenWatch needs in Appwrite: the database, its tables, columns and
indexes, the functions, their variables and deployments. Safe to run again: existing pieces
are left alone or updated in place.

Uses the Appwrite CLI's login (~/.appwrite/prefs.json), so run `appwrite login` first.

    python3 server/provision.py                 # schema + functions + deploy
    python3 server/provision.py --schema-only
    python3 server/provision.py --deploy atom-chat
    python3 server/provision.py --deploy social     # friends

Secrets (AI_GATEWAY_API_KEY, GOOGLE_WEB_CLIENT_ID) are read from local.properties and sent
straight to Appwrite; they are never printed. The contact-matching salt (SOCIAL_CONTACT_SALT) is
generated once on Appwrite if it doesn't exist and is never replaced, since stored hashes depend on it.
"""
import argparse
import io
import json
import os
import secrets
import tarfile
import time
import urllib.error
import urllib.request
import uuid

ENDPOINT = "https://sfo.cloud.appwrite.io/v1"
PROJECT = "openwatch"
DB = "openwatch"
ROOT = os.path.dirname(os.path.abspath(__file__))
LOCAL_PROPERTIES = os.environ.get("LOCAL_PROPERTIES", os.path.join(ROOT, "..", "local.properties"))
RUNTIME = "node-22"

# (key, type, options). Types map to TablesDB column endpoints.
U = ("userId", "varchar", {"size": 36, "required": True})
TABLES = {
    # One row per user, row ID = user ID. Written by the app.
    "profiles": {
        "create": ['create("users")'],
        "columns": [
            U,
            ("name", "varchar", {"size": 128}),
            ("sex", "varchar", {"size": 24}),
            ("birthDate", "varchar", {"size": 10}),
            ("heightCm", "float", {}),
            ("weightKg", "float", {}),
            ("goals", "varchar", {"size": 32, "array": True}),
            ("trackCycle", "boolean", {}),
            ("units", "varchar", {"size": 12}),
            ("extras", "text", {}),
            ("updatedAt", "datetime", {}),
        ],
        "indexes": [("by_user", "key", ["userId"], ["ASC"])],
    },
    # One row per user per date, row ID = <userId>_<yyyymmdd>. Written by the app after each sync.
    "days": {
        "create": ['create("users")'],
        "columns": [
            U,
            ("date", "varchar", {"size": 10, "required": True}),
            ("sleepMin", "integer", {}),
            ("sleepPerf", "integer", {}),
            ("recovery", "integer", {}),
            ("strain", "float", {}),
            ("hrv", "float", {}),
            ("rhr", "float", {}),
            ("steps", "integer", {}),
            ("stress", "float", {}),
            ("energy", "integer", {}),
            ("bioAge", "float", {}),
            ("cyclePhase", "varchar", {"size": 24}),
            ("extras", "text", {}),
            ("updatedAt", "datetime", {}),
        ],
        "indexes": [("user_date", "unique", ["userId", "date"], ["ASC", "DESC"])],
    },
    # Memory graph nodes. Written only by atom-chat; the user can read and delete.
    "memories": {
        "create": [],
        "columns": [
            U,
            ("kind", "varchar", {"size": 16, "required": True}),
            ("text", "varchar", {"size": 500, "required": True}),
            ("confidence", "float", {}),
            ("firstSeen", "datetime", {}),
            ("lastConfirmed", "datetime", {}),
            ("evidence", "varchar", {"size": 10, "array": True}),
            ("status", "varchar", {"size": 12, "required": True}),
            ("embedding", "text", {}),
        ],
        "indexes": [("user_status", "key", ["userId", "status"], ["ASC", "ASC"])],
    },
    # Memory graph edges: source --relation--> target.
    "edges": {
        "create": [],
        "columns": [
            U,
            ("source", "varchar", {"size": 36, "required": True}),
            ("target", "varchar", {"size": 36, "required": True}),
            ("relation", "varchar", {"size": 24, "required": True}),
            ("weight", "float", {}),
            ("evidence", "varchar", {"size": 10, "array": True}),
        ],
        "indexes": [
            ("by_user", "key", ["userId"], ["ASC"]),
            ("user_source", "key", ["userId", "source"], ["ASC", "ASC"]),
            ("user_target", "key", ["userId", "target"], ["ASC", "ASC"]),
        ],
    },
    "conversations": {
        "create": [],
        "columns": [
            U,
            ("title", "varchar", {"size": 128}),
            ("summary", "text", {}),
            ("summarizedCount", "integer", {}),
            ("messageCount", "integer", {}),
            ("updatedAt", "datetime", {}),
        ],
        "indexes": [("user_updated", "key", ["userId", "updatedAt"], ["ASC", "DESC"])],
    },
    "messages": {
        "create": [],
        "columns": [
            U,
            ("conversationId", "varchar", {"size": 36, "required": True}),
            ("role", "varchar", {"size": 12, "required": True}),
            ("text", "mediumtext", {"required": True}),
            ("createdAt", "datetime", {"required": True}),
        ],
        "indexes": [("user_conv_time", "key", ["userId", "conversationId", "createdAt"], ["ASC", "ASC", "ASC"])],
    },

    # ---- Friends (written only by the social function; see server/README.md) ----
    # One row per user who picked a username, row ID = user ID. Readable by its owner only.
    "people": {
        "create": [],
        "columns": [
            U,
            ("username", "varchar", {"size": 20, "required": True}),
            ("name", "varchar", {"size": 64}),
            ("color", "varchar", {"size": 12}),
            ("paused", "boolean", {}),
            ("discoverEmail", "boolean", {}),
            ("phoneSet", "boolean", {}),
            ("defaults", "varchar", {"size": 16, "array": True}),
            ("streaks", "varchar", {"size": 200}),
            ("publishedAt", "datetime", {}),
            ("updatedAt", "datetime", {}),
        ],
        "indexes": [("by_user", "key", ["userId"], ["ASC"])],
    },
    # Username claims, row ID = the username, so a taken name is a 409. No user permissions.
    "handles": {
        "create": [],
        "columns": [U, ("username", "varchar", {"size": 20, "required": True})],
        "indexes": [("by_user", "key", ["userId"], ["ASC"])],
    },
    # Salted SHA-256 of a user's own email (and phone, if they add one) for contact matching.
    "contact_hashes": {
        "create": [],
        "columns": [U, ("kind", "varchar", {"size": 8, "required": True}), ("hash", "varchar", {"size": 64, "required": True})],
        "indexes": [("by_hash", "key", ["hash"], ["ASC"]), ("by_user", "key", ["userId"], ["ASC"])],
    },
    # One row per pair (sorted). pending/accepted: both can read; blocked: only the blocker.
    "friendships": {
        "create": [],
        "columns": [
            ("userA", "varchar", {"size": 36, "required": True}),
            ("userB", "varchar", {"size": 36, "required": True}),
            ("requester", "varchar", {"size": 36, "required": True}),
            ("status", "varchar", {"size": 12, "required": True}),
            ("blockedBy", "varchar", {"size": 36}),
            ("createdAt", "datetime", {}),
            ("acceptedAt", "datetime", {}),
            ("updatedAt", "datetime", {}),
        ],
        "indexes": [
            ("by_a", "key", ["userA"], ["ASC"]),
            ("by_b", "key", ["userB"], ["ASC"]),
            ("by_requester", "key", ["requester", "status"], ["ASC", "ASC"]),
        ],
    },
    # What an owner shares with one friend (categories). Readable by both of them.
    "shares": {
        "create": [],
        "columns": [
            ("ownerId", "varchar", {"size": 36, "required": True}),
            ("viewerId", "varchar", {"size": 36, "required": True}),
            ("categories", "varchar", {"size": 16, "array": True}),
            ("updatedAt", "datetime", {}),
        ],
        "indexes": [("by_owner", "key", ["ownerId"], ["ASC"]), ("by_viewer", "key", ["viewerId"], ["ASC"])],
    },
    # A user's own daily summary of the categories they share with anyone. Owner-only read;
    # friends get it only through the function, filtered by `shares`.
    "social_days": {
        "create": [],
        "columns": [
            U,
            ("date", "varchar", {"size": 10, "required": True}),
            ("recovery", "integer", {}),
            ("sleepMin", "integer", {}),
            ("sleepScore", "integer", {}),
            ("strain", "float", {}),
            ("steps", "integer", {}),
            ("activeKcal", "integer", {}),
            ("workouts", "integer", {}),
            ("rhr", "integer", {}),
            ("hrv", "float", {}),
            ("stress", "float", {}),
            ("cyclePhase", "varchar", {"size": 16}),
            ("foodKcal", "integer", {}),
            ("workoutList", "varchar", {"size": 1200}),
            ("updatedAt", "datetime", {}),
        ],
        "indexes": [("user_date", "unique", ["userId", "date"], ["ASC", "ASC"])],
    },
    # Readable by the creator, members and invitees.
    "challenges": {
        "create": [],
        "columns": [
            ("creatorId", "varchar", {"size": 36, "required": True}),
            ("title", "varchar", {"size": 64}),
            ("metric", "varchar", {"size": 24, "required": True}),
            ("start", "varchar", {"size": 10, "required": True}),
            ("end", "varchar", {"size": 10, "required": True}),
            ("memberIds", "varchar", {"size": 36, "array": True}),
            ("invitedIds", "varchar", {"size": 36, "array": True}),
            ("status", "varchar", {"size": 12, "required": True}),
            ("winnerIds", "varchar", {"size": 36, "array": True}),
            ("results", "text", {}),
            ("createdAt", "datetime", {}),
            ("updatedAt", "datetime", {}),
        ],
        "indexes": [("by_creator", "key", ["creatorId", "status"], ["ASC", "ASC"])],
    },
    # Nudges and cheers. Readable by sender and receiver; the receiver may delete.
    "nudges": {
        "create": [],
        "columns": [
            ("fromId", "varchar", {"size": 36, "required": True}),
            ("toId", "varchar", {"size": 36, "required": True}),
            ("kind", "varchar", {"size": 8, "required": True}),
            ("preset", "varchar", {"size": 24}),
            ("text", "varchar", {"size": 160}),
            ("date", "varchar", {"size": 10}),
            ("createdAt", "datetime", {"required": True}),
            ("readAt", "datetime", {}),
        ],
        "indexes": [
            ("to_time", "key", ["toId", "createdAt"], ["ASC", "DESC"]),
            ("from_to_time", "key", ["fromId", "toId", "createdAt"], ["ASC", "ASC", "DESC"]),
        ],
    },
}

FUNCTIONS = {
    "atom-chat": {
        "name": "atom-chat",
        "timeout": 120,
        "scopes": ["rows.read", "rows.write", "execution.write"],
        "variables": {"AI_GATEWAY_API_KEY": "AI_GATEWAY_API_KEY", "AI_GATEWAY_BASE_URL": "AI_GATEWAY_BASE_URL"},
    },
    "google-auth": {
        "name": "google-auth",
        "timeout": 30,
        "scopes": ["users.read", "users.write", "rows.read", "rows.write"],
        "variables": {"GOOGLE_WEB_CLIENT_ID": "GOOGLE_WEB_CLIENT_ID"},
    },
    "social": {
        "name": "social",
        "timeout": 30,
        "scopes": ["users.read", "rows.read", "rows.write"],
        "variables": {},
        # Generated once on Appwrite, never replaced (stored contact hashes depend on it).
        "generated": ["SOCIAL_CONTACT_SALT"],
    },
    # Public page behind shared invite links; reads nothing.
    "invite": {
        "name": "invite",
        "timeout": 10,
        "scopes": [],
        "variables": {},
        "execute": ["any"],
        "domain": "openwatch-invite.sfo.appwrite.run",
    },
}


def token():
    prefs = json.load(open(os.path.expanduser("~/.appwrite/prefs.json")))
    return prefs[prefs["current"]]["accessToken"]


TOKEN = token()


def call(method, path, body=None, project=PROJECT, raw=None, content_type="application/json"):
    data = raw if raw is not None else (json.dumps(body).encode() if body is not None else None)
    req = urllib.request.Request(ENDPOINT + path, data=data, method=method)
    req.add_header("Authorization", "Bearer " + TOKEN)
    req.add_header("X-Appwrite-Project", project)
    if project != "console":
        req.add_header("X-Appwrite-Mode", "admin")
    req.add_header("Content-Type", content_type)
    try:
        with urllib.request.urlopen(req) as r:
            text = r.read().decode()
            return r.status, (json.loads(text) if text else {})
    except urllib.error.HTTPError as e:
        text = e.read().decode()
        try:
            return e.code, json.loads(text)
        except ValueError:
            return e.code, {"message": text}


def ok(status, data, what):
    if status >= 300 and status != 409:
        raise SystemExit(f"{what} failed ({status}): {data.get('message')}")
    return status != 409


def local_property(key):
    try:
        for line in open(LOCAL_PROPERTIES):
            if line.startswith(key + "="):
                return line.split("=", 1)[1].strip()
    except FileNotFoundError:
        pass
    return ""


def wait_columns(table):
    for _ in range(60):
        _, t = call("GET", f"/tablesdb/{DB}/tables/{table}")
        pending = [c["key"] for c in t.get("columns", []) if c.get("status") != "available"]
        if not pending:
            return
        time.sleep(1)
    raise SystemExit(f"{table}: columns still processing")


def schema():
    status, data = call("POST", "/tablesdb", {"databaseId": DB, "name": "OpenWatch"})
    ok(status, data, "database")
    for table, spec in TABLES.items():
        status, data = call(
            "POST",
            f"/tablesdb/{DB}/tables",
            {"tableId": table, "name": table, "rowSecurity": True, "permissions": spec["create"]},
        )
        if not ok(status, data, f"table {table}"):
            call("PUT", f"/tablesdb/{DB}/tables/{table}", {"name": table, "rowSecurity": True, "permissions": spec["create"]})
        _, existing = call("GET", f"/tablesdb/{DB}/tables/{table}")
        have = {c["key"] for c in existing.get("columns", [])}
        for key, kind, opts in spec["columns"]:
            if key in have:
                continue
            body = {"key": key, "required": opts.get("required", False)}
            if "size" in opts:
                body["size"] = opts["size"]
            if opts.get("array"):
                body["array"] = True
            status, data = call("POST", f"/tablesdb/{DB}/tables/{table}/columns/{kind}", body)
            ok(status, data, f"{table}.{key}")
        wait_columns(table)
        have_idx = {i["key"] for i in existing.get("indexes", [])}
        for key, kind, cols, orders in spec["indexes"]:
            if key in have_idx:
                continue
            status, data = call(
                "POST", f"/tablesdb/{DB}/tables/{table}/indexes", {"key": key, "type": kind, "columns": cols, "orders": orders}
            )
            ok(status, data, f"index {table}.{key}")
        print(f"table {table}: ok")


def functions():
    for fid, spec in FUNCTIONS.items():
        body = {
            "name": spec["name"],
            "runtime": RUNTIME,
            "execute": spec.get("execute", ["users"]),
            "timeout": spec["timeout"],
            "enabled": True,
            "logging": True,
            "entrypoint": "src/main.js",
            "commands": "npm install --omit=dev",
            "scopes": spec["scopes"],
        }
        status, data = call("POST", "/functions", {"functionId": fid, **body})
        if not ok(status, data, f"function {fid}"):
            status, data = call("PUT", f"/functions/{fid}", body)
            ok(status, data, f"update function {fid}")
        _, existing = call("GET", f"/functions/{fid}/variables")
        have = {v["key"]: v["$id"] for v in existing.get("variables", [])}
        for key, prop in spec["variables"].items():
            value = local_property(prop)
            payload = {"key": key, "value": value, "secret": key != "AI_GATEWAY_BASE_URL"}
            if key in have:
                if value:  # never blank out a value that was set by hand
                    status, data = call("PUT", f"/functions/{fid}/variables/{have[key]}", payload)
                    ok(status, data, f"variable {fid}.{key}")
            else:
                status, data = call("POST", f"/functions/{fid}/variables", {"variableId": key.lower().replace("_", "-"), **payload})
                ok(status, data, f"variable {fid}.{key}")
        for key in spec.get("generated", []):
            if key not in have:
                payload = {"variableId": key.lower().replace("_", "-"), "key": key, "value": secrets.token_hex(32), "secret": True}
                status, data = call("POST", f"/functions/{fid}/variables", payload)
                ok(status, data, f"variable {fid}.{key}")
        print(f"function {fid}: ok")


def deploy(fid):
    src = os.path.join(ROOT, "functions", fid)
    buf = io.BytesIO()
    with tarfile.open(fileobj=buf, mode="w:gz") as tar:
        for name in ("package.json", "src"):
            tar.add(os.path.join(src, name), arcname=name)
    boundary = uuid.uuid4().hex
    parts = []
    for k, v in (("entrypoint", "src/main.js"), ("commands", "npm install --omit=dev"), ("activate", "true")):
        parts.append(f'--{boundary}\r\nContent-Disposition: form-data; name="{k}"\r\n\r\n{v}\r\n'.encode())
    parts.append(
        f'--{boundary}\r\nContent-Disposition: form-data; name="code"; filename="code.tar.gz"\r\n'
        f"Content-Type: application/gzip\r\n\r\n".encode()
        + buf.getvalue()
        + b"\r\n"
    )
    parts.append(f"--{boundary}--\r\n".encode())
    status, data = call(
        "POST", f"/functions/{fid}/deployments", raw=b"".join(parts), content_type=f"multipart/form-data; boundary={boundary}"
    )
    ok(status, data, f"deploy {fid}")
    dep = data["$id"]
    for _ in range(180):
        _, d = call("GET", f"/functions/{fid}/deployments/{dep}")
        if d.get("status") in ("ready", "failed"):
            break
        time.sleep(2)
    if d.get("status") != "ready":
        raise SystemExit(f"deploy {fid}: {d.get('status')}\n{d.get('buildLogs', '')[-2000:]}")
    print(f"deploy {fid}: ready ({dep})")
    domain = FUNCTIONS[fid].get("domain")
    if domain:
        status, data = call("POST", "/proxy/rules/function", {"domain": domain, "functionId": fid})
        ok(status, data, f"domain {domain}")
        print(f"domain {domain}: ok")


def google_provider():
    """Pre-creates Appwrite's own Google OAuth provider, disabled, so only the ID and secret are missing."""
    status, data = call("PATCH", f"/projects/{PROJECT}/oauth2", {"provider": "google", "enabled": False}, project="console")
    print("google oauth provider (disabled):", "ok" if status < 300 else data.get("message"))


if __name__ == "__main__":
    ap = argparse.ArgumentParser()
    ap.add_argument("--schema-only", action="store_true")
    ap.add_argument("--deploy", choices=list(FUNCTIONS))
    args = ap.parse_args()
    if args.deploy:
        functions()
        deploy(args.deploy)
    else:
        schema()
        if not args.schema_only:
            functions()
            for f in FUNCTIONS:
                deploy(f)
            google_provider()
