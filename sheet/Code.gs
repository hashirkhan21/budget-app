/**
 * Hisaab: Google Sheet script.
 * Runs in your own Google account. It stores the transactions the app sends, and (optionally)
 * reads payment alert emails, such as UBL's, from your Gmail so they show up in the app.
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
    if (String(body.token) !== TOKEN || TOKEN === 'change-this-secret-word') {
      return out({ ok: false, error: 'The secret word does not match the script. Check TOKEN in the script and in the app.' });
    }
    const lock = LockService.getScriptLock();
    lock.waitLock(30000);
    try {
      if (body.action === 'sync') return out(sync(body.transactions || []));
      if (body.action === 'ack') return out(ack(body.ids || []));
      if (body.action === 'restore') return out(restore());
      if (body.action === 'backup') return out(saveBackup(body.rows || [], body.at));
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

function sync(list) {
  const sh = getSheet(TX_SHEET, TX_HEADERS);
  // Sheets made by an older version of this script don't have the newer columns yet.
  if (sh.getMaxColumns() < TX_HEADERS.length) sh.insertColumnsAfter(sh.getMaxColumns(), TX_HEADERS.length - sh.getMaxColumns());
  sh.getRange(1, 1, 1, TX_HEADERS.length).setValues([TX_HEADERS]).setFontWeight('bold');
  const data = sh.getDataRange().getValues();
  const rowOf = {};
  for (let i = 1; i < data.length; i++) rowOf[data[i][0]] = i + 1;

  const toDelete = [];
  const toAppend = [];
  let changed = 0;
  list.forEach(function (t) {
    const row = rowOf[t.id];
    if (t.deleted) {
      if (row) toDelete.push(row);
      return;
    }
    const values = [
      t.id, new Date(Number(t.timestamp)), TYPE_LABEL[t.type] || 'Expense', Number(t.amount),
      t.category || '', t.account || '', t.merchant || '', t.note || '', t.source || '', new Date(Number(t.updatedAt)),
      t.toAccount || '', t.group || '',
    ];
    if (row) sh.getRange(row, 1, 1, values.length).setValues([values]);
    else toAppend.push(values);
    changed++;
  });
  if (toAppend.length) sh.getRange(sh.getLastRow() + 1, 1, toAppend.length, TX_HEADERS.length).setValues(toAppend);
  toDelete.sort(function (a, b) { return b - a; }).forEach(function (r) { sh.deleteRow(r); });
  if (sh.getLastRow() > 2) sh.getRange(2, 1, sh.getLastRow() - 1, TX_HEADERS.length).sort({ column: 2, ascending: false });
  ensureSummary();
  return { ok: true, changed: changed, deleted: toDelete.length, inbox: readInbox() };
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

function saveBackup(rows, at) {
  const ss = SpreadsheetApp.getActiveSpreadsheet();
  let sh = ss.getSheetByName(BACKUP_SHEET);
  if (!sh) sh = ss.insertSheet(BACKUP_SHEET);
  sh.clearContents();
  const saved = new Date(Number(at) || Date.now());
  const values = [['Table', 'Data (saved ' + Utilities.formatDate(saved, Session.getScriptTimeZone(), 'yyyy-MM-dd HH:mm') + ', do not edit)']];
  rows.forEach(function (r) { values.push([String(r[0]), String(r[1])]); });
  values.push(['saved-at', String(saved.getTime())]);
  if (sh.getMaxRows() < values.length) sh.insertRowsAfter(sh.getMaxRows(), values.length - sh.getMaxRows());
  sh.getRange(1, 1, values.length, 2).setNumberFormat('@').setValues(values);
  sh.getRange(1, 1, 1, 2).setFontWeight('bold');
  sh.setFrozenRows(1);
  return { ok: true, saved: rows.length };
}

function readBackup() {
  const sh = SpreadsheetApp.getActiveSpreadsheet().getSheetByName(BACKUP_SHEET);
  if (!sh) return { ok: true, at: 0, rows: [] };
  const data = sh.getDataRange().getValues();
  const rows = [];
  let at = 0;
  for (let i = 1; i < data.length; i++) {
    const table = String(data[i][0]);
    if (!table) continue;
    if (table === 'saved-at') { at = Number(data[i][1]) || 0; continue; }
    rows.push([table, String(data[i][1])]);
  }
  return { ok: true, at: at, rows: rows };
}

// ---------- Emails waiting for the app ----------

function readInbox() {
  const sh = getSheet(INBOX_SHEET, INBOX_HEADERS);
  const data = sh.getDataRange().getValues();
  const list = [];
  for (let i = 1; i < data.length; i++) {
    const r = data[i];
    if (!r[0]) continue;
    list.push({
      id: r[0], timestamp: new Date(r[1]).getTime(), type: r[2] === 'Income' ? 'INCOME' : 'EXPENSE',
      amount: Number(r[3]), account: r[4], merchant: r[5], raw: r[6],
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

/** Runs every hour on Google's servers (not on your phone). Reads new alert emails. */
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
        const text = (m.getSubject() + '\n' + m.getPlainBody()).slice(0, 2000);
        const p = parsePayment(text);
        if (!p) return;
        rows.push([id, m.getDate(), p.isIncome ? 'Income' : 'Expense', p.amount, src.account, p.merchant,
          maskNumbers(text.replace(/\s+/g, ' ').slice(0, 300))]);
      });
    });
  });

  if (rows.length) sh.getRange(sh.getLastRow() + 1, 1, rows.length, INBOX_HEADERS.length).setValues(rows);
  props.setProperty('seen', JSON.stringify(seen.slice(-1500)));
}

// Same reading rules as the app (TxnParser.kt).
const SKIP = /\b(otp|one[- ]?time|verification code|passcode|do not share|never share|log ?in|sign ?in|failed|unsuccessful|declined|insufficient|offer|avail|win|chance|discount|promo|limited time|due date|bill is due|reminder)\b/i;
const AMOUNT = /\b(?:rs|pkr)\.?\s*:?\s*([0-9][0-9,]*(?:\.[0-9]{1,2})?)|([0-9][0-9,]*(?:\.[0-9]{1,2})?)\s*(?:rs|pkr)\b/gi;
const EXPENSE_WORDS = ['sent', 'paid', 'debited', 'debit of', 'transferred', 'transfer of', 'transfer to', 'withdrawn',
  'withdrawal', 'purchase', 'purchased', 'spent', 'payment of', 'payment to', 'made a payment', 'deducted', 'charged',
  'bill paid', 'bill payment', 'mobile load', 'easyload', 'top-up', 'topup', 'top up', 'from your', 'you have paid', 'pos txn', 'atm'];
const INCOME_WORDS = ['received', 'credited', 'credit of', 'deposited', 'deposit of', 'added to your', 'refund', 'refunded',
  'cashback', 'sent you', 'has sent', 'transferred to your', 'sent to your', 'you got', 'incoming', 'salary', 'into your'];

// Safety and help lines banks add to real alerts. Dropped first, unless the line has an amount in it.
const FOOTER = /\b(never (?:share|disclose|ask)|do not (?:share|disclose)|don'?t (?:share|disclose)|will never|beware|fraud|scam|for (?:any )?(?:quer(?:y|ies)|complaints?|help|assistance)|call us|helpline|contact (?:us|cent(?:er|re)))\b/i;
const HAS_AMOUNT = /\b(?:rs|pkr)\.?\s*:?\s*[0-9]|[0-9]\s*(?:rs|pkr)\b/i;

function withoutFooters(raw) {
  return raw.replace(/\b(rs|pkr)\.\s*/gi, '$1 ')
    .split(/(?<=[.!?])\s+|\n+/)
    .filter(function (line) { return !FOOTER.test(line) || HAS_AMOUNT.test(line); })
    .join(' ');
}

function parsePayment(raw) {
  const text = withoutFooters(raw).replace(/\s+/g, ' ');
  if (SKIP.test(text)) return null;
  let amount = null;
  AMOUNT.lastIndex = 0;
  let m;
  while ((m = AMOUNT.exec(text)) !== null) {
    const before = text.slice(Math.max(0, m.index - 22), m.index).toLowerCase();
    if (/bal|limit|available|avl/.test(before)) continue;
    amount = Number((m[1] || m[2]).replace(/,/g, ''));
    break;
  }
  if (!amount || amount <= 0) return null;
  const lower = text.toLowerCase().replace(/credit card/g, 'creditcard').replace(/debit card/g, 'debitcard');
  const e = earliest(lower, EXPENSE_WORDS);
  const i = earliest(lower, INCOME_WORDS);
  if (e === null && i === null) return null;
  const isIncome = e === null ? true : i === null ? false : i <= e;
  return { amount: amount, isIncome: isIncome, merchant: merchant(text, isIncome) };
}

function earliest(text, words) {
  let best = null;
  words.forEach(function (w) {
    const re = new RegExp('(^|[^a-z])' + w.replace(/[.*+?^${}()|[\]\\\/-]/g, '\\$&') + '(?![a-z])');
    const m = re.exec(text);
    if (m) {
      const idx = m.index + m[1].length;
      if (best === null || idx < best) best = idx;
    }
  });
  return best;
}

function merchant(text, isIncome) {
  const re = isIncome ? /\bfrom\s+([A-Za-z0-9][A-Za-z0-9&'\- ]{1,60})/gi : /\b(?:to|at)\s+([A-Za-z0-9][A-Za-z0-9&'\- ]{1,60})/gi;
  const stop = /\s+(?:on|via|from|ref|reference|using|with|at|for|has|have|is|was|successfully|account|a\/c|wallet|transaction|txn|tid|id|dated|date|through|in|of|rs|pkr)\b/i;
  let m;
  while ((m = re.exec(text)) !== null) {
    let name = ' ' + m[1];
    const s = stop.exec(name);
    if (s) name = name.slice(0, s.index);
    name = name.trim();
    const l = name.toLowerCase();
    if (name.length < 2 || l.indexOf('your') === 0 || l === 'you' || l.indexOf('you ') === 0 || l.indexOf('the ') === 0 || /^\d/.test(l)) continue;
    return name.slice(0, 30);
  }
  return '';
}

function maskNumbers(s) {
  return s.replace(/\d[\d -]{8,}\d/g, function (x) { return '**** ' + x.replace(/\D/g, '').slice(-4); });
}

// ---------- Summary tab ----------

/** Spending by main category (such as Office) this month. Added to older Summary tabs too. */
function addGroupSummary(sh) {
  if (sh.getRange('L1').getValue()) return;
  sh.getRange('L1').setValue('This month by main category').setFontWeight('bold');
  sh.getRange('L2').setFormula(
    '=IFERROR(QUERY(Transactions!B2:L, "select L, sum(D) where C = \'Expense\' and L <> \'\' and B >= date \'"&TEXT(EOMONTH(TODAY(),-1)+1,"yyyy-mm-dd")&"\' group by L order by sum(D) desc label L \'Main category\', sum(D) \'Spent\'", 0), "Link categories to a main category in the app")');
}

function ensureSummary() {
  const ss = SpreadsheetApp.getActiveSpreadsheet();
  let sh = ss.getSheetByName('Summary');
  if (sh) { addGroupSummary(sh); return; }
  sh = ss.insertSheet('Summary', 0);
  sh.getRange('A1').setValue('This month by category').setFontWeight('bold');
  sh.getRange('A2').setFormula(
    '=IFERROR(QUERY(Transactions!B2:E, "select E, sum(D) where C = \'Expense\' and B >= date \'"&TEXT(EOMONTH(TODAY(),-1)+1,"yyyy-mm-dd")&"\' group by E order by sum(D) desc label E \'Category\', sum(D) \'Spent\'", 0), "No spending yet this month")');
  sh.getRange('D1').setValue('Month by month').setFontWeight('bold');
  sh.getRange('D2').setFormula(
    '=IFERROR(QUERY(Transactions!B2:D, "select year(B), month(B)+1, sum(D) where C = \'Expense\' group by year(B), month(B)+1 order by year(B) desc, month(B)+1 desc label year(B) \'Year\', month(B)+1 \'Month\', sum(D) \'Spent\'", 0), "")');
  sh.getRange('H1').setValue('Income by month').setFontWeight('bold');
  sh.getRange('H2').setFormula(
    '=IFERROR(QUERY(Transactions!B2:D, "select year(B), month(B)+1, sum(D) where C = \'Income\' group by year(B), month(B)+1 order by year(B) desc, month(B)+1 desc label year(B) \'Year\', month(B)+1 \'Month\', sum(D) \'Received\'", 0), "")');
  addGroupSummary(sh);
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

/** Handy for checking your UBL email format: run it and look at View > Logs. */
function testLatestEmail() {
  emailSources().forEach(function (src) {
    const th = GmailApp.search(src.query, 0, 1)[0];
    if (!th) { Logger.log('No email found for: ' + src.query); return; }
    const m = th.getMessages().pop();
    const text = m.getSubject() + '\n' + m.getPlainBody();
    Logger.log(src.account + ': ' + JSON.stringify(parsePayment(text)));
  });
}
