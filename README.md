# Hisaab

[![Build APK](https://github.com/hashirkhan21/budget-app/actions/workflows/build.yml/badge.svg)](https://github.com/hashirkhan21/budget-app/actions/workflows/build.yml)

A personal Android app (Android 8 or newer, such as a Samsung S25 FE or a Redmi Note 13): budget tracker with Google Sheet sync, tasks and to-dos, and reminders.

- **Money:** quick add with a calculator and one-tap repeats, categories with monthly budgets, 80% / 100% alerts and optional rollover, main categories (like Office) over categories, account balances and transfers, recurring bills with a 7-day preview, a dashboard with date filters and a money in and out chart, 6-month reports and a month-end forecast, savings goals, lent and borrowed money, a monthly summary, search and filters, CSV export, swipe to delete with a Recycle bin, and an inbox of payments found automatically. A new payment gets the category of the latest one with the same name (any capitals).
- **Finding payments:** notifications from any banking or wallet app you link in **Settings > Banking apps** (UBL, Easypaisa, NayaPay and JazzCash come linked; HBL, Meezan, MCB, Alfalah, Askari, Allied and about 20 other banks and wallets are spotted for you), bank and wallet SMS, and bank alert emails (UBL to start with; add others in the app), read by your own Sheet script. SadaPay sends no alerts, so it has a quick-add shortcut. Everything is read on the phone; only the payments you keep go to your Sheet. **Settings > Find payments > What was read** shows every alert the app saw, with Delete on each entry, Delete all, and Add as payment for one it couldn't read. Alerts worded in ways the built-in rules don't know are still caught and wait in **To confirm**; what you confirm, fix or mark **Not a payment** there teaches Hisaab that app's wording. Bank alerts from apps you haven't linked, and bank SMS shown by your Messages app, are added for you to confirm too (chat and email apps are never read). The reader reconnects itself, and **Keep payment reading on** keeps it from being stopped. Tap any account in **Settings > Accounts** to edit it: name, balance, linked apps, SMS senders, alert emails and its latest payments.
- **Sync and backup:** transactions sync to your Google Sheet every 3, 6 or 12 hours or only when you tap. A full backup of everything (accounts, categories, budgets, bills, tasks, reminders, goals, settings) goes to a Backup tab after each sync when something changed, or only when you tap, and **Restore everything** brings it back on a new install. **Settings > Start from scratch** empties the app on the phone (after typing DELETE), keeps your settings, and leaves the Sheet as it is.
- **Privacy:** the app's database is encrypted on the phone, Android cloud backup is off, and app lock (fingerprint or screen lock) also hides amounts on the widget.
- **Tasks:** quick to-dos, due dates, times, priorities, repeats, reminders.
- **Reminders:** a notification at the time you pick, with Done and Snooze.
- **Look:** a burgundy and brass theme on warm cream, with a matching dark mode, icon and widget.
- **Extras:** home screen widget.
- **Battery:** one silent keep-on notification for the payment reader (you can turn it off). Exact alarms for reminders, WorkManager for sync.

Setup steps, the Sheet script, the signing key and how to move to a new phone are in [SETUP.md](SETUP.md).

## Code map

All app code is in `app/src/main/java/com/hashir/hisaab/`.

| Package | What it does |
| --- | --- |
| `data/` | Room database encrypted with SQLCipher (`AppDb`, `DbKey`), entities and DAOs, budget and period maths, duplicate detection, the repository the screens use |
| `detect/` | Finding payments: the bank and wallet notification listener, the SMS receiver, the parser that turns an alert into an amount and payee, and the catalogue of known banking apps |
| `sync/` | Google Sheet sync and full backup and restore, run by WorkManager workers |
| `reminders/` | Exact alarms for reminders, re-armed after a reboot, and the app's notifications |
| `ui/` | Jetpack Compose screens: dashboard, transactions, budgets, tasks, settings, recycle bin |
| `widget/` | Home screen widget and the quick-add shortcut |

Unit tests for the money, period, budget, bill, duplicate, payment parsing and backup logic are in `app/src/test/`, and CI runs them with Android lint before every build.

## Builds

GitHub Actions runs the unit tests and Android lint, then builds a signed release APK on every push to `main` and publishes it as the **latest** release. Branches named `build-test/...` get the same checks with a throwaway key and publish nothing. The signing key is made during the build from the `SIGNING_SEED` repository secret, so no key or password is stored in this repo. See "The signing key" in SETUP.md.

Built with Kotlin, Jetpack Compose (Material 3), Room with SQLCipher, and WorkManager. Money is stored in whole paisa (Rs 250.50 is 25050), so totals add up exactly; the Sheet and backups use rupees. The transactions list loads in pages and searches in the database, so a long history stays quick.
