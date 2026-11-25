'use strict';

const assert = require('node:assert/strict');
const crypto = require('node:crypto');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const { test } = require('node:test');

const KEY = 'shiti_quiz_state_v28_4_c1';
const source = fs.readFileSync(path.join(__dirname, '..', 'app.js'), 'utf8');
const code = source.replace(/\ninit\(\);\s*\n\}\)\(\);/, `
showNotice=()=>{}; toast=()=>{}; renderAll=()=>{};
setupEnhancedDataToolsV23=()=>{}; renderExamResult=()=>{}; setBackupPreviewV23=()=>{};
renderPracticeQuestion=()=>{};
globalThis.api={
  state,
  startSequentialSession(bankId, count = 4){
    setPracticeBankScopeV8916(bankId);
    const items = practiceBaseItemsV58916('all', 'all', { type: 'bank', value: bankId }).slice(0, count);
    practice = {
      items,
      idx: 0,
      answered: 0,
      correct: 0,
      wrong: 0,
      start: Date.now(),
      details: [],
      answerState: {},
      scopeType: 'BANK',
      scopeName: bankId,
      scopeValue: bankId,
      source: 'all',
      type: 'all',
      order: 'sequence',
      startMode: PRACTICE_START_FROM_V58916,
      startIndex: 0,
      progressKey: practiceProgressKeyV58916({ type: 'bank', value: bankId }, 'all', 'all'),
      baseItemKeys: practiceBaseItemsV58916('all', 'all', { type: 'bank', value: bankId }).map(practiceItemKeyV8916)
    };
    return practice;
  },
  submitAt(index, chosen = ['A'], reveal = false){
    practice.idx = index;
    collectAnswer = () => chosen;
    submitPractice(practice.items[index], reveal);
  },
  fireEvent(name){
    (globalThis.__listeners[name] || []).forEach(fn => fn());
  },
  readStored(){
    return JSON.parse(localStorage.getItem(KEY));
  }
};
})();`);

assert.notEqual(code, source);

function createEnv() {
  const store = new Map();
  const questions = ['q1', 'q2', 'q3', 'q4'].map(id => ({
    id,
    type: 'single',
    question: `Question ${id}`,
    options: [{ key: 'A', text: 'Yes' }, { key: 'B', text: 'No' }],
    answer: ['A']
  }));
  store.set(KEY, JSON.stringify({
    schemaVersion: 1,
    banks: [{ id: 'bank-1', name: 'Bank 1', groupName: '', questions, createdAt: '2026-01-01T00:00:00Z' }],
    activeBankId: 'bank-1',
    wrongBook: {},
    favorites: {},
    records: [],
    crossPlatformMeta: { favoriteQuestions: {} },
    settings: { suppressDefaultBank: true }
  }));
  const listeners = {};
  const elements = new Map();
  const context = {
    console,
    __listeners: listeners,
    window: {
      addEventListener(name, fn) {
        listeners[name] = listeners[name] || [];
        listeners[name].push(fn);
      }
    },
    localStorage: {
      getItem: k => store.has(k) ? store.get(k) : null,
      setItem: (k, v) => store.set(k, String(v)),
      removeItem: k => store.delete(k)
    },
    sessionStorage: {
      getItem: k => store.has(k) ? store.get(k) : null,
      setItem: (k, v) => store.set(k, String(v)),
      removeItem: k => store.delete(k)
    },
    document: {
      body: { classList: { contains: () => false, toggle: () => {}, add: () => {}, remove: () => {} }, dataset: {} },
      querySelector(selector) {
        if (!elements.has(selector)) elements.set(selector, { style: {}, classList: { toggle: () => {}, add: () => {}, remove: () => {} }, dataset: {}, querySelector: () => null });
        return elements.get(selector);
      },
      querySelectorAll() { return []; },
      createElement() { return { style: {}, id: '', textContent: '', appendChild: () => {} }; },
      head: { appendChild: () => {} }
    },
    navigator: { locks: { request: async (_k, _o, fn) => fn() } },
    confirm: () => true,
    crypto: crypto.webcrypto,
    TextDecoder,
    TextEncoder,
    Blob,
    URL,
    btoa,
    setTimeout: () => 0,
    clearTimeout: () => {},
    clearInterval: () => {},
    requestAnimationFrame: () => 0,
    cancelAnimationFrame: () => {}
  };
  vm.createContext(context);
  vm.runInContext(code, context, { filename: 'app.js' });
  return context.api;
}

test('web sequential practice updates and persists progress on each submission and page leave', () => {
  const api = createEnv();
  const session = api.startSequentialSession('bank-1', 4);
  const key = session.progressKey;

  api.submitAt(0, ['A'], false);
  let persisted = api.readStored();
  assert.equal(persisted.settings.practiceProgressV58916[key].nextIndex, 1);

  api.submitAt(1, ['B'], false);
  persisted = api.readStored();
  assert.equal(persisted.settings.practiceProgressV58916[key].nextIndex, 2);

  api.fireEvent('pagehide');
  persisted = api.readStored();
  assert.equal(persisted.settings.practiceProgressV58916[key].nextIndex, 2);
});
