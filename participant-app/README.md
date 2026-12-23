# Crowded participant app

Flutter app for participants, on mobile and the web ([ADR 0006](../docs/deliverables/adr/0006-technology-stack.md)).

## Setup

**Prerequisites:** Flutter 3.47, the version CI pins (3.47.7), and Chrome for `flutter run -d chrome`. [`scripts/local/setup.sh`](../scripts/local/setup.sh) (`setup.ps1` on Windows) checks Flutter and creates `.env` ([Getting Started](../README.md#getting-started)). Signing in, the notifications and the pages of events Core knows need Core and Notifications behind the router, as `scripts/local/stack-up.sh` runs them; the other screens run on demo data. The session outlives a reload ([ADR 0021](../docs/deliverables/adr/0021-browser-sessions-in-cookies-with-refresh-tokens.md)): on the web Core keeps it in cookies, and on Android and iOS the tokens are in the phone's secure storage (`flutter_secure_storage`). At start-up the app asks Core who is signed in (`GET /me`), and `HttpAuthApi.client()` refreshes an expired token by itself for every request to Core and Notifications.

**Configuration from `.env`:** `PARTICIPANT_APP_PORT` (8090).

**Push (Android and iOS only):** the app registers for push with Firebase Cloud Messaging after sign-in, when the participant allows notifications, and an opened push shows its notification's page ([ADR 0010](../docs/deliverables/adr/0010-external-integrations.md)). The Firebase project's identifiers are given at build time; they are not secret. Without them the app has no push, and notifications reach the notification center and the live banners only:

```bash
flutter run --dart-define=FIREBASE_PROJECT_ID=<id> --dart-define=FIREBASE_API_KEY=<key> \
  --dart-define=FIREBASE_MESSAGING_SENDER_ID=<sender id> \
  --dart-define=FIREBASE_ANDROID_APP_ID=<app id> --dart-define=FIREBASE_IOS_APP_ID=<app id>
```

**Running it alone,** from source, without the whole Docker stack:

| Step | Debian, macOS | Windows (PowerShell 7) |
|---|---|---|
| Run `flutter run -d web-server` on `http://localhost:8090/` | `scripts/local/start.sh participant-app` | `scripts\local\start.ps1 participant-app` |
| Follow its log | `scripts/local/logs.sh participant-app` | `scripts\local\logs.ps1 participant-app` |
| Stop it | `scripts/local/stop.sh participant-app` | `scripts\local\stop.ps1 participant-app` |

The web server compiles the app when the page first opens. For hot reload and the mobile targets, run it in the foreground from this folder instead, the same on every OS:

```bash
flutter pub get
flutter run -d chrome
```

**On an Android emulator,** with push, against the local stack (`scripts/local/stack-up.sh`):

1. Install Android Studio. In its Device Manager, create a device whose system image says **Google Play** (push needs Google Play services), then run `flutter doctor --android-licenses`. On Debian, the emulator needs KVM: `sudo apt install qemu-kvm`, `sudo adduser "$USER" kvm`, then log in again.
2. Start it: `flutter emulators`, then `flutter emulators --launch <id>`. `flutter devices` lists it as `emulator-5554`.
3. Copy `dart-defines.example.json` to `dart-defines.json` (git-ignored) and fill in the values from the Firebase console (Project settings → General → Your apps). The emulator reaches the computer's `localhost` as `10.0.2.2`; debug builds may use plain HTTP. The Firebase console shows no API key for a project without a web app: take `current_key` from the Android app's `google-services.json` (download it there, read the key, delete the file).
4. Run it from this folder: `flutter run -d emulator-5554 --dart-define-from-file=dart-defines.json`. Sign in with a demo account, allow notifications, then publish a change in the backoffice to an event the participant follows: the push arrives, and opening it shows the change.

On a phone over USB, use the computer's LAN address in `API_BASE_URL` instead of `10.0.2.2`; the stack listens on `127.0.0.1` only, so forward it, for example `socat TCP-LISTEN:8080,bind=<LAN address>,fork TCP:127.0.0.1:8080`. Notifications sends push only with the Firebase service account key: start the stack with `FCM_SERVICE_ACCOUNT="$(cat <key>.json)" scripts/local/stack-up.sh` ([notifications README](../notifications/README.md)).

**Tests and checks,** from this folder, the same on every OS:

```bash
flutter test --coverage    # CI fails below 80% line coverage
dart format --output=none --set-exit-if-changed lib test
flutter analyze --fatal-infos
```

## Structure

| Folder | Contents |
|---|---|
| `lib/ui/` | Design system: tokens and shared components |
| `lib/screens/` | Participant screens, one folder per area (wallet, import, event, report, requests, notifications, events, account) |
| `lib/data/` | Models, `AppStore` and the API clients: sign-in (`auth_api.dart`), notifications (`notifications_api.dart`) and their settings (`notification_settings_api.dart`), event pages (`events_api.dart`), ticket import (`tickets_api.dart`), the copy of the participant's events kept on the device (`offline_cache.dart`) and the connections: joining a public event and listing the participant's events (`connections_api.dart`); the rest is demo data until the Core API exists |
| `lib/app.dart` | Routes (`go_router`); each route notes its mockup code (P1, P2, …) |

The notification settings (C2) load from Notifications and save each switch at once, for every event or, from C2's "Por evento" or the event page, for one event; turning off official changes or operational alerts asks for confirmation first, and a refused change is undone. Without a session they stay on the device. The notification center (P8) lists the participant's notifications from Notifications and shows each new one as a banner at the top of the page while the app is open, through the live stream; after the connection drops it reconnects and loads what it missed. The event page (P5), its history (P6) and a change (P7) load an event Core knows, whose id is a UUID, from Core each time they open, then follow the event's live stream while open, so a published change or correction shows without a reload. When a later load fails or the stream drops, they keep showing what loaded last, with the time it was saved, and reconnect. The event page also loads the organization's requests, which P17 lists and the participant answers in Core (`GET /events/{eventId}/surveys`, `PUT /surveys/{surveyId}/response`); each participant sees only their own answer, and an urgent request's notification opens P17. Demo events keep demo requests, answered on the device. The wallet still lists demo events, so a seeded event is opened by its address (`/event/30000000-0000-4000-8000-000000000001` for Ana). The other screens use demo data relative to the current date, so the Festival Margens ticket is always "today". The Conta tab has switches to simulate being offline and being away from the venue (P12 "Não estás perto do recinto"), and a link to the component gallery (`/dev/components`). "PDF do bilhete" and "Captura de ecrã ou foto" in P2 open the system file picker (`file_selector`) and, with `TicketsApi`, send the PDF, PNG or JPEG to Core, which reads it; until the screens use the real sign-in the import uses demo data. P21 reads the access code from the QR code or as typed and, with `ConnectionsApi`, asks Core to connect, then opens the event's page; until the screens use the real sign-in it connects with demo data. P18 reads the venue's address and coordinates from Core, draws OpenStreetMap's map, asks Carris Metropolitana for the arrivals and disruptions near the venue, and, once the participant agrees, reads their approximate position once and asks OSRM for the walking and driving routes ([ADR 0023](../docs/deliverables/adr/0023-carris-metropolitana-and-osrm-for-directions.md)); it needs no key and sends nothing through Core. The entry code in P19 is drawn from the ticket until the ticketing simulator supplies real codes; on the website the code shows for two minutes after the password.

Offline: each time Core's list of the participant's events loads, the device keeps it in secure storage (`offline_cache.dart`), for that participant only. After the next sign-in or visit the list shows at once, with when Core read it, and stays when Core cannot be reached, with a "Sem rede" notice and a retry. An event page that cannot load shows what the list saved. Signing out, deleting the account, or Core ending the session deletes everything kept, and leaving an event deletes that event. The cache has a place for each ticket's entry code, which only a phone keeps; the browser's storage can be read by page scripts, so it never holds codes. Opening the app with no network still asks to sign in, because the session cannot be checked.

## Container image

The image serves the web build with NGINX as a non-root user on port 8080, with a health check at `/healthz`:

```bash
flutter build web --release
docker build -t crowded/participant-app .
docker run -p 8080:8080 crowded/participant-app
```

## CI

[`.github/workflows/participant-app.yml`](../.github/workflows/participant-app.yml) runs on every pull request that touches this folder and on every push to `main`:

| Job | What it checks |
|---|---|
| Analyze and test | `dart format`, `flutter analyze --fatal-infos`, `flutter test --coverage`; fails below 80% line coverage |
| Image (`main` only, after the checks pass) | Web build, Docker image, Trivy scan (fails on fixable HIGH/CRITICAL), a request to the running container, push to Docker Hub |

[`.github/workflows/security.yml`](../.github/workflows/security.yml) runs Gitleaks (committed secrets) and Trivy (dependency vulnerabilities and Dockerfile misconfigurations) on every pull request, on `main` and weekly. Dependabot opens weekly update PRs for pub packages, the base image and the GitHub Actions, which merge themselves once CI passes ([ADR 0011](../docs/deliverables/adr/0011-ci-pipeline-and-vulnerability-policy.md#dependabot)). The Flutter version is pinned in the workflow (`FLUTTER_VERSION`); update it there when upgrading.

## Design system

The shared components follow the "0 · Componentes base" page and the participant screens of the [Crowded — Mockups](https://www.figma.com/design/EdgpgHGNgfRGewcW5kvbES/Crowded-%E2%80%94-Mockups) Figma file. Screens should import `package:crowded/ui/ui.dart` and use these components and tokens instead of raw colours or sizes.

| Need | Use |
|---|---|
| Colours, type, spacing, radii | `AppColors`, `AppTextStyles`, `AppSpacing`, `AppRadii`, `AppTheme.light()` |
| Buttons | `AppButton` (primary), `AppButton.secondary`, `AppButton.link`, sizes small/regular/large, optional `trailingIcon`, `AppInlineLink`, `AppCircleButton`, `AppChip` |
| Form fields | `AppTextField`, `AppTextField.multiline`, `AppSelectField`, `AppSegmentedControl`, `AppFieldLabel` |
| Choices | `AppCategoryTile` (P11), `AppRadioCard`, `AppOptionTile`, `AppNavigationCard` (P2) |
| Layout | `AppPanel`, `AppListGroup` / `AppListTile`, `AppIconBadge`, `AppStepHeading`, `showAppBottomSheet`, `showAppDialog` / `AppDialog` (desktop), `AppFloatingCard` |
| Navigation | `AppTopBar`, `AppTabBar` (mobile), `AppWebHeader` and `AppBreadcrumbs` (desktop), `isDesktopLayout` |
| Event information | `WalletCard`, `AlertBanner`, `CrowdLevelIndicator`, `ConfidenceIndicator`, `ConfirmationBar`, `EstimateNotice`, `SourceLabel` / `formatSource` |
| Tags | `AppTag` |
| States | `AppEmptyState`, `AppLoadingState`, `AppErrorState`, `AppResultHeader`, `AppStatusStrip.offline` / `.degraded` |

Rules carried over from the mockups:

- Every piece of event information shows its source and update time (`SourceLabel`); after 20 minutes it shows "Desatualizado".
- Crowd level, confidence and status always have text, never colour alone.
- Low-confidence participant estimates are not shown, and any estimate is shown with `EstimateNotice`.
- UI copy is in European Portuguese.

Inter is bundled in `assets/fonts/inter` (SIL Open Font License) so the app works offline. Icons are Material icons close to the ones in the mockups.
