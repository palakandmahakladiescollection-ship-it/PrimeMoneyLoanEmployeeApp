# Prime Money Loan Employee App — Clean Android Project

This is a clean Android Studio / GitHub Actions project. It keeps the existing Supabase email/password employee authentication and validates the authenticated user's `profiles` row (`role = employee`, `active = true`). The Dialer includes saved SIM selection and places calls through Android Telecom with the chosen `PhoneAccountHandle`.

## GitHub Actions setup

1. Create a new empty GitHub repository (recommended) or completely clear the old repository before uploading these project files.
2. Upload the **contents of this folder** to the repository root. The root must contain `settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, `.github/`, and `app/` directly. Do not upload an extra parent folder.
3. In GitHub: Settings → Secrets and variables → Actions → New repository secret.
   - Name: `SUPABASE_ANON_KEY`
   - Value: your existing Supabase anon/publishable key.
4. Open Actions → Build Prime Money Loan Employee App → Run workflow (or push to `main`).
5. When successful, open the run and download the `PrimeMoneyLoan-EmployeeApp-debug-apk` artifact.

## Build versions

- Android Gradle Plugin: 8.7.3
- Kotlin: 2.0.21
- Gradle: 8.9 (installed by the GitHub Actions workflow)
- JDK: 17

## SIM selection

The app reads Android's call-capable phone accounts. The chosen account is saved locally on the device and passed to `TelecomManager.placeCall`. SIM labels and availability depend on the handset, Android version, and enabled SIMs. Test outgoing calls on a dual-SIM Android phone before deploying to employees.

## Scope note

The existing login is retained. Leads and follow-up screens in this starter build remain UI placeholders until the CRM API/RLS integration is connected. This project does not claim to implement attendance or location controls.
