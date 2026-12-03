# Publishing on Google Play

Chalaiden has two builds, set by the `store` flavour in `app/build.gradle.kts`.

| | github | play |
| --- | --- | --- |
| Ways to answer bKash | Automatic (Accessibility), Guided (keyboard), Shizuku, Root | Automatic, Guided |
| Updates | Checks GitHub Releases, shows the update sheet | None: Google Play updates it |
| Share Chalaiden | Sends the APK over Quick Share | Shares the Play Store link |
| Output | `assembleGithubRelease` → APK | `bundlePlayRelease` → AAB |

The code checks `BuildConfig.PLAY`, which is a constant, so R8 removes the parts of the github build that play leaves out. The Shizuku provider and `<queries>` entry are only in `app/src/github/AndroidManifest.xml`.

## Why there's no root or Shizuku on Play

Play has no rule that names root. But its Device and Network Abuse policy forbids apps that get around the phone's security or interfere with other apps. A build that runs `su` or a shell helper to type into the phone app's dialog is likely to be rejected. The Accessibility way does the same job through an API Play allows, as long as the app declares it (see below).

## Building the bundle

Merging to main runs `.github/workflows/release.yml`. It publishes the github APK as a release and keeps `app-play-release.aab` as a workflow artifact named `chalaiden-<version>-play`. Download that artifact and upload it to the Play Console.

To build it locally: `SIGNING_KEYSTORE=… SIGNING_PASSWORD=… ./gradlew :app:bundlePlayRelease`. Without those, the bundle is signed with the debug key and Play will refuse it.

### Signing

The bundle is signed with the same key as the GitHub APK. In the Play Console, under **Play App Signing**, choose to use your own app signing key and upload it with Google's PEPK tool. Then the Play and GitHub builds carry the same signature and can update each other (they share the `com.chalaiden.app` id). If you let Google generate the app signing key instead, a phone with the GitHub build has to uninstall it before installing from Play.

Raise `versionCode` for every upload. Play refuses a code it has already seen.

## Play Console checklist

### Store listing

- **Short description:** Pay, send money and cash out with bKash's *247# menu, no internet needed.
- **Full description:** say plainly that Chalaiden uses the Accessibility service to read and answer bKash's *247# menu, as the Accessibility policy requires. End with: "Chalaiden is an independent app. It isn't made by bKash Limited or connected to it. bKash is a trademark of bKash Limited."
- **Don't** use bKash's logo, colours or app icon in the icon, screenshots or feature graphic, and don't name the app after bKash. Impersonation is the most common reason a payments helper is taken down.
- **Privacy policy URL:** https://github.com/inj-src/chalaiden/blob/main/PRIVACY.md (it's only live once PRIVACY.md is on main).

### App content › Accessibility API declaration

Chalaiden isn't an accessibility tool (`isAccessibilityTool` isn't set), so it needs the declaration:

- **What it's used for:** "Chalaiden fills in bKash's *247# USSD menu for the user. The service only listens to the phone app (`com.android.phone`), which shows the USSD dialog. It reads the dialog's text to know which step bKash is on, and types the user's answers: the number, amount and reference they entered in Chalaiden, then their PIN once they've checked the summary. It never reads other apps, and nothing it reads leaves the device."
- **Video:** record the in-app disclosure sheet ("Chalaiden uses Accessibility", from Setup › Turn on in Settings), tapping Agree and continue, switching the service on, then one balance check run end to end. Use a test number and don't show a real PIN.
- The disclosure is shown before the app opens Settings › Accessibility, and stays until the user taps Agree. That's `A11yDisclosure.kt`, which every way into those settings goes through.

### App content › Data safety

| Question | Answer |
| --- | --- |
| Does the app collect or share user data? | Yes, but only through ML Kit's diagnostics (below). Payment details, numbers, amounts, the PIN and photos stay on the phone, so they aren't "collected". |
| Data types | App info and performance → Diagnostics. Device or other IDs (ML Kit's per-install ID). |
| Shared with third parties? | No (Google processing on the developer's behalf isn't sharing). |
| Processed ephemerally? | No |
| Required or optional? | Required (it's part of text recognition) |
| Encrypted in transit? | Yes |
| Can users ask for deletion? | No account exists; uninstalling removes all on-device data |

Check the answers against [ML Kit's data disclosure](https://developers.google.com/ml-kit/android-data-disclosure) for the version in `app/build.gradle.kts` before submitting.

### App content › Financial features

Declare: mobile money / payments helper. It doesn't hold funds, lend, or process payments itself. bKash processes every payment.

### Permissions

| Permission | Why |
| --- | --- |
| `CALL_PHONE` | Dials `*247#` on the chosen SIM, and asks each SIM's operator for its own number (`*2#` and the like, with no dialog) for Mobile recharge |
| `READ_PHONE_STATE` | Lists the SIMs so the user picks the one bKash is on |
| `CAMERA` | Scans a merchant's QR card or number, on the phone |
| `SYSTEM_ALERT_WINDOW` | Guided mode's helper card, shown over the phone app's *247# dialog |
| `INTERNET` | Downloads the current cash out charge |

`SYSTEM_ALERT_WINDOW` isn't a restricted permission on Play, but say what it's for in the listing.

### Other

- **Target API:** `targetSdk` is 36, which Play requires for new apps and updates from 31 August 2026.
- **Content rating:** fill in the questionnaire. There's no user content and no gambling.
- **Ads:** none.
- **16 KB pages:** the arm64 native libraries (ML Kit's) are 16 KB aligned.
