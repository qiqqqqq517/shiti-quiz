'use strict';

const assert = require('node:assert/strict');
const crypto = require('node:crypto');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const { test } = require('node:test');

const KEY = 'shiti_quiz_state_v28_4_c1';
const GENERATION = 'shiti_quiz_state_generation_v1';
const BUSY = 'shiti_quiz_state_transaction_busy_v1';
const STATE_LOCK = 'shiti_quiz_state_transaction_v1';
const source = fs.readFileSync(path.join(__dirname, '..', 'app.js'), 'utf8');
const plain = value => JSON.parse(JSON.stringify(value));
const code = source.replace(/\ninit\(\);\s*\n\}\)\(\);/, `
showNotice=()=>{}; toast=()=>{}; renderAll=()=>{};
setupEnhancedDataToolsV23=()=>{}; renderExamResult=()=>{}; setBackupPreviewV23=()=>{};
globalThis.api={
  normalizeQuestion,sameAnswerForQuestion,injectQuestionImagesForWebV83,renderStructuredQuestionImagesV83,
  save:saveSilent,
  snapshot(){return JSON.parse(JSON.stringify(state))},
  question(index){return state.banks[0].questions[index]},
  patch(index,values){Object.assign(state.banks[0].questions[index],values)},
  applyBackup(payload,mode='overwrite'){return applyNormalizedBackupV378(normalizeBackupPayloadV23(payload,'backup.json'),mode)},
  restoreLocal(file){backupImportModeV23='overwrite';importBackupJsonFileV23({target:{files:[file],value:'fixture'}})},
  prepareExam(){exam={items:practiceSessionItemsForBanksV8916(state.banks),answers:{'bank#target':['B']},timer:null,submitted:false}},
  commitExam(){return commitExamResultV30({id:'old-exam',mode:'考试',bankId:'bank'})}
};
})();`);
assert.notEqual(code, source, '无法定位当前应用的启动入口。');

function question(id = 'target', extra = {}) {
  return { id, type: 'single', question: '选择甲。', options: [{ key: 'A', text: '甲' }, { key: 'B', text: '乙' }],
    answer: ['A'], analysis: '原解析', ...extra };
}

function fixture(questions = [question()], id = 'bank') {
  return { schemaVersion: 1, banks: [{ id, name: id, groupName: '', questions, createdAt: '2026-01-01T00:00:00Z' }],
    activeBankId: id, wrongBook: {}, favorites: {}, records: [], crossPlatformMeta: { favoriteQuestions: {} },
    settings: { suppressDefaultBank: true } };
}

function environment(initial = fixture(), { store = new Map([[KEY, JSON.stringify(initial)]]), fail = () => false,
  locks = { request: async (_key, _options, task) => task() } } = {}) {
  const elements = new Map();
  const storage = {
    getItem: key => store.has(key) ? store.get(key) : null,
    setItem(key, value) {
      if (fail(key)) throw Object.assign(new Error('Storage quota exceeded'), { name: 'QuotaExceededError' });
      store.set(key, String(value));
    },
    removeItem: key => store.delete(key),
  };
  const context = { console, window: {}, localStorage: storage, sessionStorage: storage,
    document: { querySelector(selector) { if (!elements.has(selector)) elements.set(selector, {}); return elements.get(selector); } },
    navigator: locks ? { locks } : {}, confirm: () => true,
    crypto: crypto.webcrypto, TextDecoder, TextEncoder, Blob, URL, btoa,
    setTimeout: () => 0, clearTimeout: () => {}, clearInterval: () => {} };
  vm.createContext(context);
  vm.runInContext(code, context, { filename: 'app.js' });
  return { api: context.api, store };
}

function queuedLocks() {
  const tails = new Map();
  return { request(name, _options, task) {
    const previous = tails.get(name) || Promise.resolve();
    let release;
    tails.set(name, new Promise(resolve => { release = resolve; }));
    return previous.then(task).finally(release);
  } };
}

function deferred() {
  let resolve;
  return { promise: new Promise(done => { resolve = done; }), resolve: () => resolve() };
}

test('普通保存只持久化当前改动，保留题目对象及富文本元数据', () => {
  const untouched = question('untouched', { question: '第一行\n第二行',
    richContent: { schema: 'shiti-web-rich-v1', fields: { question: { text: '第一行\n第二行' } } },
    nativeMetadata: { revision: 7 } });
  const { api, store } = environment(fixture([question(), untouched]));
  const original = api.question(1), symbol = Symbol('source-metadata'), metadata = new Map([['offset', 10]]);
  original[symbol] = metadata;
  api.patch(0, { analysis: 'NEW_DRAFT' });
  api.save();
  assert.equal(api.question(1), original);
  assert.equal(api.question(1)[symbol], metadata);
  assert.deepEqual(plain(api.question(1)), untouched);
  assert.equal(api.question(0).analysis, 'NEW_DRAFT');
  assert.deepEqual(plain(api.snapshot()), JSON.parse(store.get(KEY)));
  api.save();
  assert.equal(JSON.parse(store.get(KEY)).banks[0].questions[0].analysis, 'NEW_DRAFT');
});

test('并行修改不同题目仍通过三方合并保留两边内容与元数据', () => {
  const initial = fixture([question(), question('other', { richContent: { fields: { analysis: { text: '原解析' } } } })]);
  const { api: first, store } = environment(initial);
  const { api: second } = environment(initial, { store });
  first.patch(0, { analysis: 'FIRST_DRAFT' }); first.save();
  second.patch(1, { analysis: 'SECOND_DRAFT', nativeMetadata: { origin: 'native' } }); second.save();
  const saved = JSON.parse(store.get(KEY));
  assert.deepEqual(saved.banks[0].questions.map(value => value.analysis), ['FIRST_DRAFT', 'SECOND_DRAFT']);
  assert.deepEqual(saved.banks[0].questions[1].richContent, initial.banks[0].questions[1].richContent);
  assert.deepEqual(saved.banks[0].questions[1].nativeMetadata, { origin: 'native' });
  assert.deepEqual(plain(second.snapshot()), saved);
});

test('显式填空和简答题保留 F、x、False 文本答案', () => {
  const { api } = environment();
  for (const [type, answer] of [['BLANK', 'F'], ['BLANK', 'x'], ['SHORT', 'False']]) {
    const actual = api.normalizeQuestion({ type, question: '填入结果____。', answer: [answer] });
    assert.equal(actual.type, type === 'BLANK' ? 'blank' : 'short');
    assert.deepEqual(plain(actual.answer), [answer]);
    assert.deepEqual(plain(actual.options), []);
  }
  const inferred = api.normalizeQuestion({ question: '该命题成立。', answer: ['False'] });
  assert.equal(inferred.type, 'judge');
  assert.deepEqual(plain(inferred.answer), ['B']);
});

test('单空填空判题保留数字和表达式内部标点', () => {
  const { api } = environment();
  for (const [reference, input] of [['1.5', '15'], ['0.01', '001'], ['.5', '5'], ['x,y', 'xy'], ['a:b', 'ab'], ['5!', '5']]) {
    assert.equal(api.sameAnswerForQuestion({ type: 'blank' }, [input], [reference]), false, `${reference} 不等于 ${input}`);
  }
  assert.equal(api.sameAnswerForQuestion({ type: 'blank' }, [' HELLO WORLD '], ['Hello world.']), true);
  assert.equal(api.sameAnswerForQuestion({ type: 'blank' }, ['中文答案'], ['中文答案。']), true);
  assert.equal(api.sameAnswerForQuestion({ type: 'blank' }, [' 1.5 '], ['1.5']), true);
});

test('本地覆盖恢复更新 generation 并拒绝其他标签的旧答卷', async () => {
  const { api: first, store } = environment();
  const { api: second } = environment(undefined, { store });
  first.prepareExam();
  const bytes = Buffer.from(JSON.stringify(fixture([question('new')], 'new-bank')));
  second.restoreLocal({ name: 'backup.json', arrayBuffer: async () => Uint8Array.from(bytes).buffer });
  await new Promise(setImmediate);
  assert.deepEqual(JSON.parse(store.get(KEY)).banks.map(bank => bank.id), ['new-bank']);
  assert.ok(store.get(GENERATION));
  await assert.rejects(() => first.commitExam(), /覆盖|清除/);
  assert.deepEqual(JSON.parse(store.get(KEY)).records, []);
  assert.deepEqual(JSON.parse(store.get(KEY)).wrongBook, {});
});

for (const generation of [null, 'before-restore']) {
  test(`覆盖写入失败回滚 generation=${generation} 且允许原标签继续保存`, async () => {
    let full = false;
    const store = new Map([[KEY, JSON.stringify(fixture())]]);
    if (generation !== null) store.set(GENERATION, generation);
    const { api: original } = environment(undefined, { store });
    const { api: restoring } = environment(undefined, { store, fail: key => full && key === KEY });
    const before = restoring.snapshot(), storedBefore = store.get(KEY);
    full = true;
    await assert.rejects(async () => restoring.applyBackup(fixture([question('new')], 'new-bank')), /未能|失败|空间/);
    assert.equal(store.get(KEY), storedBefore);
    assert.equal(store.get(GENERATION) ?? null, generation);
    assert.equal(store.get(BUSY) ?? null, null);
    assert.deepEqual(restoring.snapshot(), before);
    full = false;
    original.patch(0, { analysis: '原标签仍可保存' }); original.save();
    restoring.save();
    assert.equal(JSON.parse(store.get(KEY)).banks[0].questions[0].analysis, '原标签仍可保存');
  });
}

test('另一标签持有提交锁时覆盖恢复不改变数据或 generation', async () => {
  const { api, store } = environment();
  const before = store.get(KEY);
  store.set(BUSY, 'other-exam-owner');
  await assert.rejects(async () => api.applyBackup(fixture([question('new')], 'new-bank')), /提交|稍后|恢复/);
  assert.equal(store.get(KEY), before);
  assert.equal(store.get(GENERATION) ?? null, null);
  assert.equal(store.get(BUSY), 'other-exam-owner');
  store.delete(BUSY);
  api.save();
});

for (const restoreFirst of [false, true]) {
  test(`覆盖恢复与旧考试共用异步独占锁，${restoreFirst ? '恢复' : '交卷'}先执行`, async () => {
    const locks = queuedLocks(), gate = deferred();
    const blocker = locks.request(STATE_LOCK, { mode: 'exclusive' }, () => gate.promise);
    const { api: exam, store } = environment(undefined, { locks });
    const { api: restoring } = environment(undefined, { store, locks });
    exam.prepareExam();
    const before = store.get(KEY);
    let commit, restore;
    if (restoreFirst) {
      restore = restoring.applyBackup(fixture([question('new')], 'new-bank'));
      commit = exam.commitExam();
    } else {
      commit = exam.commitExam();
      restore = restoring.applyBackup(fixture([question('new')], 'new-bank'));
    }
    const settled = Promise.allSettled([commit, restore]);
    await Promise.resolve();
    const beforeRelease = store.get(KEY), generationBeforeRelease = store.get(GENERATION);
    gate.resolve();
    await blocker;
    const [committed, restored] = await settled;
    assert.equal(beforeRelease, before, '独占锁释放前不得开始覆盖写入');
    assert.equal(generationBeforeRelease, undefined);
    assert.equal(restored.status, 'fulfilled');
    assert.equal(committed.status, restoreFirst ? 'rejected' : 'fulfilled');
    if (restoreFirst) assert.match(committed.reason.message, /覆盖|清除/);
    const saved = JSON.parse(store.get(KEY));
    assert.deepEqual(saved.banks.map(bank => bank.id), ['new-bank']);
    assert.deepEqual(saved.records, [], '覆盖不得合并锁等待期间生成的旧记录');
    assert.deepEqual(saved.wrongBook, {});
    assert.equal(store.get(BUSY) ?? null, null);
  });
}

test('覆盖失败回滚 generation 后，排队的旧考试仍可正常保存', async () => {
  const locks = queuedLocks();
  const { api: exam, store } = environment(undefined, { locks });
  const { api: restoring } = environment(undefined, { store, locks, fail: key => key === KEY });
  exam.prepareExam();
  const restoringTask = restoring.applyBackup(fixture([question('new')], 'new-bank'));
  const examTask = exam.commitExam();
  const [restored, committed] = await Promise.allSettled([restoringTask, examTask]);
  assert.equal(restored.status, 'rejected');
  assert.equal(committed.status, 'fulfilled');
  const saved = JSON.parse(store.get(KEY));
  assert.deepEqual(saved.banks.map(bank => bank.id), ['bank']);
  assert.equal(saved.records.length, 1);
  assert.equal(saved.wrongBook.bank[0].wrongCount, 1);
  assert.equal(store.get(GENERATION) ?? null, null);
  assert.equal(store.get(BUSY) ?? null, null);
});

test('浏览器缺少安全锁时拒绝覆盖，合并恢复不推进 generation 或阻断旧考试', async () => {
  const { api: unsupported, store } = environment(undefined, { locks: null });
  const before = store.get(KEY);
  await assert.rejects(async () => unsupported.applyBackup(fixture([question('new')], 'new-bank')), /不支持|浏览器|安全/);
  assert.equal(store.get(KEY), before);
  assert.equal(store.get(GENERATION) ?? null, null);
  const { api: exam } = environment(undefined, { store });
  exam.prepareExam();
  await unsupported.applyBackup(fixture([question('new')], 'new-bank'), 'merge');
  assert.equal(store.get(GENERATION) ?? null, null);
  await exam.commitExam();
  const saved = JSON.parse(store.get(KEY));
  assert.deepEqual(saved.banks.map(bank => bank.id), ['bank', 'new-bank']);
  assert.equal(saved.records.length, 1);
});

test('图片去重比较完整 URI，相同前缀的不同图片均可显示', () => {
  const { api } = environment();
  const prefix = 'data:image/png;base64,' + 'A'.repeat(100);
  const red = prefix + 'AAAA', green = prefix + 'BBBB';
  assert.equal(red.slice(0, 80), green.slice(0, 80));
  const images = [{ id: 'red', dataUrl: red }, { id: 'green', dataUrl: green }];
  const stem = `题干\n![红图](${red})`;
  const withBoth = api.injectQuestionImagesForWebV83(stem, images);
  assert.equal((withBoth.match(/!\[/g) || []).length, 2);
  assert.ok(withBoth.includes(green));
  const extraHtml = api.renderStructuredQuestionImagesV83(stem, images);
  assert.ok(extraHtml.includes(green));
  assert.ok(!extraHtml.includes(red));
  assert.equal(api.renderStructuredQuestionImagesV83(withBoth, images), '');
});
