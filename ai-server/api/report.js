// A parent reports a story. Only the story's id arrives, nothing about the family.
export default function handler(req, res) {
  res.setHeader('Access-Control-Allow-Origin', '*');
  res.setHeader('Cache-Control', 'no-store');
  const id = new URL(req.url, 'http://x').searchParams.get('id') || '';
  if (!/^(ta|en|hi)\.[a-z]{5,7}\.[a-z]{4,8}\.([a-z]{6,8}\.[1-3]|(idea|dream|memory)\.[0-9a-f]{8})$/.test(id)) return res.status(400).json({ error: 'id' });
  console.warn('STORY REPORTED', id);
  return res.status(200).json({ ok: true });
}
