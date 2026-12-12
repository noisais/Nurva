# Nurva security audit checklist

## Database

- [ ] Every application table is RLS-enabled
- [ ] Mobile roles cannot directly read or write application tables
- [ ] Every security-definer RPC validates authentication
- [ ] Every group RPC validates active membership and device secret
- [ ] Owner/admin/editor/viewer permissions match each operation
- [ ] Deleted groups and removed members lose sync authorization
- [ ] Device secrets are hashed and never returned
- [ ] Invitation tokens are hashed and expire/use-limited
- [ ] Group deletion remains resumable and service-role-only finalizes
- [ ] Account deletion rejects owned groups before data removal

## Storage

- [ ] Bucket is private
- [ ] Object paths are scoped to group UUID
- [ ] Signed upload/download capabilities expire
- [ ] Publish verification matches MIME, dimensions, hash and size
- [ ] Revoked devices cannot obtain download or upload capabilities
- [ ] Group deletion removes remaining private objects

## Edge Functions

- [ ] Service-role key exists only in server environment
- [ ] Every request validates bearer session
- [ ] Every request validates group membership and device credential
- [ ] Errors do not leak credentials or Storage signed URLs in logs
- [ ] CORS is restricted to supported clients
- [ ] Push credentials are not committed

## Android

- [ ] Session tokens remain encrypted in Android Keystore-backed storage
- [ ] Device secrets remain encrypted and are not logged
- [ ] Rejected refresh tokens clear terminal sessions
- [ ] Downloaded bytes and SHA-256 hashes are verified
- [ ] Revoked or deleted local data is cleared
- [ ] Notification permission is optional and clear
- [ ] Release builds exclude debug configuration and secrets
