# Threat model

Assets, threats, controls — and the residual risk, stated plainly.
The residual-risk column is the part most student projects omit, and
the part professionals look for first. This document is kept current:
if a control changes, this table changes in the same release.
Updated for the SOS-first redesign, 15 Dec 2026.

| Asset | Threat | Control | Residual risk — say it |
|---|---|---|---|
| Location | Buddy, contact or backend reader sees location while things are healthy | No location is written to Firestore while healthy and sharing is off; the buddy sees timer status only. Location is written only during SOS/escalation, or while the advocate has live sharing switched on for a running timer; Firestore rules (published 15 Dec 2026) reject location in any other state, and closed records must carry none | Only the latest fix is kept, never a trail. A Firestore reader with the rules mis-published could see the SOS/sharing fix — the rules file (`docs/firestore.rules`) is the enforcement point and must stay published as-is |
| Nearby listing | Exact position or phone exposed by discoverability | Opt-in, off by default; listing carries name, practice areas, chamber area and a coarse ~1 km grid cell only, shown in 2 / 5 / 10 km bands; phone only if separately shared; turning it off deletes the listing; rules cap fields and reject future-dated listings | A ~1 km cell plus a chamber area can still narrow down where someone works. That is the advocate's choice to publish, and the screen says what is shared before they turn it on |
| Timeline integrity | Record altered after an incident | Hash chain; chain-head anchor in a separate store; offline re-verification in Records; JSON export | Chain proves no change since writing and the anchor catches events cut off the end; neither proves events were true when written, and neither rules out someone rewriting the database and the anchor together |
| Account takeover | Password guessed, phished or reused on another site | Email + password Firebase auth (password stored by Firebase only, no OTP). SOS is gated on device authentication: biometric / device credential must succeed before an alert can arm, and SOS refuses to arm on a phone with no screen lock | Password-only sign-in is still enough for non-emergency use; a stolen unlocked phone can still open the app. The SOS gate covers the alert, not the whole app |
| False or accidental SOS | Pocket tap, widget tap, shake, or a coerced/unwanted alert | Tap/hold only opens the SOS screen (widget and shake included); device-auth gate, then a cancel countdown (default 5 s) during which cancelling sends and records nothing | Someone holding the unlocked phone who can pass device auth can still send an SOS. A coerced unlock is out of scope — no duress feature is claimed |
| Evidence files | File replaced or edited after capture | SHA-256 at capture; AES-GCM encryption at rest with a Keystore key; append-only vault; access log; open-with-verify recomputes the fingerprint | A staged photo hashes perfectly — integrity is not authenticity. Vault metadata in Room is not separately encrypted |
| Buddy duty | Buddy never agreed, or agreed to watch someone else's timer | Watching requests are accepted/declined in the app; self-acceptance is refused in the app and in the published Firestore rules; trusted contacts' numbers are never shared with the buddy | A buddy can still ignore an alert. The mitigations are the direct SMS to the whole circle and the deadline text — neither is a guarantee anyone acts |
| Availability | No signal, dead battery, killed app, Doze delaying workers | SMS outbox with honest queued/sent/failed states and retry; Watch-me deadline worker on this phone; buddy-side missed-check-in check on the buddy's phone; offline-first Room storage | With no data and no cellular service anywhere in the chain, delivery cannot be guaranteed — stated in-app. The deadline text needs this phone on with signal and SMS permission; WorkManager timing under battery optimisation is not yet measured |
| Identity claims | Self-declared profile, QR ID card or nearby listing taken as verified | Every surface labels identity as self-declared and not Bar-Council-verified; the emergency directory contains only verified numbers (999 · 109 · 1098 · 16699) | The app cannot stop a person believing a self-declared card. Bar Council verification is not built and is not claimed |

## Privacy commitments (enforced, testable)

- No location is collected or stored while things are healthy and
  sharing is off. During SOS/escalation, or live sharing the advocate
  switched on, only the latest fix exists — no location history is
  built.
- No client or case data is required, solicited or analysed.
- No advertising SDKs, no third-party analytics on safety events, no
  sale or sharing of data. No demo or practice data exists in the
  app; everything shown is the user's real data.
- Data export and deletion are built: You exports records, timeline,
  incidents and evidence metadata as JSON (never file bytes or
  passwords), and "Delete my data" purges the Firestore copies first,
  deletes the Firebase account only if that purge succeeds, then
  wipes local data and vault files, with a local-only fallback if
  account deletion fails. The consequences are stated before
  confirmation.
- The privacy centre reflects the actual system: if a behaviour
  changes, the screen changes in the same release.
