'use strict';

// 运行方式：node --test test/web-session/session.test.cjs
// 可用 PLAYWRIGHT_EXECUTABLE_PATH 指定本机 Chromium 或 Edge。
const assert = require('node:assert/strict');
const { createHash } = require('node:crypto');
const fs = require('node:fs/promises');
const path = require('node:path');
const { before, after, test } = require('node:test');
const { loadPlaywright, startServer, storageKeys } = require('../web-ai-practice/harness.cjs');

const WEBVIEW_ROOT = path.resolve(__dirname, '../../apps/android/app/src/main/assets/web');
const APP_ROOT = process.env.WEB_SESSION_TARGET === 'webview' ? WEBVIEW_ROOT : path.resolve(__dirname, '../../apps/web');
const IS_WEBVIEW = APP_ROOT === WEBVIEW_ROOT;
const { state: stateKey } = storageKeys();
const question = (id, answer) => ({ id, type: 'single', question: `${id} 选择题`, options: ['甲', '乙'], answer });
const fixture = (questions = [question('one', ['A']), question('two', ['B'])], extra = {}) => ({
  schemaVersion: 1, banks: [{ id: 'test', name: '测试题库', questions }], activeBankId: 'test',
  records: [], wrongBook: {}, favorites: {}, settings: {}, ...extra,
});

let browser, server;
before(async () => {
  server = await startServer(APP_ROOT);
  const { chromium } = loadPlaywright();
  browser = await chromium.launch({ executablePath: process.env.PLAYWRIGHT_EXECUTABLE_PATH, headless: true });
});
after(async () => {
  await browser?.close();
  await server?.close();
});

async function session(t, seed = { [stateKey]: JSON.stringify(fixture()) }, mockDav, seedSession = {}) {
  const context = await browser.newContext({ viewport: { width: 1440, height: 980 }, serviceWorkers: 'block' });
  t.after(() => context.close());
  await context.route('**/*', route => {
    const url = route.request().url();
    if (!url.startsWith(server.url)) return route.abort();
    if (url.startsWith(`${server.url}dav/`)) return mockDav ? mockDav(route) : route.abort();
    return route.continue();
  });
  const open = async (initial = {}) => {
    const page = await context.newPage();
    page.setDefaultTimeout(6000);
    page.on('dialog', dialog => dialog.accept());
    if (Object.keys(initial).length || Object.keys(seedSession).length) {
      await page.addInitScript(values => {
        if (localStorage.getItem('qa_initialized')) return;
        for (const [key, value] of Object.entries(values.local)) if (localStorage.getItem(key) === null) localStorage.setItem(key, value);
        for (const [key, value] of Object.entries(values.session)) if (sessionStorage.getItem(key) === null) sessionStorage.setItem(key, value);
        localStorage.setItem('qa_initialized', '1');
      }, { local: initial, session: seedSession });
    }
    await page.goto(server.url);
    return page;
  };
  return { first: await open(seed), open };
}

const nav = (page, view) => page.locator(`.nav[data-view=${view}]`).click();
const readState = page => page.evaluate(key => JSON.parse(localStorage.getItem(key)), stateKey);
const submit = page => page.locator('#exam-submit-focus-bottom').click();
const examOption = (page, number, key) => page.locator(IS_WEBVIEW?`.exam-q[data-exam-index="${number-1}"] .option[data-key=${key}] input`:`#exam-q-${number} .option[data-key=${key}] input`);
const choose = (page, number, key) => examOption(page, number, key).check();
async function waitForCommit(page) {
  const resultSelector = IS_WEBVIEW ? '#records-list .record-item' : '#exam-back-setup';
  await page.waitForFunction(selector => document.querySelector(selector), resultSelector, { timeout: 9000 });
  const storage = await page.evaluate(key => ({ stored: localStorage.getItem(key), generation: localStorage.getItem('shiti_quiz_state_generation_v1') }), stateKey);
  assert(await page.locator(resultSelector).count(), `交卷未完成：${await page.locator('#app-toast').innerText()}；存储状态：${JSON.stringify(storage)}`);
}
async function startExam(page, count = '1', minutes = '0') {
  await nav(page, 'exam');
  await page.locator('#exam-count').fill(count);
  await page.locator('#exam-order').selectOption('sequence');
  await page.locator('#exam-minutes').fill(minutes);
  await page.locator('#exam-pass-score').fill('1');
  await page.locator('#start-exam-btn').click();
}

test('缺参考答案的选择题空白交卷不得分', async t => {
  const { first } = await session(t, { [stateKey]: JSON.stringify(fixture([question('unkeyed', [])])) });
  await startExam(first);
  await submit(first);
  await waitForCommit(first);
  const [record] = (await readState(first)).records;
  assert.equal(record.answered, 0);
  assert.equal(record.correct, 0);
  assert.equal(record.score, 0);
  assert.equal(record.passed, false);
});

test('先后打开的两个标签同时交卷，两份记录均保留', { skip: IS_WEBVIEW }, async t => {
  const { first, open } = await session(t);
  const second = await open();
  await Promise.all([startExam(first), startExam(second, '2')]);
  await Promise.all([choose(first, 1, 'A'), choose(second, 1, 'A')]);
  await choose(second, 2, 'B');
  await Promise.all([submit(first), submit(second)]);
  await Promise.all([waitForCommit(first), waitForCommit(second)]);
  if (IS_WEBVIEW) return;
  await first.reload();
  assert.deepEqual((await readState(first)).records.map(entry => entry.total).sort(), [1, 2]);
});

test('另一标签删除题库后，旧标签的手动保存不会恢复已删除题库', { skip: IS_WEBVIEW }, async t => {
  const { first, open } = await session(t);
  const second = await open();
  await nav(first, 'banks');
  await first.locator('[data-delbank=test]').click();
  const deleted = await readState(first);
  assert(!deleted.banks.some(bank => bank.id === 'test'));
  await second.locator('#save-all-btn').click();
  assert(!(await readState(second)).banks.some(bank => bank.id === 'test'));
});

for (const minutes of ['0', '1']) test(`本地空间不足后${minutes === '0' ? '不限时' : '有时限'}考试可原样重试，错题次数只增加一次`, async t => {
  const { first } = await session(t);
  const pageErrors = [];
  first.on('pageerror', error => pageErrors.push(error.message));
  await startExam(first, '1', minutes);
  await choose(first, 1, 'B');
  await first.evaluate(key => {
    const original = Storage.prototype.setItem;
    window.__quotaTest = { enabled: true, attempts: 0 };
    Storage.prototype.setItem = function (name, value) {
      if (this === localStorage && name === key && window.__quotaTest.enabled) {
        window.__quotaTest.attempts++;
        throw new DOMException('测试存储空间不足', 'QuotaExceededError');
      }
      return original.call(this, name, value);
    };
  }, stateKey);
  await submit(first);
  await first.waitForFunction(() => window.__quotaTest.attempts > 0);
  assert.equal((await readState(first)).records.length, 0);
  assert(await examOption(first, 1, 'B').isChecked());
  assert.deepEqual(pageErrors, [], '存储失败必须在交卷入口内处理');
  if (minutes !== '0') {
    const remaining = await first.locator('#exam-timer').innerText();
    await first.waitForFunction(previous => document.querySelector('#exam-timer').textContent !== previous, remaining, { timeout: 3500 });
  }
  await first.evaluate(() => window.__quotaTest.enabled = false);
  await submit(first);
  await waitForCommit(first);
  const state = await readState(first);
  assert.equal(state.records.length, 1);
  assert.equal(state.wrongBook.test[0].wrongCount, 1);
});

test('普通选项与填空草稿在切题及收藏后保持', { skip: IS_WEBVIEW }, async t => {
  const blank = { id: 'blank', type: 'blank', question: '补全公式 ____', answer: ['答案'] };
  const { first } = await session(t, { [stateKey]: JSON.stringify(fixture([question('one', ['A']), blank])) });
  await nav(first, 'practice');
  await first.locator('#start-practice-btn').click();
  const selected = first.locator('#practice-card .option[data-key=A] input');
  await selected.check();
  await first.locator('#p-favorite').click();
  const stillSelectedAfterFavorite = await selected.isChecked();
  await first.locator('#p-next').click();
  const input = first.locator('#practice-card .text-answer');
  await input.fill(' 草稿内容 ');
  await first.locator('#p-prev').click();
  const stillSelectedAfterJump = await selected.isChecked();
  await first.locator('#p-next').click();
  assert.deepEqual([stillSelectedAfterFavorite, stillSelectedAfterJump, await input.inputValue()], [true, true, ' 草稿内容 ']);
});

test('拾题 AI 与 WebDAV 配置和新格式备份可保存、恢复与清理', { skip: IS_WEBVIEW }, async t => {
  const davConfigKey = 'shiti_webdav_config_local_v378';
  const davPasswordKey = 'shiti_webdav_password_session_v378';
  const aiKey = 'shiti_ai_key_local_v99';
  const body = JSON.stringify({ kind: 'shiti_quiz_web_full_backup', exportType: 'all_data', ...fixture() });
  const hash = createHash('sha256').update(body).digest('hex');
  const name = `shiti-web-backup-20261119-020304-${hash.slice(0, 8)}.json`;
  const aiImport = { provider: 'custom', endpoint: 'https://mock-ai.invalid/v1/chat/completions', model: 'qa', rememberKey: true };
  const { first } = await session(t, {
    [stateKey]: JSON.stringify(fixture(undefined, { settings: { aiImportV99: aiImport } })),
    [davConfigKey]: JSON.stringify({ endpoint: `${server.url}dav`, remoteDir: 'ShiTi/Web', rememberPassword: false }),
    [aiKey]: 'synthetic-current-ai-key',
  }, route => {
    if (route.request().method() === 'PROPFIND') {
      return route.fulfill({ status: 207, contentType: 'application/xml', body: `<d:multistatus xmlns:d="DAV:"><d:response><d:href>/dav/ShiTi/Web/${name}</d:href></d:response></d:multistatus>` });
    }
    if (route.request().url().endsWith('/latest.json')) return route.fulfill({ json: { fileName: name, sha256: hash } });
    if (route.request().url().endsWith(`/${name}`)) return route.fulfill({ body });
    return route.abort();
  }, { [davPasswordKey]: 'synthetic-current-dav-password' });
  await nav(first, 'ai-settings');
  assert.equal(await first.locator('#ai-api-key-v99').inputValue(), 'synthetic-current-ai-key');
  await first.locator('#ai-api-key-v99').fill('synthetic-updated-ai-key');
  await first.locator('#ai-remember-key-v99').check();
  await first.locator('#ai-save-settings-v99').click();
  await nav(first, 'settings');
  assert.deepEqual([
    await first.locator('#webdav-endpoint-v378').inputValue(),
    await first.locator('#webdav-remote-dir-v378').inputValue(),
    await first.locator('#webdav-password-v378').inputValue(),
  ], [`${server.url}dav`, 'ShiTi/Web', 'synthetic-current-dav-password']);
  await first.locator('#webdav-save-v378').click();
  await first.locator('#webdav-refresh-v378').click();
  await first.locator(`[data-webdav-restore-v378="${name}"]`).click({ timeout: 1600 });
  await first.locator('#webdav-restore-modal-v378').waitFor();
  await first.locator('#webdav-restore-cancel-v378').click();
  await first.reload();
  await nav(first, 'ai-settings');
  assert.equal(await first.locator('#ai-api-key-v99').inputValue(), 'synthetic-updated-ai-key');
  await nav(first, 'settings');
  assert.equal(await first.locator('#webdav-remote-dir-v378').inputValue(), 'ShiTi/Web');
  assert.equal(await first.locator('#webdav-password-v378').inputValue(), 'synthetic-current-dav-password');
  await first.locator('#webdav-clear-v378').click();
  await nav(first, 'ai-settings');
  await first.locator('#ai-clear-settings-v99').click();
  await first.reload();
  const currentCredentialsCleared = await first.evaluate(keys => keys.every(key => localStorage.getItem(key) === null), [aiKey, davConfigKey]);
  const currentSessionPasswordCleared = await first.evaluate(key => sessionStorage.getItem(key) === null, davPasswordKey);
  assert(currentCredentialsCleared && currentSessionPasswordCleared);

  const appSource = await fs.readFile(path.resolve(__dirname, '../../apps/web/app.js'), 'utf8');
  assert.doesNotMatch(appSource, /shiroha/i, 'Web storage, WebDAV and metadata must stay within the new namespace.');
  assert.match(appSource, /WEBDAV_BACKUP_FILE_RE_V378=\/\^shiti-web-backup-/);
  assert.match(appSource, /fileName=`shiti-web-backup-/);
  assert.match(appSource, /kind:includeAll\?'shiti_quiz_web_full_backup'/);
  assert.match(appSource, /remoteDir:'ShiTi\/Web'/);
  assert.match(appSource, /function clearStoredState\(\)\{advanceStateGeneration\(\);localStorage\.removeItem\(KEY\);/);
});
