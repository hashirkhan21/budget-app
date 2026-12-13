# Hisaab

A personal Android app for a Redmi Note 13: budget tracker with Google Sheet sync, tasks and to-dos, and reminders.

- **Money:** quick add with a calculator and one-tap repeats, categories with monthly budgets, 80% / 100% alerts and optional rollover, main categories (like Office) over categories, account balances and transfers, recurring bills with a 7-day preview, a dashboard with date filters, 6-month reports and a month-end forecast, savings goals, lent and borrowed money, a monthly summary, search and filters, CSV export, and an inbox of payments found in Easypaisa and NayaPay notifications, bank SMS and UBL emails. Payee categories are learned as you go.
- **Extras:** home screen widget, app lock with fingerprint or screen lock.
- **Tasks:** quick to-dos, due dates, times, priorities, repeats, reminders.
- **Reminders:** a notification at the time you pick, with Done and Snooze.
- **Battery:** no background service. Exact alarms for reminders, WorkManager every few hours for sync.

Setup steps are in [SETUP.md](SETUP.md).

Built with Kotlin, Jetpack Compose (Material 3), Room and WorkManager.
