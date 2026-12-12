# Nurva 1.0 acceptance matrix

## Accounts

- [ ] User can sign up, confirm email and sign in
- [ ] User can recover a password using the configured email code
- [ ] User can reauthenticate and change password
- [ ] User can update display name
- [ ] Session refresh, expiry and revoked-token behavior are verified
- [ ] Account deletion is verified while not owning a group

## Groups and invitations

- [ ] Separate accounts can create and join private groups
- [ ] Editor/viewer permissions are enforced
- [ ] Invitations expire and enforce use limits
- [ ] Invitations can be listed and revoked
- [ ] Owners can transfer ownership
- [ ] Prior owners become admins
- [ ] Member removal and device revocation are verified
- [ ] Group deletion removes private Storage and database records

## Synchronization and wallpaper

- [ ] Wallpaper upload validates format, dimensions, hash and size
- [ ] Private staged uploads survive app/process restarts and retry when connectivity returns
- [ ] Upload cancellation stops the active request and removes its staged file
- [ ] Retry behavior, upload progress states and missing-file errors are verified on device
- [ ] Revisions apply on lock, home or both
- [ ] Mosaic assignments apply to the correct devices
- [ ] Older revisions can be applied on one device without changing group current state
- [ ] Restoring an older revision publishes it as a new group revision
- [ ] History download failures preserve verified cache files and can be retried
- [ ] Offline updates reconnect and apply once network returns
- [ ] Process-death and app-update recovery preserve the outbox
- [ ] Concurrent updates reconcile without duplicate apply operations
- [ ] Sync status is visible and actionable
- [ ] Multiple accounts and devices are tested through offline/reconnect, process death, concurrent updates, upload cancellation, wallpaper application and device revocation

Known limitation: upload retries restart from the staged file; byte-range resume is not implemented. Synchronization uses periodic WorkManager polling, not realtime or instant push delivery.

## Notifications

- [ ] Notification permission onboarding works on Android 13+
- [ ] Wallpaper notifications are delivered
- [ ] Invitation/member/device notifications are delivered
- [ ] Notification taps open the intended group/account screen
- [ ] Token registration and logout/unregister are verified

## Security and privacy

- [ ] RLS and direct-table denial are verified in production
- [ ] Storage policy and signed capability tests pass
- [ ] Cross-account RPC/device-secret tests fail safely
- [ ] Edge Function secret keys are absent from app and GitHub logs
- [ ] Account/group deletion is verified with real user data
- [ ] Privacy Policy, Data Safety and support links are final

## Android UX

- [x] Loading, empty, offline, retry and error states are implemented
- [x] TalkBack live regions and key wallpaper/navigation labels are implemented
- [ ] Emulator Compose tests pass for screen-reader semantics, battery guidance, and large-text/dark panorama preview
- [ ] TalkBack navigation and announcements are tested on physical devices
- [ ] Large text and dark mode are tested on physical devices
- [ ] Tablet/foldable layouts are tested on physical devices
- [x] Battery-restricted behavior is explained in Settings
- [ ] Battery restrictions and wallpaper behavior are tested across supported Android versions and OEMs
- [ ] Startup/runtime performance and ANRs are profiled on real devices

## Release

- [ ] Unit and instrumentation tests pass
- [ ] Signed APK and AAB validate
- [ ] Upgrade from the previous release passes
- [ ] Internal test track passes
- [ ] Closed testing covers multiple accounts/devices/OEMs
- [ ] Crash/ANR monitoring is enabled
- [ ] Staged rollout and rollback criteria are documented
