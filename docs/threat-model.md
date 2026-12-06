# Threat model

Spec §15. Assets, threats, controls — and the residual risk, stated plainly.
The residual-risk column is the part most student projects omit, and the part
professionals look for first. This document is kept current: if a control
changes, this table changes in the same release.

| Asset | Threat | Control | Residual risk — say it |
|---|---|---|---|
| Escrowed location | Buddy, second contact or backend reader sees location during a healthy envelope | Designed, not built: status-only buddy access enforced by backend rules; release only on Step 2 / SOS; release logged; deletion on closure (Phases 3–5) | No escrow exists in this build — no location is collected at all (Phase 5 not started). When built, the backend operator could technically access escrow data — mitigated by minimisation and logging, not eliminated |
| Timeline integrity | Record altered after an incident | Hash chain; chain-head anchor in a separate store; offline re-verification; export format documented | Chain proves no change since writing and the anchor catches events cut off the end; neither proves events were true when written, and neither rules out someone rewriting the database and the anchor together |
| Account takeover | Password guessed, phished or reused on another site | Email + password Firebase auth (password stored by Firebase only) | Device authentication (biometrics / device credential) plus stronger account recovery, required before real SOS and location release (Phases 4–5); password-only sign-in is not enough for emergency functionality |
| Evidence files | File replaced or edited after capture | SHA-256 at capture; append-only vault; access log | A staged photo hashes perfectly — integrity is not authenticity |
| Account | Phone theft / account takeover leading to false records or location release | SOS is not built yet (returns in Phase 4 with the hold control). Device credential for the app and a biometric gate for the vault are planned, not built (Phase 6) | A coerced unlock is out of scope — no duress feature is claimed |
| Buddy duty | Buddy never agreed, or agreed to a different plan | Versioned acceptance with timestamp; material edits void acceptance | A buddy can still ignore an alert — escalation to a second contact is the mitigation, not a guarantee |
| Availability | No signal, dead battery, killed app | Buddy-side scheduler; transport ladder; offline queue with honest states | With no data and no cellular service anywhere in the chain, delivery cannot be guaranteed — stated in-app |

## Privacy commitments (enforced, testable)

- No location is collected at all in this build. When escrow lands
  (Phase 5), no location history will be built: only the latest
  escrowed fix will exist during a healthy envelope.
- No client or case data is required, solicited or analysed.
- No advertising SDKs, no third-party analytics on safety events, no sale or
  sharing of data.
- Data export and deletion are planned (Phase 6), not built yet: nothing
  can be exported or deleted in-app in this build. When built, the
  consequences will be stated before confirmation.
- The privacy centre reflects the actual system: if a behaviour changes, the
  screen changes in the same release.
