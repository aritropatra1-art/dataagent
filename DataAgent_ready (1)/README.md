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

## Social Bridge (two phones, one room code) — now with multiple Rooms
Open **Social Bridge** on the home screen on BOTH phones.
1. Phone A: tap *New code*, *Share code*, role = **Provider**, enter phone B's number (with country code).
2. Phone B: paste the same code, role = **Receiver**, enter phone A's number.
3. Both: grant SMS / Phone / Notification access, switch on, tap **Save & connect** (a "HELLO" SMS pairs them).
4. Provider sets its data limit + reset period. At e.g. 80% usage it works out the next reset time and SMSes a plan to the receiver, who confirms. Right after the reset the provider calls and the receiver answers automatically.

Transport is plain SMS (no internet, no servers). Auto-answer only works inside a ±20 min window around the planned time, and only for the planned peer's room code.
Limits: WhatsApp video steps are experimental (button labels differ by version). Carrier video calls may be answered audio-only by Android's answer API; app calls answered via the notification's Answer button keep video.

## App call skills (WhatsApp / Instagram / Facebook / Messenger / any)
Home → *App call skills* → **+ App** → pick the app (its icon and name are shown). Edit its contact username and labels if needed.
* **Placing a call:** opens the app (deep link if known, e.g. WhatsApp by number), taps your *first taps* (Instagram/Facebook inbox), finds the contact by username (or by the learned profile-photo picture), presses the video button by its label, then the confirm button.
* **If the app was updated** (version change detected) and the button can't be found, you get a notification: *teach me the new button*.
* **Teach:** pick a screenshot (or "Capture in 8s"), drag a box around the video button / profile photo, Save. The new picture is stored and **everything learned for the older app version is deleted** – only the up-to-date data stays (max 3 pictures per item for light/dark themes). After a successful call, unverified old data is also dropped.
* **Receiver side:** choose the same app in the Bridge. Before auto-answering it checks the app (package), the caller's username in the call notification and, if you taught a profile photo, compares it with the notification's picture.
* Matching is a small on-device image matcher (no ML library, no internet). Screenshots need Android 11+.

## Coded messages + chat
The phones never send plain text. Each message is a short alphanumeric code `ACTION-TIME-SIGNATURE`, e.g. `PL-N3K2F-8A41C0`
(HI hello · HR hello-back · PL call planned · AK confirmed · CX cancelled; TIME = minutes since 1970 in base-36; SIGNATURE is derived from the secret room code).
Open a room's **Chat** to see every code with its plain meaning. Several rooms can run at once.

## Record my taps
In a rule, tap **● Record**, do the steps once in any app, pull down the notification and tap **STOP** (auto-stops after 90 s).
The steps (open app, tap by label, scroll, waits) are added to the rule. Passwords are never captured.

## Appearance & history
Home → Appearance: Auto/Dark/Light and 5 accent colours. Home → Usage history: 7/30-day data graph with your daily limit line.
