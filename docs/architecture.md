# Architecture

This document describes the app as built after the 15 Dec 2026
SOS-first redesign (Direction A). Four tabs — Home · Circle · Records
· You — with SOS and Watch me reached in one tap from Home and a
pinned SOS bar above the bottom bar on Circle, Records and You.

## Layers

| Layer | Choice | Built |
|---|---|---|
| Language / UI | Kotlin 2.0.20, Jetpack Compose, Material 3, Navigation Compose, single activity | Yes — Home, Circle, Records, You, SOS, Watch me, vault, incidents, saved places, privacy centre |
| Architecture | MVVM, unidirectional data flow; pure-Kotlin domain logic | Yes — SOS machine, hash chain, timeline, nearby, directory, export are pure domain code with unit tests; screens talk to ViewModels |
| Local store | Room (database version 8, 12 entities), SharedPreferences for settings | Yes — Room is the source of truth; preferences in SharedPreferences (`SettingsStore`), no DataStore |
| Background | WorkManager; foreground services only while a visible feature is on | Yes — SMS retry drain, Watch-me deadline worker, buddy missed-check-in check (15-minute cadence), location-sharing refresh; foreground services for live location sharing and opt-in shake-to-SOS, both with persistent notifications |
| Location | Fused Location Provider | Yes — one fresh fix at a time; SOS takes one fix, live sharing refreshes every 15 minutes while on; no adaptive sampling by tier or battery |
| Push / SMS | Structured SMS with delivery-state tracking | SMS yes (queued / sent / failed, up to 5 tries with doubling backoff); FCM push no |
| Security | Android Keystore for local keys; AES-GCM vault files; device-auth gate for SOS | Yes — vault files AES-GCM encrypted with a Keystore key, SHA-256 fingerprint at capture; vault metadata in Room is not separately encrypted; no separate biometric gate for the vault |
| DI / async | Explicit construction root (`di/AppContainer`) | Yes — no DI framework; construction stays visible in one file |

## System context

```
ADVOCATE PHONE            FIREBASE               BUDDY / CIRCLE
Compose UI · Room         Auth (email+password)  Trusted contacts:
SOS machine · Watch me    Firestore: proposals,  receive SMS directly
WorkManager workers       timer mirrors, phone   Buddy: accepts in app,
Vault (AES-GCM)           record, nearby         watches status, missed-
SMS outbox                listings + rules       check-in alert on own phone
```

There is no custom server, no cloud scheduler, no FCM and no
server-driven SMS. The backend is Firebase Auth + Firestore under the
security rules in `docs/firestore.rules` (published in the Firebase
console on 15 Dec 2026, 00:09 Dhaka). See `backend/README.md`.

## SOS flow

`SosMachine` (pure Kotlin, unit-tested) is the single definition of
the sequence:

```
IDLE -> (tap, default) ----------> AUTHENTICATING
IDLE -> HOLDING (3 s, optional) -> AUTHENTICATING
AUTHENTICATING -> ARMED (cancel countdown, default 5 s, 3–10 s)
ARMED -> SENT      (countdown expired; SMS + recording run)
ARMED -> CANCELLED (nothing sent, nothing recorded)
```

Sending is impossible from any phase except ARMED, and ARMED requires
the tap/hold **and** successful device authentication. SOS refuses to
arm on a phone with no screen lock. The giant Home button, the pinned
SOS bar, shake-to-SOS and the home-screen widget all only open the
SOS screen; none of them sends anything by itself. On send, SMS goes
to the buddy (if any) and every valid trusted contact with category,
time and location link or "location unavailable", the 999 dialler is
offered (never auto-called), and audio + video record into the vault.
Recipients are resolved by shared pure rules (`SosHomeRules`): valid
10–15-digit numbers only, de-duplicated, never the advocate's own
number — the same definition drives the Home readiness pill, the
broadcast count and the SOS screen, so they cannot disagree.

## Watch-me timer

Starting Watch me stores one live timer record, mirrors its status to
Firestore for a buddy watching in the app, and texts the circle the
end time. Check-in extends the end; ending texts the circle that all
is well. Two independent missed-deadline paths exist:

- **This phone:** `WatchDeadlineWorker` (WorkManager) fires at the
  deadline and texts the circle once per exact end time. It needs
  this phone on, with signal and SMS permission, at the deadline;
  the outcome is written to the timeline either way.
- **Buddy's phone:** `MissedCheckInWorker` checks watched mirrors on
  a 15-minute cadence and posts a local notification, so a buddy can
  be alerted even if the advocate's phone is dead — provided the
  buddy's phone is on and has data.

Neither path is a server guarantee, and the app copy says so.

## Storage and the legacy envelope record

Room database version 8 holds 12 entities: users, contacts,
envelopes, compiler_inputs, precautions, acceptances, check_ins,
timeline_events, evidence_items, outbox_messages, incident_records
and venue_notes. The **envelope** table is now internal storage for
timer and SOS sessions (status, end time, buddy link); it is not a
user-facing "plan" any more. The engagement compiler, its wizard and
generated precautions were removed on 15 Dec 2026, and practice/demo
mode with them (migration 7→8 deletes practice records). The
`compiler_inputs` and `precautions` tables remain so records created
before the redesign keep their stored data: a legacy record's detail
screen can still show its stored precautions and export still carries
them, but nothing new is compiled. Schema export is on; no generated
schema JSON is committed yet (`app/schemas` holds only `.gitkeep`),
so migration correctness rests on the column-by-column check recorded
in `BarSentinelDatabase.kt`, not on exported schemas.

## Location rules

- No location is collected or written to Firestore while things are
  healthy and sharing is off; a watching buddy sees status only.
- Precise location is taken once when SOS fires, or while the
  advocate has switched live sharing on for a running timer (visible
  foreground service, 15-minute refresh, latest fix only, no trail).
- Firestore rules reject a mirror carrying location outside
  ESCALATING (SOS) or LIVE-with-sharing, and closed records must
  carry no location. Switching sharing off or closing deletes the
  shared fix from the mirror.
- Nearby-advocate listings carry only a coarse ~1 km grid cell,
  never exact coordinates; results are shown in 2 / 5 / 10 km bands
  and nothing beyond 10 km.

## Transport and offline behaviour

Room is the on-device source of truth; the UI always reads locally.
SOS, Watch me, check-in, evidence capture, incidents and records all
work offline. SMS that cannot send sits in the on-device outbox
(queued / sent / failed) and is retried up to 5 times with doubling
backoff; the UI never displays "sent" for a message that was only
queued. With neither data nor cellular service, delivery cannot be
guaranteed, and the SOS screen states the outcome per recipient.

## No simulated anything

There is no demo mode, practice run, simulated buddy or seeded
content. The app works only with the user's real data; buddy
behaviour is tested with two real accounts/devices.

## Permissions discipline

Location is requested in context (SOS screen, live-sharing switch,
nearby search, map pin). Background location is never requested. SMS
permission is requested before anything is sent. Camera/microphone
are requested for vault capture and SOS recording. Denied permissions
degrade gracefully with a clear statement of reduced protection —
never a dead end, and readiness copy reflects the real state.
