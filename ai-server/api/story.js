import { parse, prompt, check, ask, safe } from '../lib/story.js';

export default async function handler(req, res) {
  res.setHeader('Access-Control-Allow-Origin', '*');
  res.setHeader('Cache-Control', 'no-store');
  if (req.method !== 'GET') return res.status(405).json({ error: 'method' });
  const c = parse(req.url);
  if (!c) return res.status(400).json({ error: 'choice' });
  if ((process.env.BLOCKED_STORIES || '').split(',').map(x => x.trim()).includes(c.id)) return res.status(410).json({ error: 'removed' });
  const key = process.env.ANTHROPIC_API_KEY;
  if (!key || process.env.AI_ON === '0') return res.status(503).json({ error: 'not_ready' });
  try {
    const s = check(await ask(prompt(c), process.env.STORY_MODEL || 'claude-sonnet-5-6', 6000, key), c.lang);
    if (!s || !(await safe(s, process.env.CHECK_MODEL || 'claude-haiku-5-5', key))) {
      console.warn('story rejected', c.id, s ? 'safety' : 'format');
      return res.status(502).json({ error: 'try_again' });
    }
    // Kept for a year: the same choices never pay for a second story while this stays in the cache.
    res.setHeader('Cache-Control', 'public, max-age=0, s-maxage=31536000');
    return res.status(200).json({ id: c.id, ...s });
  } catch (e) {
    console.error('story failed', c.id, e.status || e.name);
    return res.status(502).json({ error: 'try_again' });
  }
}
