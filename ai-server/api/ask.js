import crypto from 'node:crypto';
import { ask, check, safe } from '../lib/story.js';
import { parseAsk, ideaPrompt, talkPrompt, pick, checkTalk } from '../lib/ask.js';

// A light brake only: it lives in one server's memory. The real cap is the spend limit in the Claude Console.
const seen = new Map();
function tooMany(ip, max = +(process.env.ASK_PER_HOUR || 20)) {
  const now = Date.now(), l = (seen.get(ip) || []).filter(t => now - t < 36e5);
  if (seen.size > 5000) seen.clear();
  if (l.length >= max) return true;
  seen.set(ip, [...l, now]); return false;
}
export default async function handler(req, res) {
  res.setHeader('Access-Control-Allow-Origin', '*');
  res.setHeader('Access-Control-Allow-Headers', 'content-type');
  res.setHeader('Cache-Control', 'no-store');
  if (req.method === 'OPTIONS') return res.status(204).json({});
  if (req.method !== 'POST') return res.status(405).json({ error: 'method' });
  let b; try { b = typeof req.body === 'string' ? JSON.parse(req.body) : req.body; } catch { b = null; }
  const c = parseAsk(b);
  if (!c) return res.status(400).json({ error: 'text' });
  const key = process.env.ANTHROPIC_API_KEY;
  if (!key || process.env.AI_ON === '0' || process.env.FREE_TEXT !== '1') return res.status(503).json({ error: 'not_ready' });
  if (tooMany(req.headers?.['x-real-ip'] || '?')) return res.status(429).json({ error: 'slow_down' });
  const model = process.env.STORY_MODEL || 'claude-sonnet-5-6', small = process.env.CHECK_MODEL || 'claude-haiku-5-5';
  try { // what the family typed is never written to the logs
    if (c.kind === 'talk') {
      const a = checkTalk(await ask(talkPrompt(c), model, 2000, key, 25000), c.lang);
      if (!a || !(await safe({ title: '', pages: [a], moral: '' }, small, key))) return res.status(502).json({ error: 'try_again' });
      return res.status(200).json({ answer: a });
    }
    const raw = await ask(ideaPrompt(c), model, 6000, key), p = pick(raw);
    if (p?.no) return res.status(422).json({ error: 'not_suitable' });
    const s = p && check(raw, c.lang);
    if (!s || !(await safe(s, small, key))) return res.status(502).json({ error: 'try_again' });
    return res.status(200).json({ id: [c.lang, p.place, p.friend, c.kind, crypto.randomBytes(4).toString('hex')].join('.'), ...s });
  } catch (e) {
    console.error('ask failed', c.kind, e.status || e.name);
    return res.status(502).json({ error: 'try_again' });
  }
}
