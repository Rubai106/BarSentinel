# Architecture

Spec §14. This document describes the system as specified; the "Built" column
says what exists in this repository today.

## Layers

| Layer | Choice | Built |
|---|---|---|
| Language / UI | Kotlin, Jetpack Compose, Material 3, Navigation Compose, single activity | Yes — Home, envelopes, vault, incidents, invalidation diff, privacy centre |
| Architecture | MVVM, unidirectional data flow; domain use-cases for Compile, Propose, CheckIn, Escalate, VerifyChain | Partial — compiler + chain are pure domain code; use-cases land with their phases |
| Local store | Room (envelopes, timeline, vault metadata, outbox), DataStore (preferences) | Room schema (13 entities) yes; preferences in SharedPreferences (SettingsStore), no DataStore |
| Background | Foreground service (session location only); WorkManager (outbox drain, sync, retries); exact alarms only for local pre-due reminders | WorkManager yes (SMS retry drain, 15-minute location-sharing refresh, missed-check-in check); no foreground service, no exact alarms |
| Location | Fused Location Provider, adaptive sampling by tier and battery | Partial — Fused Location Provider, one fresh high-accuracy fix at a time; live sharing refreshes every 15 minutes while on, SOS takes one fix; no adaptive sampling by tier or battery |
| Push / SMS | Firebase Cloud Messaging; structured SMS with delivery-state tracking | Partial — SMS yes (structured SOS texts with a local outbox: queued / sent / failed, up to 5 tries with doubling backoff); FCM push no |
| Security | Android Keystore for local keys; EncryptedFile / encrypted Room fields for vault metadata; biometric gate for the vault | Partial — vault files AES-GCM encrypted with a key held in Android Keystore; vault metadata in Room is not separately encrypted; biometric gate for the vault no |
| DI / async | Explicit construction root (`di/AppContainer`) in Phase 1; Hilt from Phase 3 | AppContainer yes |

### Why no DI framework in Phase 1

Phase 1 has one constructed object (the database). A DI framework would add
build complexity before there is anything to inject. `AppContainer` keeps
construction visible in one file; Hilt replaces it when the backend, scheduler
client and repositories arrive in Phase 3. This is a recorded, deliberate
deviation from the spec's stack table, not an oversight.

## System context — the scheduler owns the deadline

```
ADVOCATE PHONE            MINIMAL BACKEND            BUDDY PHONE
Compose UI · Room ·       Firebase Auth ·            Accept / decline ·
Compiler                  Firestore                  Watching
Foreground location       Escalation scheduler       Escalation ·
service                   Escrow · FCM · SMS         Acknowledge
WorkManager outbox ·                               Location only
Vault                    after release
```

The non-negotiable rule (spec §8): escalation Steps 1–4 must not depend on
the advocate's phone being alive. The deadline, grace and step windows are
stored with the backend and the buddy when the request is sent (the status
mirror is pushed on send, before acceptance; the buddy can read it only
after accepting and being bound to it), and the backend
scheduler drives escalation. A timer that lives only on the advocate's device
fails Gate G3.

## Backend — deliberately minimal (Phase 3)

- **Auth:** email + password Firebase Authentication. The password is
  stored by Firebase only. No professional verification is performed
  or implied.
- **Mirror store:** Firestore holds envelope metadata, acceptance, deadlines
  and escrowed fixes — the minimum for buddy-side escalation — under security
  rules that give the buddy status-only access until a release event.
- **Scheduler:** not built. A scheduled cloud function was the design; today the
  buddy's phone checks for missed check-ins on a 15-minute WorkManager cadence
  and posts a local notification. There is no cloud scheduler, no FCM and no
  server-driven SMS, and its decisions are not written back as timeline events.
- **No web dashboard.** Pilot review uses exported bundles and in-app views.

## Escrow model

- Precise location is taken only while a live envelope is running and the
  advocate has switched live location sharing on, or once when SOS fires.
  While a live envelope is sharing, a visible foreground service runs and
  sharing refreshes on a 15-minute cadence (WorkManager sweep as backstop);
  every fix is one fresh fix, never a cached one.
- While the envelope is healthy and sharing is off, the buddy sees heartbeat
  and status only.
- Only the latest fix is retained. It is visible to the buddy while sharing
  is on, or on SOS; a missed check-in shows the buddy a location only if
  sharing was already on. The SOS event in the timeline records whether a
  location went with the SOS.
- On safe closure, or when sharing is switched off, the shared location is
  deleted from the mirror.
- Sampling does not adapt to tier or battery: the refresh is a fixed
  15 minutes while sharing is on.

## Transport ladder

Data (Firestore/FCM) → structured SMS → local queue, with one per-message
state machine integrated into the timeline. The UI never displays "sent" for
a message that was only queued. See spec §9.

## Offline-first

Room is the on-device source of truth; the UI always reads locally. Create,
compile, check in, extend, close, capture evidence and view the plan all work
offline. Conflicts resolve by version, never by overwrite. An offline device
cannot guarantee delivery when neither data nor cellular service is available
— an SOS text with no signal is kept in the on-device outbox and retried
up to 5 times, and the SOS screen states the outcome per recipient.

## No simulated buddy

An earlier design had a clearly labelled simulation replacing the buddy
and scheduler on one device. It was removed in Dec 2026: the app works
only with the user's real data, and a marker tests the buddy path with
two real devices. Gates G3, G6 and G10 are therefore tested on real
devices, not simulated.

## Permissions discipline

Location is requested in context when live location sharing is switched on,
or on the SOS screen. Background location is never requested. SMS permission
is requested on the SOS screen before anything is sent. Camera permission is requested
only when taking a photo for the vault. Denied permissions degrade
gracefully with a clear statement of reduced protection — never a dead end.
