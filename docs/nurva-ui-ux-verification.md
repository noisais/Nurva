# Nurva UI/UX verification

## Device matrix

- Phone in portrait and landscape
- Tablet in portrait and landscape
- Foldable unfolded and folded
- Android 12, 13, 14 and 15 or the latest supported versions
- Minimum supported Android 7.0 device
- Light and dark themes
- Small, default and largest text scaling
- TalkBack enabled

## Required states

- Signed out and signed up but unconfirmed
- Password recovery and resend
- Empty groups and empty wallpaper history
- Offline sign-in, sync and publish attempts
- Retryable server/network error
- Loading and progress during upload
- Queued upload survives force-stop/restart, retries after reconnect, and can be cancelled
- Failed history download shows a retryable error without replacing verified cached content
- "Apply here" changes only the current device; "Restore group" publishes a new shared revision
- Queued, approval-pending and retry-pending sync operations
- Revoked or deleted group
- Expired or exhausted invitation
- Battery restriction enabled and disabled

## Accessibility

- Every icon-only control has a meaningful content description
- Status changes are announced by live regions
- Touch targets remain usable at large text scale
- Focus order follows visual order
- Error text is not conveyed by color alone
- Navigation labels are visible and announced

## Layout

The bottom navigation shell switches to a navigation rail at 600 dp or wider. Verify:

- No clipped cards or buttons
- No horizontal overflow
- Text wraps at large font sizes
- The group dashboard remains usable in split screen
- The app bar, bottom bar and rail do not overlap edge-to-edge content
