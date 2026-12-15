# BarSentinel — Registration & Login (Firebase email + password)

The advocate signs in with an email and a password. Firebase stores
the password as a hash — the app never sees or stores a password
anywhere, not in Room, not in logs. There is no SMS code, no phone
sign-in and no OTP.

## Setup (do this before building)

1. Go to [console.firebase.google.com](https://console.firebase.google.com)
   and create a project (any name; Google Analytics optional).
2. In the project, **Add app → Android**, package name
   `com.barsentinel`, then **Register app**.
3. Download `google-services.json` and put it in the `app/` folder of
   this project (next to `app/build.gradle.kts`).
4. In the Firebase console, **Build → Authentication → Sign-in method →
   Email/Password → Enable**.
5. Publish the Firestore rules: **Firestore Database → Rules**, paste
   [`docs/firestore.rules`](firestore.rules), **Publish**. (The
   project's own rules were published on 15 Dec 2026, 00:09 Dhaka;
   a fresh Firebase project needs this step before buddy, mirror and
   nearby features will work.)
6. Rebuild in Android Studio. Register with your own email first.

`google-services.json` is in `.gitignore` and is never pushed to
GitHub. Without it the app still opens, but the sign-in screen says
Firebase isn't set up instead of working. Nothing in the code crashes
on a missing file — the repository reports "not configured" and every
auth call fails with a plain message.

## How it works

- **Register** collects a display name + email + password (minimum 8
  characters, typed twice). **Log in** collects only the email and
  password. Both are Firebase calls, but they are not the same
  operation: Register refuses an email that already has an account
  ("This account already exists. Log in instead."), and Log in refuses
  an email that has none ("No account with this email. Register
  first."). Firebase enforces the distinction itself
  (`FirebaseAuthUserCollisionException` /
  `FirebaseAuthInvalidUserException`); the screens map those failures
  to plain language and never show raw error codes.
- **Forgot password?** on the login screen sends Firebase's
  password-reset email to the typed address
  (`sendPasswordResetEmail`). One call, no app-side token handling.
- Sign-in is handled by Firebase (Google): the email and password are
  sent to Google to verify them and prevent abuse. The sign-in screen
  says so. Firebase stores the password as a hash; BarSentinel does
  not share it with anyone else.
- `AuthRepository` (`data/auth/`) is the contract the screens talk to;
  `FirebaseAuthRepository` is the Firebase email/password
  implementation. A future implementation can replace it without
  touching the screens.
- The Firebase uid is the owner id scoping every local record
  (contacts, timers, evidence, incidents, saved places). Saving
  without a signed-in user fails instead of stamping a placeholder.
  Settings that affect safety (SOS confirmation mode, cancel window,
  shake-to-SOS) are also stored per account, so one account never
  inherits another's SOS behaviour on a shared phone.
- The advocate's profile (uid, display name, email, language, plus
  self-declared chamber / practice areas / enrolment year / photo) is
  kept in Room (`users` table, `UserDao`), keyed by the Firebase uid.
  The profile holds no credential: the password lives in Firebase
  only. (The `phone` column holds the advocate's own contact number
  for buddy/circle use; it is not a sign-in credential. Database
  version is 8; see `BarSentinelDatabase.kt` for migration history.)
- The session persists across restarts (Firebase's own token storage)
  until the advocate signs out from the You tab. The app observes the
  session through Firebase's auth-state listener
  (`AuthRepository.authState`), not a one-shot read at startup:
  Firebase can report no current user while it is still restoring a
  saved session, so "still checking" is its own state, distinct from
  signed out — a returning user sees a loading screen, never briefly
  the login screen for a session that is about to be restored. The
  listener is registered only when a Firebase app exists; without
  google-services.json the state is SignedOut and nothing touches
  Firebase.
- **Delete my data** (You tab) purges the Firestore copies first
  (proposals, mirrors, phone record, discoverability listing) and
  deletes the Firebase account only if that purge succeeds; local
  data and vault files for the account are then wiped. Firebase may
  require a recent login for account deletion, in which case the app
  asks for the password again. A local-only delete is offered if
  account deletion fails.

## What this does not do

- No phone/SMS sign-in, no OTP, no social sign-in. A buddy is another
  signed-in BarSentinel user who accepts a watching request; trusted
  contacts are just names and phone numbers and need no account.
  Self-acceptance of a buddy request is refused in the app and in the
  published Firestore rules.
- No "verified advocate" claim anywhere: email sign-in proves the
  advocate controls the email, nothing more. Profiles, QR ID cards
  and nearby listings are self-declared; Bar Council membership is
  not checked.

## Versions

- `firebase-auth` **23.2.0** and `firebase-firestore` **25.1.1**,
  pinned directly (no BOM). Both depend on firebase-common 21.0.0.
  Do not raise either, or re-add a BOM, without checking the shared
  firebase-common version and this project's Kotlin 2.0.20 first —
  newer Firebase artifacts are compiled with newer Kotlin metadata
  and fail this build.
- google-services plugin `4.6.0`. Declared in
  `gradle/libs.versions.toml`.
