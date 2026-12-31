# கதை நேரம் (Kathai Neram)

Stories, rhymes and Tamil lessons for children, in Tamil, English and Hindi.

**Menu:** Stories (library and toy theatre) / Create (place, friend, problem) / Tamil (letters, numbers, rhymes, riddles, Aathichoodi, Thirukkural, five lands) / Settings.

## Get the APK
- **GitHub:** push this folder as a repository. Open Actions > Build APK > the latest run, and download `KathaiNeram-apk`.
- **Android Studio:** open this folder and press Run.

## Voices
The app uses the phone's own text-to-speech. If a phone has no Tamil or Hindi voice, install it in Settings > Text-to-speech > Speech Services by Google. Without it, pages turn by themselves and the parent reads.

## Where things are
- `app/src/main/assets/index.html`: all stories, pictures and screens
- `MainActivity.java`: the Tamil voice and video mode

Everything except AI stories works offline. AI stories are off until a parent turns them on in Settings; see `ai-server/README.md`. The child's name stays on the phone.
