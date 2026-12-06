# Threat model

Spec §15. Assets, threats, controls — and the residual risk, stated plainly.
The residual-risk column is the part most student projects omit, and the part
professionals look for first. This document is kept current: if a control
changes, this table changes in the same release.

| Asset | Threat | Control | Residual risk — say it |
|---|---|---|---|
| Escrowed location | Buddy, second contact or backend reader sees location during a healthy envelope | Status-only buddy access enforced by Firestore rules; no location is written to Firestore while healthy. Location is written only during SOS / escalation (last known fix in the envelope mirror), and the buddy's phone detects a missed check-in locally via WorkManager and alerts on its own. Release is logged in the timeline | No location history is kept: only the latest fix at SOS / escalation. A Firestore reader with the rules mis-published could see the SOS fix — the rules file (docs/firestore.rules) must be published in the console and is the enforcement point |
| Timeline integrity | Record altered after an incident | Hash chain; chain-head anchor in a separate store; offline re-verification; export format documented | Chain proves no change since writing and the anchor catches events cut off the end; neither proves events were true when written, and neither rules out someone rewriting the database and the anchor together |
| Account takeover | Password guessed, phished or reused on another site | Email + password Firebase auth (password stored by Firebase only). SOS is gated on device authentication: BiometricPrompt / device credential must succeed before an alert sends, and SOS refuses to arm on a phone with no screen lock | Password-only sign-in is still enough for non-emergency use; a stolen unlocked phone can still open the app. The SOS gate covers the alert, not the whole app |
| Evidence files | File replaced or edited after capture | SHA-256 at capture; append-only vault; access log | A staged photo hashes perfectly — integrity is not authenticity |
| Account | Phone theft / account takeover leading to false records or location release | SOS is built: 3-second hold, cancel window, device-auth gate, SMS to buddy + trusted contacts, SOS event in the hash-chained timeline and the Firestore mirror. A biometric gate for the vault is planned, not built (Phase 6) | A coerced unlock is out of scope — no duress feature is claimed |
| Buddy duty | Buddy never agreed, or agreed to a different plan | Versioned acceptance with timestamp; material edits void acceptance. Acceptance is written to Firestore and mirrored back to the advocate's envelope; declines are recorded; a new version starts pending again | A buddy can still ignore an alert — escalation to a second contact is the mitigation, not a guarantee |
| Availability | No signal, dead battery, killed app | Buddy-side scheduler; transport ladder; offline queue with honest states | With no data and no cellular service anywhere in the chain, delivery cannot be guaranteed — stated in-app |

## Privacy commitments (enforced, testable)

- No location is collected or stored while an envelope is healthy: no
  location is written to Firestore while healthy, and the buddy sees
  status only. During SOS / escalation only, the last known fix is
  written to the envelope mirror so the buddy can act on it. No
  location history is built — only the latest fix at that moment.
- No client or case data is required, solicited or analysed.
- No advertising SDKs, no third-party analytics on safety events, no sale or
  sharing of data.
- Data export and deletion are built: Settings exports envelopes, timeline,
  incidents and evidence metadata as JSON (never file bytes or passwords),
  and "Delete my data" wipes local data and deletes the Firebase account
  behind a confirmation, with a local-only fallback if the account delete
  fails. The consequences are stated before confirmation.
- The privacy centre reflects the actual system: if a behaviour changes, the
  screen changes in the same release.
