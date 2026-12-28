# OpenWatch server

Android uses the [Cloudflare Worker and D1](cloudflare/README.md) at `https://<your-worker>.workers.dev`. The database starts fresh. Existing clients must update and sign in again. Appwrite has no runtime role. Keep `provision.py` and the old auth function for historical reference only. Running the provisioner would change the old project.

## Google sign-in

`POST /session/google` accepts a Google ID token. The Worker checks its signature, issuer, audience, time claims and verified email. It derives the account ID from `g` and the first 23 hex characters of SHA-256 of the Google subject. The Worker stores a digest of the 30-day session token in `openwatch_sessions`. Use the bearer token for `GET /account` and `DELETE /session`. A session from the old service cannot authorize a request.

## Data model

[The D1 schema](cloudflare/schema.sql) stores logical records in `openwatch_rows`. The Worker enforces ownership and sharing rules. The app may write only its own profile and daily summaries. Raw watch samples stay on the phone during sync.

| Table | Written by | Row ID | Columns |
|---|---|---|---|
| `profiles` | app | `<userId>` | name, sex, birthDate, heightCm, weightKg, goals[], trackCycle, units, extras, updatedAt |
| `days` | app | `<userId>_<yyyymmdd>` | date, sleepMin, sleepPerf, recovery, strain, hrv, rhr, steps, stress, energy, bioAge, cyclePhase, extras, updatedAt |
| `memories` | atom-chat | random | kind (fact, preference, goal, condition, habit, pattern, event), text, confidence 0..1, firstSeen, lastConfirmed, evidence[] (dates), status (active, retired), optional legacy embedding (ignored) |
| `edges` | atom-chat | hash of source, target, relation | source, target, relation (causes, worsens, improves, related_to, part_of, contradicts), weight, evidence[] |
| `conversations` | atom-chat | app's conversation ID | title, summary, summarizedCount, messageCount, updatedAt |
| `messages` | atom-chat | random | conversationId, role, text, createdAt |

## Handlers

The Worker dispatches signed-in requests to the shared handlers in `functions/` with the D1 store. Only the invite page is public. The AI relay uses the Worker’s gateway key. A user-supplied key allows direct Android gateway requests.

### `atom-chat`

`POST { conversationId, message, notes?: [string] }` → `{ reply, model, conversationId, memoriesUsed }`

Context assembly, a fixed budget however long the user has used the app (`src/context.js`):

1. Atom persona (same rules as the app: grounded in numbers, under 170 words, no em dashes).
2. Profile card (about 1,200 characters).
3. Latest day in full, previous 7 days as averages (about 2,200).
4. The server matches the message against stored memory text locally. It ranks active memories
   by normalized word overlap (75%), confidence (15%) and recency (10%), then includes the
   best 10, up to 6 one-hop graph neighbours and the links between them (about 3,000).
   Existing memory rows remain usable without a migration. The server ignores old embedding
   values and leaves that optional field empty on new rows.
5. The conversation's rolling summary (about 1,500) and any note snippets the app sends (about 1,500).
6. The last 6 messages verbatim, then the new message.

Atom uses only `deepseek/deepseek-v4.1-flash-1214` through the Vercel AI Gateway for replies,
memory updates and summaries. Chat replies use high reasoning effort. The server ignores
model overrides and returns an error if the request fails or the reply is empty.

Run `node --test` in `server/functions/atom-chat` to check the model selection and failure
handling offline. The tests mock the gateway.

After replying, the function queues itself asynchronously with `{ action: "remember" }`, so the
user never waits for memory work (`src/memory.js`):

- **Memory update**: a strict JSON-schema call returns `add`, `confirm`, `retire` and `links`.
  New facts matching existing text after case, whitespace and Unicode normalization count as confirmations.
  Confirming raises confidence and appends today to `evidence`; retiring marks the fact inactive.
  Links become weighted edges between memories.
- **Rolling summary**: once 6 or more messages sit beyond the last 6, they are folded into the
  conversation summary (at most 120 words) and `summarizedCount` advances.

## Friends

Users add friends by username or from contacts, share their day, compete in challenges and nudge each other. The new database has its own contact salt. Friends must set up their profiles and repeat contact matching. Old hashes cannot be reused.

### Social records

| Table | Row ID | Who can read a row | Columns |
|---|---|---|---|
| `people` | `<userId>` | the owner | username, name, color (Atom colour), paused, discoverEmail, phoneSet, defaults[] (categories for new friends), streaks (JSON), publishedAt, updatedAt |
| `handles` | the username | nobody (server only) | userId, username. Creating the row is the uniqueness check (409 = taken) |
| `contact_hashes` | `c` + hash(user, kind) | nobody | userId, kind (email, phone), hash = sha256(`salt\|kind\|normalized`) |
| `friendships` | `f` + hash(sorted pair) | both people; a block only the blocker | userA, userB (sorted), requester, status (pending, accepted, blocked), blockedBy, createdAt, acceptedAt |
| `shares` | `s` + hash(owner>viewer) | owner and viewer | ownerId, viewerId, categories[] (what the owner shares with that viewer) |
| `social_days` | `d` + hash(user, date) | the owner | date, recovery, sleepMin, sleepScore, strain, steps, activeKcal, workouts, workoutList (JSON: type, title, minutes, strain; up to 6), rhr, hrv, stress, cyclePhase, foodKcal. Kept about 60 days |
| `challenges` | random | creator, members, invitees | creatorId, title, metric, start, end, memberIds[], invitedIds[], status (open, done), winnerIds[], results (final standings JSON) |
| `nudges` | random | sender and receiver (receiver may delete) | fromId, toId, kind (nudge, cheer), preset, text (120 chars, links stripped), date (cheered day), createdAt, readAt |

Privacy is two layers. The app uploads only the categories its user shares with at least one
friend (or that a joined challenge needs), nothing while paused. A friend never reads
`social_days` directly: `overview` filters each friend's days by the `shares` row the owner set for
the caller. Categories: recovery, sleep, activity (strain, steps, active kcal, workouts) and streaks
are on for a new friend; heart (RHR, HRV), stress, cycle and food stay off until turned on per
friend. Notes and journal are never sent. Pausing hides the user's days, streaks and challenge
scores from everyone.

### `social`

`POST { action, today: "yyyy-mm-dd", ... }` (today is trusted within a day of UTC). Errors come back
as `{ error, message }` with a 4xx/5xx status.

| Action | Body | Does |
|---|---|---|
| `me`, `overview` | | sign-in state, own profile; `overview` adds friends (filtered days, streaks, what each side shares), requests (incoming ones with mutual friends), blocked, challenges with live standings, last 30 nudges |
| `check` | username | validity, availability, up to 3 free ideas |
| `claim` | username, name, color | first username or a change (old handle released); registers the verified email hash |
| `settings` | name, color, paused, discoverEmail, phone (null removes), defaults[] | |
| `salt` | | the contact salt (Worker binding `SOCIAL_CONTACT_SALT`, stable across deployments) |
| `find` | username | exact match only; someone who blocked you is "not found" |
| `match` | hashes[] (up to 3000) | users whose email or phone hash matches; uploaded hashes are not stored |
| `request`, `respond` (accept), `remove`, `block`, `unblock` | userId | a mutual request accepts; accepting creates both `shares` rows from each side's defaults |
| `share` | userId, categories[] | what the caller shares with one friend |
| `publish` | days[] (up to 40), streaks | upserts `social_days` (range checked, missing fields cleared) |
| `nudge` | userId, kind (nudge, cheer), preset, text, date | friends only, 6 per hour per friend, one cheer per kind per day. Presets: move, bed, water, outside, breathe, proud, and the replies thanks and onit |
| `read` | ids[] or nothing (all) | marks nudges read |
| `clear` | ids[] or nothing (all) | deletes the caller's received nudges |
| `inbox` | since | new unread nudges, requests and challenge invites (the app's background check) |
| `challenge_create` | metric, days (3, 7, 14, 28), start (today, tomorrow), invite[], title | friends only, up to 10 people |
| `challenge_respond` (accept), `challenge_leave` | id | |
| `leave` | | deletes the caller's profile, username, hashes, friendships, shares, days, nudges and challenge seats |

Challenge scoring is server-side (`src/rules.js`): `steps`, `active_kcal`, `workouts` sum the days,
`recovery` averages days with data, `sleep7` is the longest run of nights at 7h+ (ties broken by
how many nights made it). Places are shared on equal scores; a winner needs a score above zero.
A challenge is final the day after it ends (so late syncs count); then its standings are frozen
in `results`. The app mirrors the same rules (`domain/social`) only to move the user's own row
live, and both test suites share the same vectors.

### `invite`

The public page at `https://<your-worker>.workers.dev/?u=<username>` offers `openwatch://localhost/friend/<username>` to open Friends. It does not check whether the username exists.

### Notifications

Nudges, cheers, requests and invites arrive through the app’s background check (`SocialWorker`, every 15 minutes with network) and while the Friends screen is open (every minute).

## App side

Under `app/src/main/java/dev/watchtracker/data/cloud/`, `Cloud` keeps a Worker session in private storage and `CloudAccountBackend` handles sign-in and sign-out. With `SettingsStore.atomServerMemory` enabled, `CloudSync` uploads the profile and up to 14 recent days with data, and `AtomCloud.chat` calls `atom-chat`. Turning off server memory leaves the AI relay and Friends independent.

The Friends implementation spans `data/social/` for requests, local state and background sync, `domain/social/` for sharing rules, challenge scores and contact matching, and `ui/social/` for profiles, nudges, challenges and invite links. `NudgeActionReceiver` handles inline replies and the On it action. Friends use the same Worker session and are forgotten on sign-out.
