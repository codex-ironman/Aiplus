# AI Plus 🤖✨

Apna khud ka AI app — **bahar se mile kisi bhi AI token / API key** se chalta hai (BYOK), aur **GitHub** bhi isi mein.

## Kya kya kar sakte ho

**AI**
- 🔑 Kai providers ek saath: OpenAI, Google Gemini, Anthropic Claude, OpenRouter, xAI Grok, DeepSeek, Groq, Mistral, Together, NVIDIA, Ollama/LM Studio (local) — ya **koi bhi OpenAI-compatible** base URL + token
- 📋 Models live list hote hain, aur har model ki capability khud detect hoti hai: 💬 chat · 👁 vision · 🎨 image · 🎬 video (galat ho to model ke ⚙ se badlo)
- 💬 Streaming chat, markdown + code, copy code, share, 🔊 padh ke sunao, 🎤 bol ke likho, system prompt, temperature
- 🖼 Image upload (gallery/camera) — sirf vision models par button active hota hai
- 🎨 Image Studio: text→image, image edit/reference, aspect ratio, count, quality, "AI se prompt behtar karo"
- 🎬 Video Studio: Gemini Veo, xAI Grok Imagine, OpenRouter video (aur Sora-style custom APIs) — text→video, image→video, background mein banta hai
- 🧰 Quick tools: Translate, Summary, Image→Text (OCR), Code helper, Error fix, Letter/Email, Prompt writer
- 📤 Kisi bhi app se text/image "Share → AI Plus" karo

**GitHub**
- Token se login, repos list, naya repo, branches (switch/create)
- Files browse/view/edit, ✨ **AI se file edit**, nayi file, phone se upload, delete
- Saare changes stage karke **ek commit mein Commit & Push** (✨ AI commit message)
- Releases: nayi release (✨ AI notes / GitHub notes), APK/file upload, delete
- Actions: runs ka status, re-run, workflow chalao, artifacts phone mein download

Keys/tokens phone mein Android Keystore se encrypted rehte hain aur sirf usi provider ko bheje jaate hain.

## Download

[Releases](https://github.com/codex-ironman/Aiplus/releases) se latest `AIPlus-*.apk` lo. App ke Settings → "Update check karo" se naya version milta hai.

## Build

- Har push par GitHub Actions APK banata hai (Actions → artifact).
- `v*` tag push karo (jaise `v1.0.1`) → signed APK ke saath GitHub Release apne aap banta hai.
- Local: Android Studio mein kholo (JDK 17, Gradle 8.11), `gradle :app:assembleDebug`.

Release signing ke liye repo secrets: `KEYSTORE_BASE64` (keystore ka base64) aur `KEYSTORE_PASSWORD` (Settings → Secrets and variables → Actions). Optional: `KEY_ALIAS` (default `aiplus`), `KEY_PASSWORD`.

Tech: Kotlin, Jetpack Compose (Material 3), OkHttp, Coil, Markwon. minSdk 29 (Android 10+).
