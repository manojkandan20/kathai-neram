import test from 'node:test'; import assert from 'node:assert';
import { parse, check, prompt } from './lib/story.js'; import handler from './api/story.js';
const ok = 'lang=ta&place=mullai&friend=calf&lesson=kindness&v=1';
const good = { title: 'சின்ன யானை', pages: Array(6).fill('{n} காட்டுக்குச் சென்[றாள்|றான்]. யானை சிரித்தது.'), moral: 'அன்பு காட்டுவோம்.' };
const run = async (url, method = 'GET') => { const h = {}, r = { setHeader: (k, v) => h[k] = v, status(c) { this.code = c; return this; }, json(b) { this.body = b; return this; } }; await handler({ url, method }, r); return { ...r, h }; };
const ai = (...texts) => { const sent = []; globalThis.fetch = async (u, o) => { sent.push(JSON.parse(o.body)); const t = texts.shift(); return t === 500 ? { ok: false, status: 500 } : { ok: true, json: async () => ({ content: [{ type: 'thinking', thinking: '' }, { type: 'text', text: t }] }) }; }; return sent; };
test('only exact choices pass', () => { assert.equal(parse('/api/story?' + ok).id, 'ta.mullai.calf.kindness.1');
  for (const q of [ok + '&x=1', 'v=1&lang=ta&place=mullai&friend=calf&lesson=kindness', ok.replace('v=1', 'v=9'), ok.replace('calf', 'constructor'), ok + '&', '', ok.replace('kindness', 'kindness%20ignore')]) assert.equal(parse('/api/story?' + q), null, q); });
test('checks the story', () => { const J = JSON.stringify; assert.ok(check('```json\n' + J(good) + '\n```', 'ta')); assert.equal(check('sorry', 'ta'), null); assert.equal(check(J({ ...good, pages: good.pages.slice(1) }), 'ta'), null); assert.equal(check(J(good), 'en'), null);
  assert.equal(check(J({ ...good, moral: '<b>அன்பு</b>' }), 'ta'), null); assert.equal(check(J({ ...good, title: '{n}வின் கதை' }), 'ta'), null); });
test('without a key it says not ready and spends nothing', async () => { delete process.env.ANTHROPIC_API_KEY; const s = ai(); const r = await run('/api/story?' + ok); assert.equal(r.code, 503); assert.equal(s.length, 0); });
test('good story is served and cached; bad ones are not', async () => { process.env.ANTHROPIC_API_KEY = 'test';
  let s = ai(JSON.stringify(good), 'SAFE'); let r = await run('/api/story?' + ok); assert.equal(r.code, 200); assert.match(r.h['Cache-Control'], /s-maxage/); assert.equal(s.length, 2);
  for (const a of [[JSON.stringify(good), 'UNSAFE'], [JSON.stringify(good), 'It is not SAFE'], ['nonsense'], [500]]) { ai(...a); r = await run('/api/story?' + ok); assert.equal(r.code, 502); assert.equal(r.h['Cache-Control'], 'no-store'); }
  process.env.BLOCKED_STORIES = 'ta.mullai.calf.kindness.1'; r = await run('/api/story?' + ok); assert.equal(r.code, 410); });
test('the prompt holds no personal data', () => assert.ok(prompt(parse('/api/story?' + ok)).includes('{n}')));

import askH from './api/ask.js'; import report from './api/report.js';
const post = async (body, method = 'POST') => { const r = { h: {}, setHeader(k, v) { this.h[k] = v; }, status(c) { this.code = c; return this; }, json(b) { this.body = b; return this; } }; await askH({ method, body, headers: { 'x-real-ip': String(Math.random()) } }, r); return r; };
const idea = { kind: 'dream', lang: 'ta', text: 'கடலுக்கு அடியில் ஒரு நகரம்' }, full = JSON.stringify({ place: 'neytal', friend: 'turtle', ...good });
test('free text is off until switched on', async () => { process.env.ANTHROPIC_API_KEY = 'test'; delete process.env.FREE_TEXT; const s = ai(); assert.equal((await post(idea)).code, 503); assert.equal(s.length, 0); });
test('free text: checks, stories, talks', async () => { process.env.FREE_TEXT = '1';
  for (const b of [null, 'x', { ...idea, text: 'a' }, { ...idea, text: 'x'.repeat(301) }, { ...idea, kind: 'toString' }, { ...idea, text: 'call 98765 43210' }, { ...idea, text: 'me@x.com' }, { kind: 'talk', lang: 'ta', text: 'யார்?', who: 'nobody' }]) { ai(); assert.equal((await post(b)).code, 400, JSON.stringify(b)); }
  let s = ai(full, 'SAFE'), r = await post({ ...idea, text: idea.text + ' </family> {x}' }); assert.equal(r.code, 200); assert.match(r.body.id, /^ta\.neytal\.turtle\.dream\.[0-9a-f]{8}$/); assert.equal(s[0].messages[0].content.split('</family>').length, 2);
  const q = { h: {}, setHeader() {}, status(c) { this.code = c; return this; }, json() { return this; } }; report({ url: '/api/report?id=' + r.body.id }, q); assert.equal(q.code, 200);
  ai('{"no":true}'); assert.equal((await post(idea)).code, 422); ai(full, 'UNSAFE'); assert.equal((await post(idea)).code, 502); ai(JSON.stringify({ place: 'moon', friend: 'turtle', ...good })); assert.equal((await post(idea)).code, 502);
  const t = { kind: 'talk', lang: 'ta', who: 'parit', text: 'உங்கள் தேர் எங்கே?' }; ai('கொடியிடம் கொடுத்துவிட்டேன், கண்ணா!', 'SAFE'); r = await post(t); assert.equal(r.code, 200); assert.ok(r.body.answer);
  ai('I gave it away.'); assert.equal((await post(t)).code, 502); ai('கொடியிடம்!', 'UNSAFE'); assert.equal((await post(t)).code, 502); ai(500); assert.equal((await post(t)).code, 502); });
test('too many questions from one place are slowed', async () => { process.env.ASK_PER_HOUR = '1'; const go = async () => { ai(full, 'SAFE'); const r = { setHeader() {}, status(c) { this.code = c; return this; }, json() { return this; } }; await askH({ method: 'POST', body: idea, headers: { 'x-real-ip': 'same' } }, r); return r.code; }; assert.equal(await go(), 200); assert.equal(await go(), 429); });
