
<div align="center">

  <img src="fastlane/metadata/android/en-US/images/icon.png" width="120" alt="Nurva app icon">

  # Nurva

  **Closer, on every screen.**

  Shared wallpapers. Your people. Wherever they are.

  ![Android](https://img.shields.io/badge/Platform-Android-3DDC84?logo=android&logoColor=white)
  ![Kotlin](https://img.shields.io/badge/Language-Kotlin-7F52FF?logo=kotlin&logoColor=white)
  ![Status](https://img.shields.io/badge/Status-In_Development-orange)
  ![License](https://img.shields.io/badge/License-GPL--3.0-blue)

</div>

---

## What is Nurva?

Nurva is a shared wallpaper space for people and Android devices that belong together.

Create a private group, invite the people who matter to you, and share a wallpaper across your devices — wherever everyone is.

Whether you're together or far apart, Nurva brings a little more of your people to every screen.

**Every screen. In sync.**

## Who is Nurva for?

Nurva is designed for people who want their devices to feel connected:

- **Couples:** Share wallpapers and meaningful moments, even across distances.
- **Friends:** Give your group a shared identity.
- **Families:** Keep everyone connected through a shared screen.
- **Communities:** Create a common visual experience for your members.

## Core features

Nurva brings wallpaper discovery together with private group sharing:

| Feature | Description |
|---|---|
| Private groups | Create groups and invite other people |
| Wallpaper synchronization | Share wallpaper updates with group members |
| Remote synchronization | Receive updates across different networks |
| Multiple devices | Manage multiple devices under an account |
| Device permissions | Control which devices can participate |
| Sync preferences | Configure individual synchronization settings |
| Wallpaper history | Track previous shared wallpaper revisions |
| Offline recovery | Reconcile missed updates after reconnecting |
| Scheduled changes | Plan shared wallpaper changes |
| Shared themes | Create a consistent visual identity |
| Mosaic wallpapers | Combine images into shared visual compositions |
| Member management | Manage group membership and permissions |

*Nurva is in pre-release development. Some cloud and background behaviors require a configured backend and device-level verification; see the acceptance matrix before relying on them.*

## How synchronization works

Nurva is designed around cloud-based synchronization rather than requiring devices to share the same Wi-Fi network.

The intended synchronization flow:

1. A group member publishes a wallpaper.
2. Nurva securely uploads and registers the new revision.
3. The cloud records the update.
4. Authorized group devices discover the new revision.
5. Devices download the wallpaper when connectivity is available.
6. The application processes and applies the update according to device settings and Android permissions.

Devices that are offline can recover missed updates when they reconnect.

**Important:** Android controls how and when applications can modify system wallpapers. Background execution, battery restrictions, permissions and manufacturer-specific behavior can affect automatic application.

## Technology

Nurva is built using modern Android and cloud technologies.

| Technology | Purpose |
|---|---|
| Kotlin | Primary application language |
| Jetpack Compose | Modern Android UI |
| Android SDK | Native Android functionality |
| Room | Local database and synchronization state |
| WorkManager | Background synchronization and retry handling |
| Supabase Auth | User authentication |
| Supabase PostgreSQL and RPC | Group, membership, device, and revision state |
| Supabase Storage and Edge Functions | Private wallpaper transfer and validation |

The backend is designed to support future clients beyond Android.

## Architecture

Nurva follows a cloud-first synchronization architecture:

```text
       Android Device A
              |
              |
       Publish Wallpaper
              |
              v
       Supabase Backend
       /      |       \
    Auth   Database   Storage
              |
              |
       Synchronization
              |
       +------+------+
       |             |
       v             v
 Android Device B  Android Device C
       |             |
       v             v
  Receive Update  Receive Update
```

The backend is responsible for authorization, group membership, wallpaper revisions and access to shared content.

Local synchronization state and background workers help devices recover from interruptions and connectivity changes.

## Project status

Nurva is an Android app in active pre-release development. The repository includes the Nurva identity, wallpaper discovery, Supabase-backed accounts and private groups, member/device management, wallpaper history, and local synchronization recovery.

Nurva 1.0 is not yet a production release. The deployed backend, security policies, end-to-end recovery, real-device behavior, signed release, and Play Store assets still require verification. Track concrete acceptance work in [`docs/nurva-1.0-acceptance.md`](docs/nurva-1.0-acceptance.md) and the remaining implementation details in [`docs/feature-implementation-status.md`](docs/feature-implementation-status.md).

Product principles:

- Keep shared wallpaper changes private to invited groups.
- Make synchronization recover safely after offline periods.
- Be clear about Android background limits and device permissions.
- Validate the core experience before adding subscriptions or social features.

No production release is currently announced.

## Brand identity

Nurva uses a deep midnight, lavender, and teal visual palette with a paired-device mark. Keep the product name as **Nurva**, retain required upstream open-source attribution, and follow [`docs/nurva-brand.md`](docs/nurva-brand.md) when adding product, store, or marketing assets.

## Getting started

### Requirements

- Android Studio
- JDK 17
- Android SDK
- Git
- A configured Supabase project for backend-dependent functionality

### Clone the repository

```bash
git clone https://github.com/noisais/Nurva.git
cd Nurva
```

### Build the Android application

```bash
./gradlew assembleDebug
```

The debug APK should be generated at:

```text
app/build/outputs/apk/debug/app-debug.apk
```

### Supabase configuration

Backend-dependent features require a configured Supabase project.

Before running those features:

1. Enable the required authentication providers.
2. Apply the database migrations in the correct order.
3. Deploy the required Edge Functions.
4. Configure the application's local Supabase settings.

Never commit private keys, service-role credentials or other secrets to the repository.

## Roadmap

### Android

- [x] Initial Android application foundation
- [x] Initial Nurva synchronization infrastructure
- [x] Group and device management foundations
- [ ] Complete end-to-end synchronization
- [ ] Comprehensive offline and reconnection testing
- [ ] Production security review
- [ ] UI/UX refinement
- [ ] Closed beta testing
- [ ] Google Play launch

### Future platforms

- [ ] iOS application
- [ ] Web experience
- [ ] Cross-platform group management
- [ ] Expanded shared collections and personalization

Platform capabilities will be adapted to each operating system's permissions and restrictions.

## Security and privacy

Nurva is designed around private groups and controlled access.

Security priorities include:

- Authenticated users.
- Server-enforced group permissions.
- Database Row Level Security.
- Private wallpaper storage.
- Authorized upload and download operations.
- Secure device membership and permissions.
- Protection of sensitive backend credentials.

Security and privacy are ongoing development priorities.

## Contributing

Contributions, feedback and suggestions are welcome.

If you find a bug or have an idea that could improve Nurva, please open a GitHub issue.

Repository:

https://github.com/noisais/Nurva

## License

Nurva is distributed under the GNU General Public License v3.0.

See [LICENSE.md](LICENSE.md) for details.

---

<div align="center">

  **Nurva**

  *Closer, on every screen.*

  One group. One shared visual experience. Anywhere.

</div>

