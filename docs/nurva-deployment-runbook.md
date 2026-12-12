# Nurva deployment runbook

## Supabase

1. Create the production Supabase project.
2. Confirm email, recovery, rate-limit and redirect settings.
3. Apply every migration in `backend/supabase/migrations` in filename order.
4. Deploy every function in `backend/supabase/functions`.
5. Set Edge Function secrets:
   - `SUPABASE_URL`
   - `SUPABASE_ANON_KEY` or the project publishable key
   - `SUPABASE_SERVICE_ROLE_KEY`
6. Configure Storage bucket `nurva-wallpapers` as private with a 50 MiB limit.
7. Configure the password recovery email to show `{{ .Token }}`.
8. Verify the hosted project URL and publishable key, never a secret key.

## Android

Set Gradle/local properties:

```properties
NURVA_SUPABASE_URL=https://PROJECT_REF.supabase.co
NURVA_SUPABASE_PUBLISHABLE_KEY=sb_publishable_REPLACE_ME
```

Set GitHub Actions variables or secrets for CI builds. Release signing requires `NURVA_SIGNING_STORE_FILE`, `NURVA_SIGNING_STORE_PASSWORD`, `NURVA_SIGNING_KEY_ALIAS` and `NURVA_SIGNING_KEY_PASSWORD`.

## Push provider

FCM delivery is provider infrastructure, not a code secret. Configure the Firebase Android app and Google Services credentials in the deployment environment. Register FCM tokens through `nurva_register_push_device` and disable tokens through `nurva_unregister_push_device`.

Do not commit the Firebase admin credential or Service Account JSON to the repository.

## Acceptance test

1. Create separate owner/member accounts.
2. Create a private group and invite both editor and viewer accounts.
3. Revoke an invite and confirm it cannot be joined.
4. Publish, reconnect, offline, and apply a wallpaper.
5. Restore an older revision after clearing the local cache.
6. Transfer ownership and verify the old owner becomes admin.
7. Remove a member and revoke a device.
8. Delete a group and confirm private Storage cleanup.
9. Attempt account deletion while owning a group; then transfer/delete the group and retry.
10. Rotate sessions and revoke devices before repeat acceptance tests.
