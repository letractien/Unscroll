# Google Play Console Declarations

Ready-to-use answers for the Play Console forms. They match the code as of October 25, 2026 (package `com.oryvii.unscroll`). If the code changes what it accesses, update both this file and `PRIVACY_POLICY.md`.

## 1. Privacy policy

Host `docs/PRIVACY_POLICY.md` on a public web page (for example GitHub Pages or Google Sites), fill in the contact email, and enter the URL in **App content > Privacy policy**.

## 2. Data safety

| Question | Answer |
|---|---|
| Does your app collect or share any of the required user data types? | **No** |
| Is all user data encrypted in transit? | Not applicable: the app has no internet access and sends nothing. |
| Do you provide a way for users to request that their data be deleted? | Data never leaves the device. Uninstalling the app or clearing its storage deletes it. |

Reason: the app declares no `INTERNET` permission and contains no analytics, ads or crash-reporting SDKs. App-usage data read through Usage Access is processed only on the device. Android Backup to the user's own Google account is not collection by the developer.

## 3. Foreground service: `specialUse`

**App content > Foreground service permissions**, then select **Special use**.

- **Description:** Digital wellbeing. The service enforces the app time limits and blocked hours the user configured. It checks which app is in the foreground (via Usage Access, on the device only) and shows a break screen when a limit is reached, so it has to keep running while the user uses other apps.
- **Why other types do not fit:** It is not data sync, media playback, location, a phone call or similar. Enforcing a limit has to happen the moment it is reached, while another app is in front, so WorkManager or deferred jobs cannot do it.
- **User impact if the system defers or stops it:** limits are not enforced and blocked apps stay usable.
- **Video:** record a short screen capture:
  1. set a 1-minute limit on an app;
  2. open that app;
  3. show the break screen appearing;
  4. show the ongoing notification.

## 4. Sensitive permissions

| Permission | Declaration | Notes |
|---|---|---|
| `PACKAGE_USAGE_STATS` (Usage Access) | No form; must match the in-app disclosure. | The app shows an explanation (`disclosure_usage_body`) before opening the Settings screen. |
| `SYSTEM_ALERT_WINDOW` | No form. | The app shows an explanation (`disclosure_overlay_body`) before opening Settings. Used only to show the break screen over other apps. |
| `QUERY_ALL_PACKAGES` | **Not used.** | Replaced by a `<queries>` element for launcher apps. |
| `RECEIVE_BOOT_COMPLETED` | No form. | Restarts enforcement after a reboot. |
| `POST_NOTIFICATIONS` | No form. | Requested at runtime on Android 13+. |

## 5. Other App content items

- **Ads:** No ads.
- **Target audience:** 13+ (or 18+), not designed for children.
- **Content rating:** complete the questionnaire. The app has no user-generated content, chat, location or purchases.
- **App access:** no login. Reviewers need to grant Usage Access and Display over other apps when the app asks.

## 6. Testing requirement for new personal accounts

Personal developer accounts created after November 13, 2023 must run a **closed test with at least 12 testers for 14 continuous days** before they can apply for production access.
