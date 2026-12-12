# Nurva 1.0 Play Store launch checklist

## Release engineering

- [ ] Set the production signing keystore and GitHub signing secrets
- [ ] Build and archive the signed release AAB
- [ ] Run App Bundle validation
- [ ] Verify the `com.nurva.app` application ID and namespace
- [ ] Verify `versionCode` and `versionName`
- [ ] Test upgrade from the previous APK
- [ ] Confirm no Supabase service-role key or signing secret is embedded

## Store listing

- [ ] Final app name and short/long descriptions
- [ ] 512 px app icon
- [ ] At least four high-quality screenshots
- [ ] Feature graphics and promotional artwork
- [ ] Privacy Policy URL
- [ ] Support email and website
- [ ] Developer identity and physical address
- [ ] Data Safety declarations matching deployed behavior
- [ ] Account deletion method disclosed

## Testing

- [ ] Internal test track with production signing
- [ ] Closed testing on supported Android versions and OEM devices
- [ ] Separate accounts, groups and devices
- [ ] Offline, reconnect, process-death and battery-restricted tests
- [ ] Wallpaper lock/home/both and mosaic tests
- [ ] Invitation expiry, revoke and use-limit tests
- [ ] Security, account deletion and group deletion tests

## Launch monitoring

- [ ] Enable Play pre-launch reports and Android vitals
- [ ] Enable crash and ANR collection
- [ ] Staged rollout: 1%, 5%, 20%, 50%, 100%
- [ ] Rollback/stop-rollout owner and criteria
- [ ] Release support and incident runbook
