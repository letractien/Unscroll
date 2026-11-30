# On-device test plan

Already exercised on a Samsung Galaxy A56 (SM-A566B): blocking, the language card and speech, reboot and upgrade, clock and time zone changes, and a screen-off energy measurement. Rerun the relevant steps after changing the monitor, the data model or the build setup.

Use the debug build for the log steps (`Log.v/d` are stripped in release) and the `benchmark` build for energy steps.
Log capture:

    adb logcat -v time -s UsageMonitorService:* BootReceiver:* BlockViewModel:* LearningViewModel:* Converters:* ActivityManager:W AndroidRuntime:E

## Enforcement
1. Grant Usage Access, Display over other apps, notifications. `adb shell dumpsys activity services com.oryvii.unscroll` shows `UsageMonitorService` foreground. `adb shell cmd appops get com.oryvii.unscroll` shows `GET_USAGE_STATS: allow` (`default` is handled as "use the permission grant").
2. Set a 1-minute daily limit on a browser and use it: one `Syncing stats` line, then at 60 s `BLOCKING: Daily limit reached`, block screen shows the sentence card at once (no empty or black frame first) and closes after 30 s without touching it; any touch restarts the 30 s and it does not count down while a sentence is being read aloud (not while TalkBack is on).
3. Reopen the blocked app 5 times: blocked every time, no new `Syncing stats` line (used-up quota is remembered for the day/period).
4. Blocked time window covering now: blocked, no redirect, text "is blocked at this time of day".
5. Reward rule: spend the balance in a reward app without its own limit: block screen with the reward message.
6. Vendor "pop-ups from the background" off: retries slow 0.5 s, 3 s, 15 s and one "cannot show the break screen" notice appears; it clears when the block screen shows.

## Energy (screen off)
7. `adb shell dumpsys batterystats --reset`, `dumpsys battery unplug`, screen off for 60 min with a limit enabled; `dumpsys batterystats com.oryvii.unscroll`: no wake locks, 0 wakeup alarms, no jobs, CPU a few hundred ms, no network bytes.
8. `dumpsys alarm | grep -A6 com.oryvii.unscroll`: at most one far-future WorkManager alarm. `dumpsys jobscheduler | grep com.oryvii.unscroll`: nothing.
9. Screen on, unlimited app 10 min: `top -b -n 1 -p $(adb shell pidof com.oryvii.unscroll)` under 1% CPU; limited app under 2%.
10. Doze: `dumpsys deviceidle force-idle`, then screen on and open a limited app: blocked within 1-2 s. `dumpsys deviceidle unforce`.

## Process death, boot, update
11. `adb shell run-as com.oryvii.unscroll kill -9 <pid>`: Android 12-14 restarts in the foreground; Android 15+ may refuse to restart it from the background: then the app posts "Limits are paused - tap to resume" and does not crash-loop. `dumpsys dropbox --print data_app_crash` has no unscroll entry.
12. `adb reboot`: service back within about a minute. `adb install -r` of a new build over an old one (same key, DB v11/v12): limits, favourites, languages intact; no migration error in logcat.
13. Clock +2 h / -2 h and time zone changes (`adb shell cmd alarm set-time`, `set-timezone`): rescan, correct blocking, reward balance not inflated.
14. Session that wraps midnight (23:00-01:00): blocked until 01:00; dashboard and settings card agree.

## Questions and bonus time
(Not yet run on a device: this build was checked by unit tests only.)
1. Language learning on, bonus off: reach a daily limit. The block screen first shows the Vietnamese meaning, the situation and the prompt to say the sentence in the study language, with *Show choices (3)* counting down to *Show choices*; only then the four sentences, *I don't know* and *Check* (*Check* is disabled until one is chosen). Rotating during the countdown keeps it running. Choose, check: the verdict, the sentence card with *Listen* and *Save*, the next review time, and *Next question*.
2. With four long sentences or a large font size, the options scroll and *I don't know* / *Check* stay in view. In Traditional Chinese the options use Taiwan glyphs on a device set to another language.
3. Rotate the screen before and after checking; reopen the blocked app within 60 s without answering: the same question, the chosen option still chosen. After answering and reopening: a new sentence.
4. Bonus on (Language learning screen, 5:1): answer right after a few seconds. The banner shows "+N s of bonus time". Tap *Close*, reopen the blocked app: it opens again for about that many seconds and then is blocked again (`Syncing stats` and `BLOCKING` lines in the log). A wrong answer or *I don't know* adds nothing. Answering in under 2 s adds nothing.
5. 10:1 gives half of 5:1. Turning the bonus switch off blocks the app again at once; turning it on restores today's bonus. The bonus of one app does not open another app.
6. A restricted time window or the earned-time block still shows a question but earns nothing. After 30 minutes of bonus in a day the banner says today's limit is reached. At midnight the bonus is gone.

## Permissions and learning
15. `appops set com.oryvii.unscroll GET_USAGE_STATS ignore`: within 30 s the notification says monitoring is paused; `allow` restores within 5 s. Same for `SYSTEM_ALERT_WINDOW`.
16. Open the card and tap Listen within 1 s: "Speech is not ready yet". Without the zh-TW voice: "No ... voice is installed". With the TTS app disabled: "not available", no crash.
17. Rotate, dark mode, `font_scale 2.0` on every screen: no crash, dialogs survive, no white flash.
18. 100+ installed apps: `dumpsys gfxinfo com.oryvii.unscroll` after scrolling the picker, janky frames under 10%. `am send-trim-memory ... COMPLETE` releases icon memory.
19. Backup: `bmgr transport com.android.localtransport/.LocalTransport`, `am force-stop`, `bmgr backupnow`, `pm clear`, `bmgr restore`: limits, earned time rule, learning progress return.
20. Finish with `adb logcat -b crash -d` and `dumpsys dropbox --print data_app_anr`: no unscroll entries.

## Before a Play upload (owner)
* The `release` build type has no signing config: create an upload key, enable Play App Signing.
* Bump `versionCode` for every upload; run `./gradlew :app:lintRelease :app:connectedDebugAndroidTest :app:bundleRelease`.
* `docs/PRIVACY_POLICY.md` and `docs/PLAY_CONSOLE_DECLARATIONS.md` do not mention the learning data (sentences seen, ratings, favourites, languages), text-to-speech or the two warning notifications; add them, update the date and the contact email.
* Smoke-test the R8 `benchmark`/`release` build on every screen (ViewModels are created reflectively).
