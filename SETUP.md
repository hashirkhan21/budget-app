# Hisaab setup

## 1. Install the app

1. Download `Hisaab.apk` (from the chat, or from this repository's **Actions** tab > latest run > **Hisaab-apk**).
2. Open it on your phone. If asked, allow your browser or file manager to **install unknown apps**.
3. Open Hisaab and allow notifications.

Updates install over the old version and keep your data, because every build is signed with your own key (see "The signing key" below). Coming from a build made before December 14, 2026? Follow "Moving to a new key" at the end once.

## 2. Keep Hisaab working (battery settings)

Phones put apps they think are idle to sleep, and then reminders come late and banking notifications aren't read. In Hisaab: **Settings > Keep Hisaab working** shows the steps for your phone and opens each screen for you. The **Reminders** tab shows a card until the battery step is done.

**Samsung (One UI, such as the S25 FE):**
- **Notifications**: on.
- **Battery**: App info > Battery > **Unrestricted**.
- **Never sleeping apps**: Settings > Battery > Background usage limits > **Never sleeping apps** > + > Hisaab. Make sure it isn't in Sleeping apps or Deep sleeping apps.
- **Keep open**: in recent apps, tap the Hisaab icon on its card > **Keep open**.

**Xiaomi, Redmi and Poco (HyperOS / MIUI):**
- **Notifications**: on.
- **Autostart**: on for Hisaab (Security app > Autostart). Without it, reminders don't come back after a restart.
- **Battery saver**: App info > Battery saver > **No restrictions**.
- **Lock in recents**: open recent apps, long-press Hisaab, tap the lock.

**Other phones:** App info > Battery > **Unrestricted** (or "Don't optimise"), and allow any Autostart or Background activity setting.

## 3. Find payments automatically

None of SadaPay, UBL, Easypaisa, NayaPay or JazzCash offer a way for outside apps to connect to a personal account, so Hisaab reads the alerts they already send you, on the phone:

| Account | How it's picked up |
|---|---|
| Easypaisa, NayaPay, JazzCash | Their app notifications (Settings > Find payments > Turn on) |
| UBL | Its app notifications and SMS on the phone, and its alert emails, read by your Sheet's script in your own Google account |
| Any bank SMS | Optional: Settings > Read bank SMS |
| SadaPay | No alerts, so quick-add: long-press the Hisaab icon > **SadaPay expense**, or the widget's second + button (change the account in Settings > Quick-add account) |

**Turning on notification reading.** Settings > Find payments > **Turn on**, then switch on Hisaab. Because the app wasn't installed from the Play Store, Android may grey the switch out. Then: **App info > ⋮ (top right) > Allow restricted settings**, and try again. The same applies to the SMS permission.

**If payments stop being picked up** (most often right after installing a new version): open Settings > Find payments. If the top card is red and says Android isn't sending notifications to Hisaab, tap **Reconnect**. If it stays red, switch Hisaab off and on again under Notification access, and turn on Autostart for Hisaab. The "Last read from each app" list shows when each app last sent something Hisaab could read. SadaPay may not show any notification for money you send from inside its app; add those with the widget's + SadaPay button.

**Adding another bank or wallet** (HBL, Meezan, Askari or any other): Settings > **Banking apps**. Banks and wallets it recognises on your phone are listed with a **Link** button; for any other app, search for it by name. Pick which account its payments go to, or type a new account name. **Change** and **Remove** are next to each linked app. No code change or update is needed. For a bank that sends email alerts instead, add it under **Email alerts** on the same screen. Bank SMS go to an account whose name appears in the sender or message, so an account named HBL gets HBL's SMS.

JazzCash is added for you as an account, linked to the JazzCash app. If you restore an older backup, it's added again afterwards.

Found payments wait in the inbox on the Home screen for a tap to confirm. Turn on **Add found payments without asking** once you trust it.

If a message is missed or read wrong: Settings > **Detection log and message tester** shows everything that was read. Tap **Copy** (long numbers are hidden) and send it over, so the reading rules can be tuned.

## 4. Google Sheet sync

1. Create a new Google Sheet (any name, for example "Hisaab").
2. **Extensions > Apps Script**. Delete what's there and paste all of [`sheet/Code.gs`](sheet/Code.gs).
3. On the `TOKEN` line, replace `change-this-secret-word` with a secret word of your own.
4. Leave `EMAIL_SOURCES` as it is. Which banks' emails are read is set in the app (step 7 and below).
5. Pick **setup** in the function list at the top and press **Run**. Google asks you to allow the script to use your Sheet and read Gmail. Because it's your own script, Google shows "Google hasn't verified this app": choose **Advanced > Go to (your project)**, then **Allow**.
6. **Deploy > New deployment**, type **Web app**, Execute as **Me**, Who has access **Anyone**, then **Deploy**. Copy the **Web app URL**.
7. In Hisaab: **Settings > Google Sheet**. Paste the URL and your secret word, pick how often to sync, and tap **Save and sync now**.

What happens after that:

- Every 3, 6 or 12 hours, or only when you tap **Save and sync now** (your choice), the app sends new, edited and deleted transactions to the **Transactions** tab.
- Every hour, the script checks Gmail for new bank alert emails and puts them in the **From email** tab. The next sync brings them into the app's inbox.
- **Which banks' emails are read** is set in the app: Settings > **Banking apps** > **Email alerts**. UBL (`ubl.com.pk`) is there to start with. To add a bank, open one of its alert emails, copy who it's from (the whole address or just the part after @), pick the account, and tap **Add email alerts**. The next sync sends the list to your script, so you never edit the script for this. The screen says whether your Sheet has the list.
- The **Summary** tab shows this month by category and month-by-month totals.
- After each sync when something changed, or only when you tap **Back up now** (your choice), the app copies everything to a **Backup** tab: categories and main categories, budgets, accounts and starting balances, monthly bills, tasks, reminders, goals, lent and borrowed money, learned payee categories, the Recycle bin and settings. Notification and SMS text is never sent. Don't edit this tab by hand.
- The app is the main copy. Edits made by hand in the Sheet are overwritten when that transaction changes in the app.
- **New phone or reinstalled:** Settings > Google Sheet, enter the link and secret word, then **Restore everything**. It shows when the backup was saved and what's in it before replacing anything. Afterwards, turn on notification access again in Settings > Find payments (Android removes it on uninstall).

**Already set the script up before?** Paste the new `sheet/Code.gs` over the old one (keep your own `TOKEN` and `EMAIL_SOURCES` lines), then **Deploy > Manage deployments > Edit (pencil) > Version: New version > Deploy**. The URL stays the same. This adds the **To account** and **Main category** columns, a "by main category" table on the Summary tab, the **Backup** tab, and lets the app set which banks' emails are read. Your old `EMAIL_SOURCES` line is used until the app sends its list. Until you update it, Settings > Google Sheet says the script needs updating when it tries to back up.

**From build 3:** the script no longer works out amounts from bank emails itself. It passes the email text to the app, which reads it with the same rules it uses for notifications and SMS, so a fix to the app fixes both. The Summary tab's "this month" tables now follow the budget-month start day set in the app. The old script keeps working with build 3, but update it the same way (paste, then Edit > New version) to get both changes.

**December 14 update (safer backups):** Back up now first writes to a new **Backup (saving)** tab and only swaps it in once every row is there, keeping the one before it as **Backup (previous)**. A backup that stops part way can no longer leave the Sheet with half a backup. Restore uses Backup (previous) if the newest one is incomplete. The old script still works, but update it the same way (paste, keep your `TOKEN` line, then Edit > New version) to get this.

**Later December 14 update (one script for all of it):** the newest script also writes a sync in one go instead of row by row (so a big rename no longer times out), keeps payee and note text as plain text (a payee that starts with = or a phone number starting with 0 is no longer turned into a formula or a number), records which phone saved each backup so one phone can't quietly replace another's newer backup, refuses an empty backup, and stops answering for 15 minutes after 20 wrong secret words. Paste it the same way: keep your `TOKEN` line, then Deploy > Manage deployments > pencil > Version: New version > Deploy.

"Anyone" access only means the link works without a Google sign-in; without the secret word the script refuses every request.

## 5. Getting the most out of it

- **Balances:** Settings > Accounts and balances. Tap an account and type what's in it now. From then on its balance follows what you add. The pencil renames an account on all its payments, bills and its linked banking app.
- **Transfers:** when you move money between your own accounts (say UBL to SadaPay), pick **Transfer** when adding. It changes both balances and isn't counted as spending.
- **Main categories:** Settings > Categories and budgets > **New main category**, for example Office. Tick the categories that belong under it (make separate ones like "Office travel" and "Office food" so they don't mix with personal travel and food). The **Dashboard** then shows Office as one line you can open.
- **Dashboard:** Home > Dashboard. Pick This month, Last month, 3 or 6 months, This year, All time or your own dates, and filter by account.
- **Calculator:** type sums like `450+120` or `1200÷3` in the amount box.
- **Widget:** long-press your home screen > Widgets > Hisaab.
- **App lock:** Settings > Privacy > Lock the app (uses your phone's fingerprint, face or screen lock). While it's on, the widget hides amounts.

## Building it yourself

GitHub builds the APK on every push to `main` (see `.github/workflows/build.yml`). To build locally, open the folder in Android Studio, or run `./gradlew assembleDebug` with the Android SDK installed.

### The signing key

Android only lets an update install over Hisaab if it's signed with the same key. That key is made during each build from one secret phrase, the **SIGNING_SEED** repository secret, by `scripts/make_keystore.py`. The same phrase always makes the same key, so no key file is stored anywhere and nothing secret is in this repo.

- **Keep a copy of the phrase** somewhere safe, such as your password manager. It's your backup of the key.
- To set or change it: on GitHub, open the repo > **Settings > Secrets and variables > Actions > New repository secret**. Name it `SIGNING_SEED` and paste the phrase. Use at least 6 random words or 30 random characters.
- A build on `main` stops with an error if the secret is missing, so an APK with the wrong key is never published.
- Changing the phrase changes the key. Like the move from the old public key, that means: back up, uninstall, install, restore.

### Moving to a new key (done once, December 2026)

1. In the app on the old key: Settings > Google Sheet > **Back up now**, and check the Backup tab in your Sheet has rows.
2. Uninstall Hisaab. This deletes the app's data from the phone; your Sheet keeps the backup.
3. Install the new APK.
4. Settings > Google Sheet: paste your web app link and secret word, tap **Save**, then **Restore everything**.
5. Settings > Find payments: turn notification access on again, and SMS reading if you used it. Android removes these on uninstall.
6. Settings > Privacy: turn app lock on again if you used it.
