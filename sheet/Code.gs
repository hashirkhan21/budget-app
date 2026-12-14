/**
 * Hisaab: Google Sheet script.
 * Runs in your own Google account. It stores the transactions the app sends, and (optionally)
 * passes payment alert emails, such as UBL's, from your Gmail to the app, which reads them.
 *
 * Setup is in SETUP.md. The short version:
 *   1. Change TOKEN below to a secret word of your own.
 *   2. Run the "setup" function once and allow access.
 *   3. Deploy > New deployment > Web app, Execute as: Me, Who has access: Anyone.
 */

// ====== Your settings ======

/** The same secret word goes in the app (Settings > Google Sheet). Anyone without it is refused. */
const TOKEN = 'change-this-secret-word';

/**
 * Gmail searches for payment alert emails. You don't need to edit these any more: once the app
 * sends its list (Settings > Banking apps > Email alerts), the app's list is used instead.
 */
const EMAIL_SOURCES = [
  { account: 'UBL', query: 'from:ubl.com.pk newer_than:3d' },
  // { account: 'JazzCash', query: 'from:jazzcash.com.pk newer_than:3d' },
  // { account: 'SadaPay', query: 'from:sadapay.pk newer_than:3d' },
];

// ====== Nothing below needs changing ======

const TX_SHEET = 'Transactions';
const INBOX_SHEET = 'From email';
const TX_HEADERS = ['id', 'Date', 'Type', 'Amount', 'Category', 'Account', 'Name', 'Note', 'Source', 'Updated', 'To account', 'Main category'];
const TYPE_LABEL = { INCOME: 'Income', EXPENSE: 'Expense', TRANSFER: 'Transfer' };
const TYPE_CODE = { Income: 'INCOME', Expense: 'EXPENSE', Transfer: 'TRANSFER' };
const INBOX_HEADERS = ['id', 'Date', 'Type', 'Amount', 'Account', 'Name', 'Email text'];

function doGet() {
  return out({ ok: true, message: 'The Hisaab Sheet script is running.' });
}

function doPost(e) {
  try {
    const body = JSON.parse(e.postData.contents);
    // Guessing the secret word: after 20 wrong tries in 15 minutes, every request waits out the 15 minutes.
    const cache = CacheService.getScriptCache();
    const misses = Number(cache.get('wrongWord') || 0);
    if (misses >= 20) {
      return out({ ok: false, error: 'Too many wrong secret words were tried. Wait 15 minutes, then try again.' });
    }
    if (String(body.token) !== TOKEN || TOKEN === 'change-this-secret-word') {
      cache.put('wrongWord', String(misses + 1), 900);
      return out({ ok: false, error: 'The secret word does not match the script. Check TOKEN in the script and in the app.' });
    }
    const lock = LockService.getScriptLock();
    lock.waitLock(30000);
    try {
      if (body.action === 'sync') return out(sync(body.transactions || [], body.startDay));
      if (body.action === 'ack') return out(ack(body.ids || []));
      if (body.action === 'restore') return out(restore());
      if (body.action === 'backup') return out(saveBackup(body.rows || [], body.at, body.device));
      if (body.action === 'backupInfo') return out(backupInfo());
      if (body.action === 'readBackup') return out(readBackup());
      if (body.action === 'emailSources') return out(saveEmailSources(body.sources || []));
      return out({ ok: false, error: 'Unknown action' });
    } finally {
      lock.releaseLock();
    }
  } catch (err) {
    return out({ ok: false, error: String(err) });
  }
}

function out(o) {
  return ContentService.createTextOutput(JSON.stringify(o)).setMimeType(ContentService.MimeType.JSON);
}

function getSheet(name, headers) {
  const ss = SpreadsheetApp.getActiveSpreadsheet();
  let sh = ss.getSheetByName(name);
  if (!sh) {
    sh = ss.insertSheet(name);
    sh.getRange(1, 1, 1, headers.length).setValues([headers]).setFontWeight('bold');
    sh.setFrozenRows(1);
    sh.hideColumns(1);
    sh.getRange('B:B').setNumberFormat('yyyy-mm-dd hh:mm');
  }
  return sh;
}

// ---------- Sync from the app ----------

function sync(list, startDay) {
  const sh = getSheet(TX_SHEET, TX_HEADERS);
  // Sheets made by an older version of this script don't have the newer columns yet.
  if (sh.getMaxColumns() < TX_HEADERS.length) sh.insertColumnsAfter(sh.getMaxColumns(), TX_HEADERS.length - sh.getMaxColumns());
  sh.getRange(1, 1, 1, TX_HEADERS.length).setValues([TX_HEADERS]).setFontWeight('bold');
  const data = sh.getDataRange().getValues();
  const rowOf = {};
  for (let i = 1; i < data.length; i++) rowOf[data[i][0]] = i + 1;

  // Every change is made in memory and written back in one go, so a big edit (renaming an account
  // changes every payment) takes seconds instead of timing out row by row.
  const rows = data.slice(1);
  const remove = {};
  let changed = 0;
  let deleted = 0;
  list.forEach(function (t) {
    const row = rowOf[t.id];
    if (t.deleted) {
      if (row) { remove[row - 2] = true; deleted++; }
      return;
    }
    const values = [
      t.id, new Date(Number(t.timestamp)), TYPE_LABEL[t.type] || 'Expense', Number(t.amount),
      asText(t.category), asText(t.account), asText(t.merchant), asText(t.note), asText(t.source), new Date(Number(t.updatedAt)),
      asText(t.toAccount), asText(t.group),
    ];
    if (row) rows[row - 2] = values;
    else { rows.push(values); rowOf[t.id] = rows.length + 1; }
    changed++;
  });
  const kept = rows.filter(function (r, i) { return !remove[i] && r[0]; }).map(function (r) {
    while (r.length < TX_HEADERS.length) r.push('');
    // Text read back from the Sheet loses its protecting apostrophe, so it gets it again here.
    [4, 5, 6, 7, 8, 10, 11].forEach(function (c) { if (typeof r[c] === 'string') r[c] = asText(r[c]); });
    return r.slice(0, TX_HEADERS.length);
  });
  kept.sort(function (x, y) { return new Date(y[1]).getTime() - new Date(x[1]).getTime(); });
  // New values first, then clear only the rows left over below them, so nothing is blank in between.
  if (kept.length) sh.getRange(2, 1, kept.length, TX_HEADERS.length).setValues(kept);
  const oldRows = data.length - 1;
  if (oldRows > kept.length) sh.getRange(kept.length + 2, 1, oldRows - kept.length, TX_HEADERS.length).clearContent();
  ensureSummary(startDay);
  return { ok: true, changed: changed, deleted: deleted, inbox: readInbox() };
}

/**
 * Text from notifications and SMS is stored as text: one starting with = + - or @ would otherwise run as
 * a formula, and one like 0300 1234567 would turn into a number.
 */
function asText(v) {
  const s = String(v == null ? '' : v);
  if (/^[=+\-@]/.test(s) || /^[0-9][0-9.,\s]*$/.test(s)) return "'" + s;
  return s;
}

function restore() {
  const sh = getSheet(TX_SHEET, TX_HEADERS);
  const data = sh.getDataRange().getValues();
  const list = [];
  for (let i = 1; i < data.length; i++) {
    const r = data[i];
    if (!r[0]) continue;
    list.push({
      id: r[0], timestamp: new Date(r[1]).getTime(), type: TYPE_CODE[r[2]] || 'EXPENSE',
      amount: Number(r[3]), category: r[4], account: r[5], merchant: r[6], note: r[7], source: r[8] || 'MANUAL',
      toAccount: r[10] || '',
    });
  }
  return { ok: true, transactions: list };
}

// ---------- Full backup ----------
// The app sends everything (categories, budgets, accounts, bills, tasks, reminders, goals, lent and
// borrowed money, payee rules, settings and payments) once a day and when you tap Back up now.
// Each row is one record. Please don't edit this tab by hand.

const BACKUP_SHEET = 'Backup';
/** The backup before the last one, kept in case the newest one is ever wrong. */
const BACKUP_PREVIOUS = 'Backup (previous)';
/** Where a new backup is written first. It only becomes "Backup" once every row is in. */
const BACKUP_SAVING = 'Backup (saving)';

function saveBackup(rows, at, device) {
  // The app always sends at least its settings, so an empty backup is a mistake and never replaces a real one.
  if (!rows || !rows.length) return { ok: false, error: 'An empty backup was not saved.' };
  // doPost already holds the script lock, so two saves can't run at once.
  {
    const ss = SpreadsheetApp.getActiveSpreadsheet();
    // A half-written copy from a run that stopped part way is thrown away, never used.
    const stale = ss.getSheetByName(BACKUP_SAVING);
    if (stale) ss.deleteSheet(stale);
    const sh = ss.insertSheet(BACKUP_SAVING);
    const saved = new Date(Number(at) || Date.now());
    const values = [['Table', 'Data (saved ' + Utilities.formatDate(saved, Session.getScriptTimeZone(), 'yyyy-MM-dd HH:mm') + ', do not edit)']];
    rows.forEach(function (r) { values.push([String(r[0]), String(r[1])]); });
    values.push(['device', String(device || '')]);
    values.push(['saved-at', String(saved.getTime())]);
    if (sh.getMaxRows() < values.length) sh.insertRowsAfter(sh.getMaxRows(), values.length - sh.getMaxRows());
    sh.getRange(1, 1, values.length, 2).setNumberFormat('@').setValues(values);
    sh.getRange(1, 1, 1, 2).setFontWeight('bold');
    sh.setFrozenRows(1);
    SpreadsheetApp.flush();
    // Only now, with the new copy complete, does the old one step aside.
    const old = ss.getSheetByName(BACKUP_SHEET);
    if (old) {
      const prev = ss.getSheetByName(BACKUP_PREVIOUS);
      if (prev) ss.deleteSheet(prev);
      old.setName(BACKUP_PREVIOUS);
    }
    sh.setName(BACKUP_SHEET);
    return { ok: true, saved: rows.length };
  }
}

/** Reads a backup tab. Returns null when the tab is missing or wasn't written to the end. */
function readBackupTab(name) {
  const sh = SpreadsheetApp.getActiveSpreadsheet().getSheetByName(name);
  if (!sh) return null;
  const data = sh.getDataRange().getValues();
  const rows = [];
  let at = 0;
  let device = '';
  for (let i = 1; i < data.length; i++) {
    const table = String(data[i][0]);
    if (!table) continue;
    if (table === 'saved-at') { at = Number(data[i][1]) || 0; continue; }
    if (table === 'device') { device = String(data[i][1]); continue; }
    rows.push([table, String(data[i][1])]);
  }
  if (!at) return null;
  return { ok: true, at: at, device: device, rows: rows };
}

/** When the backup was saved and by which phone, without sending the whole backup. */
function backupInfo() {
  const sh = SpreadsheetApp.getActiveSpreadsheet().getSheetByName(BACKUP_SHEET);
  if (!sh || sh.getLastRow() < 3) return { ok: true, at: 0, device: '' };
  const last = sh.getRange(sh.getLastRow() - 1, 1, 2, 2).getValues();
  const info = { ok: true, at: 0, device: '' };
  last.forEach(function (r) {
    if (String(r[0]) === 'saved-at') info.at = Number(r[1]) || 0;
    if (String(r[0]) === 'device') info.device = String(r[1]);
  });
  return info;
}

function readBackup() {
  return readBackupTab(BACKUP_SHEET) || readBackupTab(BACKUP_PREVIOUS) || { ok: true, at: 0, rows: [] };
}

// ---------- Emails waiting for the app ----------

function readInbox() {
  const sh = getSheet(INBOX_SHEET, INBOX_HEADERS);
  const data = sh.getDataRange().getValues();
  const list = [];
  for (let i = 1; i < data.length; i++) {
    const r = data[i];
    if (!r[0]) continue;
    // Rows from an older version of this script also have Type, Amount and Name.
    list.push({
      id: r[0], timestamp: new Date(r[1]).getTime(), type: r[2] === 'Income' ? 'INCOME' : 'EXPENSE',
      amount: Number(r[3]) || 0, account: r[4], merchant: r[5], raw: String(r[6] || ''),
    });
  }
  return list;
}

/** The app confirms what it received, so those rows leave the "From email" tab. */
function ack(ids) {
  const sh = getSheet(INBOX_SHEET, INBOX_HEADERS);
  const data = sh.getDataRange().getValues();
  const wanted = {};
  ids.forEach(function (id) { wanted[id] = true; });
  for (let i = data.length - 1; i >= 1; i--) {
    if (wanted[data[i][0]]) sh.deleteRow(i + 1);
  }
  return { ok: true };
}

/**
 * The banks whose emails are read: the list sent from the app, or EMAIL_SOURCES above until it has sent one.
 * Only plain addresses and domains are accepted, so the list can't be used to search anything else in Gmail.
 */
function emailSources() {
  const saved = PropertiesService.getScriptProperties().getProperty('emailSources');
  if (saved === null) return EMAIL_SOURCES;
  return JSON.parse(saved).map(function (s) {
    return { account: s.account, query: 'from:' + s.sender + ' newer_than:3d' };
  });
}

const SENDER_OK = /^[A-Za-z0-9._+-]+(@[A-Za-z0-9.-]+)?$/;

function saveEmailSources(list) {
  const clean = [];
  list.forEach(function (s) {
    const sender = String(s.sender || '').trim().replace(/^@/, '');
    const account = String(s.account || '').trim().slice(0, 40);
    if (sender.length >= 3 && sender.length <= 80 && SENDER_OK.test(sender) && account) clean.push({ sender: sender, account: account });
  });
  PropertiesService.getScriptProperties().setProperty('emailSources', JSON.stringify(clean));
  const running = ScriptApp.getProjectTriggers().some(function (t) { return t.getHandlerFunction() === 'scanEmails'; });
  if (clean.length && !running) ScriptApp.newTrigger('scanEmails').timeBased().everyHours(1).create();
  return { ok: true, count: clean.length };
}

/**
 * Runs every hour on Google's servers (not on your phone). Copies new alert emails from your banks
 * to the "From email" tab. The app reads them with the same rules it uses for notifications and SMS,
 * and skips anything that isn't a payment.
 */
function scanEmails() {
  const props = PropertiesService.getScriptProperties();
  const seen = JSON.parse(props.getProperty('seen') || '[]');
  const seenSet = {};
  seen.forEach(function (id) { seenSet[id] = true; });
  const sh = getSheet(INBOX_SHEET, INBOX_HEADERS);
  const rows = [];

  emailSources().forEach(function (src) {
    const threads = GmailApp.search(src.query, 0, 30);
    threads.forEach(function (th) {
      th.getMessages().forEach(function (m) {
        const id = 'email-' + m.getId();
        if (seenSet[id]) return;
        seenSet[id] = true;
        seen.push(id);
        const text = (m.getSubject() + '\n' + m.getPlainBody()).slice(0, 3000);
        // Type, Amount and Name stay empty: the app fills them in when it reads the text.
        rows.push([id, m.getDate(), '', '', src.account, '', maskNumbers(text.replace(/[ \t]+/g, ' ').slice(0, 1500))]);
      });
    });
  });

  if (rows.length) sh.getRange(sh.getLastRow() + 1, 1, rows.length, INBOX_HEADERS.length).setValues(rows);
  props.setProperty('seen', JSON.stringify(seen.slice(-1500)));
}

function maskNumbers(s) {
  return s.replace(/\d[\d -]{8,}\d/g, function (x) { return '**** ' + x.replace(/\D/g, '').slice(-4); });
}

// ---------- Summary tab ----------

/** The day your budget month starts, as set in the app. The Summary's "this month" uses it. */
function startDayFormula(day) {
  const d = Math.min(28, Math.max(1, Number(day) || 1));
  return 'DATE(YEAR(TODAY()),MONTH(TODAY())-IF(DAY(TODAY())<' + d + ',1,0),' + d + ')';
}

function startLabel(day) {
  const d = Math.min(28, Math.max(1, Number(day) || 1));
  return d === 1 ? 'This month' : 'This budget month (from day ' + d + ')';
}

/** The parts of the Summary tab that follow your budget month. Rewritten when the start day changes. */
function writePeriodSummary(sh, day) {
  const from = 'TEXT(' + startDayFormula(day) + ',"yyyy-mm-dd")';
  sh.getRange('A1').setValue(startLabel(day) + ' by category').setFontWeight('bold');
  sh.getRange('A2').setFormula(
    '=IFERROR(QUERY(Transactions!B2:E, "select E, sum(D) where C = \'Expense\' and B >= date \'"&' + from + '&"\' group by E order by sum(D) desc label E \'Category\', sum(D) \'Spent\'", 0), "No spending yet")');
  sh.getRange('L1').setValue(startLabel(day) + ' by main category').setFontWeight('bold');
  sh.getRange('L2').setFormula(
    '=IFERROR(QUERY(Transactions!B2:L, "select L, sum(D) where C = \'Expense\' and L <> \'\' and B >= date \'"&' + from + '&"\' group by L order by sum(D) desc label L \'Main category\', sum(D) \'Spent\'", 0), "Link categories to a main category in the app")');
}

function ensureSummary(startDay) {
  const props = PropertiesService.getScriptProperties();
  const day = startDay ? String(Math.min(28, Math.max(1, Number(startDay) || 1))) : (props.getProperty('startDay') || '1');
  const ss = SpreadsheetApp.getActiveSpreadsheet();
  let sh = ss.getSheetByName('Summary');
  if (!sh) {
    sh = ss.insertSheet('Summary', 0);
    sh.getRange('D1').setValue('Month by month').setFontWeight('bold');
    sh.getRange('D2').setFormula(
      '=IFERROR(QUERY(Transactions!B2:D, "select year(B), month(B)+1, sum(D) where C = \'Expense\' group by year(B), month(B)+1 order by year(B) desc, month(B)+1 desc label year(B) \'Year\', month(B)+1 \'Month\', sum(D) \'Spent\'", 0), "")');
    sh.getRange('H1').setValue('Income by month').setFontWeight('bold');
    sh.getRange('H2').setFormula(
      '=IFERROR(QUERY(Transactions!B2:D, "select year(B), month(B)+1, sum(D) where C = \'Income\' group by year(B), month(B)+1 order by year(B) desc, month(B)+1 desc label year(B) \'Year\', month(B)+1 \'Month\', sum(D) \'Received\'", 0), "")');
    props.deleteProperty('summaryDay');
  }
  if (props.getProperty('summaryDay') !== day) {
    writePeriodSummary(sh, day);
    props.setProperty('summaryDay', day);
    props.setProperty('startDay', day);
  }
}

// ---------- One-time setup ----------

/** Run this once from the editor. It makes the tabs, starts the hourly email check and asks for access. */
function setup() {
  getSheet(TX_SHEET, TX_HEADERS);
  getSheet(INBOX_SHEET, INBOX_HEADERS);
  ensureSummary();
  ScriptApp.getProjectTriggers().forEach(function (t) {
    if (t.getHandlerFunction() === 'scanEmails') ScriptApp.deleteTrigger(t);
  });
  if (emailSources().length) {
    ScriptApp.newTrigger('scanEmails').timeBased().everyHours(1).create();
    scanEmails();
  }
}

/** Handy for checking that your bank's emails are found: run it and look at View > Logs. */
function testLatestEmail() {
  emailSources().forEach(function (src) {
    const th = GmailApp.search(src.query, 0, 1)[0];
    if (!th) { Logger.log('No email found for: ' + src.query); return; }
    const m = th.getMessages().pop();
    Logger.log(src.account + ': found "' + m.getSubject() + '" from ' + m.getDate() + '. The app reads it on the next sync.');
  });
}
