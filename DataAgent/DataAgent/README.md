# Data Agent — offline smart data/battery saver for Android

A tiny rule-based agent that lives on your phone. **No internet permission, no API, no cloud.**
You define rules; it watches data usage and/or battery and, when a limit is hit, performs your list of steps
(end call, open an app, tap, swipe, press Back/Home, lock screen, notify…).

## Get the APK (no Android Studio needed)
1. Create a new GitHub repo and push this folder to the `main` branch.
2. Open the **Actions** tab → **Build APK** runs automatically (or press *Run workflow*).
3. When it finishes, open the run → **Artifacts → DataAgent-apk** → download → unzip → install `DataAgent.apk`.
4. Want a permanent download link? Push a tag: `git tag v1.0 && git push --tags` → APK appears under **Releases**.

(Or open the folder in Android Studio → *Build → Build APK(s)*.)

## First-time setup (in the app, "Setup" card)
| Grant | Why |
|---|---|
| Usage access | read data usage |
| Accessibility | tap / swipe / Back / Home / open apps / end VoIP calls |
| Phone | detect + end normal calls |
| Notifications | status + alert step |
| Display over apps | lets a rule open an app from the background |
| Unrestricted battery | stops the OS killing the agent |

Android 13+ (sideloaded app): if Accessibility is greyed out → *Settings → Apps → Data Agent → ⋮ → Allow restricted settings*.

## Two engines
* **Wake • check • sleep** – one alarm every N minutes, CPU sleeps in between. Checks faster as you near a limit. Best for heat/battery.
* **Constant** – background-thread watcher with adaptive speed (slower when far from limit / screen off). Battery rules react instantly via system events.

## Rule = trigger + condition + steps
* Trigger: Data only · Battery only · Data OR battery · Data AND battery
* Data: mobile / Wi-Fi / both, daily / weekly / monthly (custom reset day), MB or GB
* Condition: always, in call, not in call, screen off/on, specific app in front
* Steps: End call · Open app · Tap (x%,y%) · Tap text · Swipe · Back · Home · Recents · Lock · Notifications shade · Network settings · Wait · Notify
* Coordinates are **percent of screen**, so rules work on every screen size.

Example – "cut calls after 2 GB": Mobile data ≥ 2 GB daily · only while in a call · repeat ✔ · steps: End call.
Example – "turn data off at 15%": Battery ≤ 15% · steps: Open network settings → Wait 1s → Tap text "Mobile data".

## Honest limits (Android rules, not bugs)
* Android does not let normal apps toggle mobile data directly — use *Open network settings + Tap text* steps (works via Accessibility).
* Ending a normal call uses the system API; ending WhatsApp/Telegram-style calls clicks the on-screen "End/Hang up" button via Accessibility.
* Data usage comes from Android's own counters (same as Settings → Data usage).
* Some brands (Xiaomi, Oppo, Vivo, Samsung) need "Autostart" + "No restrictions" for background apps.
