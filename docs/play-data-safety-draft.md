# Nurva Play Data Safety draft

This is a draft for publisher/legal review. Complete it from the deployed Supabase project, Firebase provider and real app behavior before Play submission.

## Account and authentication

- Collected: email address and account identifier
- Optional: profile display name
- Purpose: account authentication, account management and security
- Sharing: infrastructure provider only, not advertising
- Encryption in transit: yes
- Deletion: available in-app after ownership requirements are satisfied

## App activity and synchronization

- Collected: group membership, role, device name, device preference, revision acknowledgement, retry state
- Purpose: app functionality and synchronization
- Sharing: not shared for advertising
- Deletion: group/account deletion removes server records subject to shared-history/legal-retention review

## User content

- Collected: uploaded wallpaper images and private group metadata
- Purpose: app functionality
- Sharing: not public; shared only with authorized group members
- Encryption in transit: yes
- Deletion: group or account deletion workflows remove private Storage objects and database records

## Device identifiers and push

- Collected: push registration token when the provider is configured
- Purpose: wallpaper, invitation and synchronization notifications
- Sharing: notification provider only
- Deletion: disable/unregister from the app or delete the account

## Security review

Confirm whether Play requires collection/security declarations for:

- Crash and ANR diagnostics
- Analytics or provider telemetry
- Push delivery identifiers
- Infrastructure logs and retention
- Account recovery and support communications

Use the actual Play SDK/provider configuration. Do not mark fields as uncollected if crash reporting or analytics is enabled later.
