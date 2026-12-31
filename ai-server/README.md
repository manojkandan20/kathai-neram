# AI story server

Writes a story from fixed choices: language, place, animal, lesson and version (1 to 3). The child's name never arrives; the app adds it on the phone.

**Vercel settings (Environment Variables):**
- `ANTHROPIC_API_KEY`: required, mark it Sensitive. Until it is set, the server answers "not ready". Set a monthly spend limit in the Claude Console too.
- `AI_ON=0`: turns new stories off.
- `BLOCKED_STORIES`: comma-separated story ids to remove. Redeploy after a change.
- `STORY_MODEL`, `CHECK_MODEL`: optional.

Redeploy after changing any of these. Test with `npm test`.
