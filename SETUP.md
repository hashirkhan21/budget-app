# Hisaab setup

## 1. Install the app

1. Download `Hisaab.apk` (from the chat, or from this repository's **Actions** tab > latest run > **Hisaab-apk**).
2. Open it on your Redmi Note 13. If asked, allow your browser or file manager to **install unknown apps**.
3. Open Hisaab and allow notifications.

Updates install over the old version and keep your data, because every build is signed with the same key.

## 2. Keep reminders on time (Xiaomi / HyperOS)

In Hisaab: **Reminders** tab > the Xiaomi card, or **Settings > Keep reminders on time on Xiaomi**. It opens each screen for you:

- **Notifications**: on.
- **Autostart**: on for Hisaab (Security app > Autostart). Without it, reminders don't come back after a restart.
- **Battery saver**: App info > Battery saver > **No restrictions**.
- **Lock in recents**: open recent apps, long-press Hisaab, tap the lock.

## 3. Find payments automatically

None of SadaPay, UBL, Easypaisa or NayaPay offer a way for outside apps to connect to a personal account, so Hisaab reads the alerts they already send you, on the phone:

| Account | How it's picked up |
|---|---|
| Easypaisa, NayaPay | Their app notifications (Settings > Find payments > Turn on) |
| UBL | Its alert emails, read by your Sheet's script in your own Google account |
| Any bank SMS | Optional: Settings > Read bank SMS |
| SadaPay | No alerts, so quick-add: long-press the Hisaab icon > **SadaPay expense** |

**Turning on notification reading.** Settings > Find payments > **Turn on**, then switch on Hisaab. Because the app wasn't installed from the Play Store, Android may grey the switch out. Then: **App info > ⋮ (top right) > Allow restricted settings**, and try again. The same applies to the SMS permission.

Found payments wait in the inbox on the Home screen for a tap to confirm. Turn on **Add found payments without asking** once you trust it.

If a message is missed or read wrong: Settings > **Detection log and message tester** shows everything that was read. Tap **Copy** (long numbers are hidden) and send it over, so the reading rules can be tuned.

## 4. Google Sheet sync

1. Create a new Google Sheet (any name, for example "Hisaab").
2. **Extensions > Apps Script**. Delete what's there and paste all of [`sheet/Code.gs`](sheet/Code.gs).
3. On the `TOKEN` line, replace `change-this-secret-word` with a secret word of your own.
4. Check the UBL line in `EMAIL_SOURCES`. Open one UBL alert email in Gmail and look at the sender's address. If it isn't from `ubl.com.pk`, change the query to match it.
5. Pick **setup** in the function list at the top and press **Run**. Google asks you to allow the script to use your Sheet and read Gmail. Because it's your own script, Google shows "Google hasn't verified this app": choose **Advanced > Go to (your project)**, then **Allow**.
6. **Deploy > New deployment**, type **Web app**, Execute as **Me**, Who has access **Anyone**, then **Deploy**. Copy the **Web app URL**.
7. In Hisaab: **Settings > Google Sheet**. Paste the URL and your secret word, pick how often to sync, and tap **Save and sync now**.

What happens after that:

- Every 3, 6 or 12 hours (your choice), when you're online and the battery isn't low, the app sends new, edited and deleted transactions to the **Transactions** tab.
- Every hour, the script checks Gmail for new UBL alerts and puts them in the **From email** tab. The next sync brings them into the app's inbox.
- The **Summary** tab shows this month by category and month-by-month totals.
- The app is the main copy. Edits made by hand in the Sheet are overwritten when that transaction changes in the app. **Restore from Sheet** brings everything back on a new phone.

"Anyone" access only means the link works without a Google sign-in; without the secret word the script refuses every request.

## Building it yourself

GitHub builds the APK on every push (see `.github/workflows/build.yml`). To build locally, open the folder in Android Studio, or run `./gradlew assembleDebug` with the Android SDK installed.
