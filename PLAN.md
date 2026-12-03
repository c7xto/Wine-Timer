# Christmas Wine Timer (Android) - plan, 4 Dec 2026

Same build as the other season apps: plain Java, `build.ps1`, no Gradle, signed with the key in E:\android-tools\keys. Open source on GitHub after Joel's yes.

## What it does
1. Pick a recipe (grape, pineapple, beetroot, ginger) and a "ready by" date (default 24 Dec). The app works the schedule backwards: start day, stir days (daily for the first 7-10 days), strain day, rest, bottle.
2. Shows today's job on one big card with a countdown ring ("Stir today", "Strain in 3 days").
3. Reminders, all free, no server:
   - **Phone notification** (AlarmManager, survives reboot) with "Done" and "Snooze 1 h" buttons.
   - **Google Calendar**: one tap adds every step as calendar events with a popup reminder AND an email reminder (Google Calendar sends the email itself), so reminders reach any device.
   - **WhatsApp**: save family numbers; each reminder has a "Tell family" button that opens WhatsApp with the message already typed ("Wine strain day! Come taste 🍷"). One tap to send.
   - **Email**: "Share schedule" sends the full plan by email or any app.
4. Done log: tick each stir, note sugar/yeast added, a photo of the jar.

## Why WhatsApp is one-tap, not fully automatic
Fully automatic WhatsApp needs the Meta Cloud API: a business account, a token, approved message templates and a fee per message, plus a server. Unofficial libraries can get the number banned. One-tap is free and safe.

## Reel angle
"Grandma's Christmas wine, but the app nags you to stir it." Timely: wine needs 2-3 weeks, so post this week.

## Done means
APK installs on a phone, a test schedule fires a notification, the calendar events appear with email reminders, the WhatsApp button opens a typed message.
