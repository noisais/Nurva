# Nurva Privacy Policy

*Draft for legal review before release.*

Nurva processes the minimum account, group, device, wallpaper and synchronization data needed to provide its shared-wallpaper features.

## Data collected

- Supabase account identifier and email address
- Optional profile display name
- Group membership and assigned role
- Registered device name and device preferences
- Invitation metadata, expiry and usage data
- Wallpaper revisions, image metadata, hashes and private Storage paths
- Shared theme and schedule configuration
- Synchronization acknowledgement and retry state

Nurva stores authentication tokens in Android Keystore-backed encrypted preferences. Wallpaper data is stored in private Supabase Storage and downloaded copies are kept in app-private device storage.

## How data is used

- Account authentication and password recovery
- Private group membership and authorization
- Shared wallpaper publication and synchronization
- Device preference and revision acknowledgement
- Scheduled theme execution
- Security, deletion and abuse-prevention operations

## Data sharing

Nurva does not sell personal data or share it for advertising. Infrastructure providers process data only to operate authentication, database, Storage and Edge Function services.

## Retention and deletion

Users may change their password and display name, remove memberships/devices, delete groups or request account deletion. Account deletion refuses accounts that still own groups and removes memberships, registered devices and authentication identity. Shared group history is reassigned only while the group still exists.

## Device permissions

Nurva requests wallpaper access, network access, boot rescheduling, notification permission and battery-optimization information only when needed for synchronization or wallpaper application. Android notifications are optional.

## Security

Nurva uses HTTPS, short-lived signed Storage capabilities, encrypted local session storage and server-side device-secret verification. End-to-end encryption is not implemented. Revoking a device prevents future server authorization but cannot erase files already downloaded locally.

## Contact and legal review

Before launch, replace this draft with the publisher's legal entity, jurisdiction, support email and current hosted Privacy Policy URL. The Play listing and Data Safety declaration must match the actual deployed providers and collection behavior.
