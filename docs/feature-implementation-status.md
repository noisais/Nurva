# Nurva implementation status

This is the current pre-release implementation, not a 1.0 acceptance report. Backend and device behavior still require deployment and end-to-end verification.

| Area | Present in the repository | Still required before 1.0 |
|---|---|---|
| Accounts | Supabase password sign-up/sign-in, token refresh, secure session storage, sign-out, email-code password recovery, reauthenticated password change, editable display name, and account deletion | Deployed-auth tests for expired/revoked sessions |
| Groups and members | Private group creation, expiring/use-limited invites, join links, persistent invitation list/revocation UI, member removal, device revocation, ownership transfer, owner-only resumable group deletion with private Storage cleanup, and server-side role checks | Cross-account/deployed Supabase acceptance tests |
| Wallpaper transfer | Signed private upload/download, server-side image signature/dimension/hash checks, client SHA-256 verification, Room-backed staged upload jobs with WorkManager retry/cancel and account scoping, history download failure state, device-local historical apply, queued restore as a new group revision, and individual lock/home/both preferences | Validate wallpaper application, upload cancellation, history retry, and recovery after process death across supported Android versions and OEMs; upload retries restart from the staged file—byte-range resume is not implemented |
| Synchronization | Room snapshots and an apply outbox, server revision snapshots, remote revision-history RPC, WorkManager connected polling, automatic/manual apply, persisted exponential retry deadlines, and device health data | Real-device tests with multiple accounts/devices for offline/reconnect, process death, concurrent updates, wallpaper application, and device revocation; verify no duplicate or stale apply after recovery |
| Shared themes and schedules | Local theme/schedule state, database RPCs, editor UI, background processing, and PostgreSQL coverage for DST gaps/overlaps and missed weekly occurrences | Notification/approval behavior and multi-device validation |
| Mosaic wallpapers | Device ordering, a crop-aware image preview, source-aspect-aware panorama planning, Edge Function validation, and bitmap rendering are implemented | Per-device display metrics (current plans use the creating device's display size) and testing across different physical displays |
| UI/UX 2.0 | Branded splash with deferred startup work, adaptive bottom navigation/rail and wide-screen dashboard cards, premium dashboard, offline/retry banners, loading/empty/error states, live-region status announcements, wallpaper labels, battery guidance, emulator Compose checks for accessible navigation/battery guidance and large-text/dark panorama preview, debug StrictMode main-thread I/O logging, and profileable release builds | On-device TalkBack, large-text, dark-mode, tablet/foldable, and battery-restriction checks; verify wallpaper behavior across supported Android versions and OEMs; profile startup/runtime performance and ANRs on real devices |
| Notifications | Android notification channels, runtime notification permission onboarding, sync-failure notifications, provider-neutral push-token RPCs and in-app queue/error status | Firebase/APNS credentials, remote invitation/change delivery and delivery tests |
| Release engineering | Nurva 1.0 versioning, separate application ID, debug/unit-test CI, database and Edge Function checks, tagged APK/AAB release workflow, privacy draft, deployment/security runbooks and Play launch checklist | Production signing secrets, complete Play listing/legal assets, internal/closed testing, and signed release-candidate validation |

## Current synchronization behavior

Android clients authenticate with Supabase Auth and call database RPCs and Edge Functions over HTTPS. The backend assigns each group wallpaper a monotonic revision; concurrent publishes are serialized by the database transaction that advances the group revision. Clients periodically fetch the authoritative group snapshot, persist eligible apply operations in Room, verify downloaded bytes, apply only revisions newer than the device acknowledgement, and retry transient failures with a persisted exponential deadline.

The client uses periodic WorkManager polling, not Supabase Realtime or push delivery. WorkManager's minimum periodic interval and Android battery/network policies mean synchronization is not instantaneous or guaranteed at a specific time. The app must communicate this clearly. Upload retries restart the upload from the staged file; byte-range resume is not implemented.

## Tagged Android releases

The release workflow accepts tags matching the app's `versionName` (for example, `v0.2.1-alpha`), builds a signed APK and AAB, and marks hyphenated versions as prereleases. Configure these GitHub Actions secrets before creating a release tag: `KEYSTORE` (base64-encoded upload keystore), `SIGNING_KEY_ALIAS`, `SIGNING_STORE_PASSWORD`, and `SIGNING_KEY_PASSWORD`. Set `NURVA_SUPABASE_URL` and `NURVA_SUPABASE_PUBLISHABLE_KEY` as repository variables (recommended) or secrets. Those client values are embedded in the app; never put a Supabase service-role key in the Android build or commit the keystore/passwords.

For account recovery, configure the Supabase password-reset email template to show the one-time `{{ .Token }}` code and instruct users to enter it in Nurva. The app verifies the recovery OTP and updates the password using the resulting short-lived session; it does not route bearer tokens through an unverified custom URI scheme.

## Security boundaries

- The Android application only embeds a Supabase publishable key. Service-role credentials belong only in the Edge Function environment.
- Invitation tokens are returned once and stored as hashes.
- Device secrets are encrypted using Android Keystore and must never be logged.
- Wallpaper objects are private; signed transfer capabilities are short-lived and scoped by server-side membership and device checks.
- Group deletion first blocks new authorized sync work, waits for outstanding signed upload authorizations to expire, removes all objects under the group storage prefix, and finally cascades the database records. If Storage cleanup fails, the group remains blocked and retry resumes cleanup.
- Account deletion requires password reauthentication and refuses accounts that still own groups. Shared wallpaper/theme/invitation history is retained with creator attribution reassigned to the owning account; memberships, devices, and the auth identity are removed.
- Transport encryption uses HTTPS. End-to-end encryption is not implemented or claimed.
- Revocation prevents future authorized access but cannot erase wallpaper files already downloaded to a device.

## Release blockers requiring external verification

1. Configure and deploy a disposable Supabase project using every migration and Edge Function.
2. Run account, invite, publish, download, revoke, and reconnect flows with separate accounts on multiple devices and networks.
3. Audit database RLS, Storage policies, Edge Function authorization, session handling, and account/data deletion.
4. Verify wallpaper application, lock-screen behavior, background limits, and accessibility on supported Android versions and OEM devices.
5. Complete Play privacy/Data Safety declarations, policy links, screenshots, signing setup, and staged testing.
