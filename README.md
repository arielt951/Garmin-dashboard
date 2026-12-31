# Garmin Live Dashboard for Android (Pixel Home & Lock Screen Widgets)

A live **Garmin sensor & training dashboard** for Android (Android 12+, built for Pixel devices) with **Material You Expressive** circular ring gauges, a 2-sentence **AI Coach Summary**, interactive detail sheets, and direct **Garmin Connect** workout deep links — available on your **Home Screen** and **Lock Screen**.

---

## Quick Install (For Friends & Everyday Users — 2 Minutes)

No coding, no computer, and no server setup required:

1. **Download the App (`~3.6 MB`)**
   - On your Android phone, open **[Latest Release](https://github.com/arielt951/Garmin-dashboard/releases/latest)** and download **`app-release.apk`**.
   - Tap the downloaded file to install *(if Android asks, allow "Install unknown apps" for your browser or Files app)*.
2. **Sign In with Garmin**
   - Open **Garmin Live**.
   - Enter your **Garmin Connect email & password** and tap **Connect Garmin**.
   - If you have Garmin 2-step verification (MFA) enabled, enter the 6-digit code Garmin sends to your email/phone.
   - *Privacy:* Your password is used once to sign in and is **never stored**. Only encrypted OAuth tokens are saved, and tapping **Settings (⚙) → Sign Out** immediately deletes your session from the server.
3. **Add Widgets to Your Home Screen & Lock Screen**
   - Inside **Garmin Live**, open the **Widgets** tab and tap **Pin Full Dashboard Widget** or **Pin Lock / Compact Strip**.
   - **Lock Screen (Pixel):** Swipe left on your Lock Screen *(or go to `Settings → Display → Lock screen → Widgets`)* and add **Garmin Lock & Compact Strip** or **Garmin Training Dashboard**.
   - *(Optional)* Tap **⚙ (top-right)** to set your **Auto-sync** interval (`15m / 30m / 60m`) and your weekly **Runs / Strength** goals.

### Interactive Widget & App Shortcuts
- **📈 Trends & Performance Dashboard (`7D / 30D / 12M`):** Interactive multi-metric overlay graphs (**HRV, Sleep, Body Battery, Stress**), **Running Volume & Load** dual charts, **AI Performance Insights**, **Running Tolerance & Heat Acclimation**, and an all-time **Personal Records Trophy Case**.
- **✦ AI Workout Coach Tab & Live Workout Runner:** Daily AI-powered **Running** & **Strength** workout suggestions based on your last 10 days of Garmin sessions, live readiness/ACWR/Load Focus, and your saved **race goal** *(e.g. Half Marathon in 10 weeks, with automatic Base → Build → Peak → Taper periodization)*.
  - **Strength Formats:** Choose between **Functional Strength (A–E)** (`A. Primer → B. Primary Lift → C. Superset → D. Accessories → E. Optional Finisher`) or **Hybrid Athlete Strength** (`Progressive compounds @ 1–2 RIR + hypertrophy supersets + runner prehab & carries`).
  - **Next Run Time & Refinement Prompt:** Suggests your ideal next run window and includes a prompt bar to tweak any suggested workout in place.
  - **Live Workout Runner:** Run today's strength session directly inside the app with live set checkoffs, editable kg/reps, and an auto-starting **Rest Countdown Timer** with haptic buzz.
  - **Send to Garmin Watch:** 1-tap upload & calendar scheduling to **Garmin Connect** for both Run (with pace/HR zone targets) and Strength (Garmin-verified exercise blocks) workouts.
- **🗺️ Running Route Planner (Beach & Least-Crossings Optimizer):** Tap the Map icon in the top bar (or inside the **Coach** Run card) to plan a **Round Trip** or **One-Way** route from your current GPS, address search, or map tap — optimizing for **beachfront/waterfront promenades**, **car-free paths**, and **minimum road crossings**, with 1-tap **Send Course to Garmin Watch (GPX)** and **Open in Google Maps**.
- **🏋️ Strength Progression & Quick Set Editor:** Charts lift max-weight & volume progression across `60D / 12M` and lets you fix misdetected watch exercises, reps, or weights directly back into Garmin Connect.
- **✦ AI Coach Summary:** Instant **RUN (`GO / EASY / REST`)** & **LIFT (`GO / LIGHT / REST`)** verdicts + a live 2-sentence summary grounded in your recovery, ACWR, Body Battery, and recent workouts.
- **Tap Readiness ring or AI Coach** → Readiness score, contributing factor % bars (Recovery, ACWR, Sleep, HRV, Stress), and overnight Sleep/HRV details.
- **Tap VO2 Max ring** → VO2 Max trend (`↑/→/↓`), Lactate Threshold pace & HR, Running FTP, Endurance & Hill scores, Fitness Age, and **5K / 10K / Half / Marathon** race predictions.
- **Tap Body Battery ring** → Body Battery high/low/charged/drained, Resting HR vs. 7d avg, Stress, Steps, and Active/Total calories.
- **Tap Optimal Load bar** → Acute vs. Chronic load, Optimal range marker, 4-week Load Focus bands, and Weekly Split + Intensity Minutes.
- **Tap `RUN ↗` or `LIFT ↗`** → Jumps directly into that exact workout in the **Garmin Connect** app (or tap the card in the **Workouts** tab for per-km splits and set-by-set strength logs).
- **Theme:** Automatically matches your phone’s **Light** and **Dark** system theme.

---

## Architecture

```mermaid
flowchart LR
    Watch["Garmin Watch\n(fenix / Forerunner)"] -->|Bluetooth Sync| GC["Garmin Connect"]
    GC -->|garminconnect OAuth2| API["FastAPI Multi-User Backend\n(Google Cloud Run + Firestore)"]
    GC -.->|Optional Shared Tokens| MCP["Garmin MCP\n(AI Coaching in IDE)"]
    API -->|HTTPS + Bearer Token| App["Garmin Live Android App\n(Home & Lock Screen Widgets)"]
```

---

## Self-Hosting & Developer Setup

Want to host your own backend, build the APK yourself, or connect alongside **Garmin MCP**?

### Option A — Deploy Multi-User Backend to Google Cloud Run + Firestore *(Recommended — \$0 Always Free)*

Cloud Run + Firestore stay within Google Cloud's Always Free tier for personal use and small groups of friends, while persisting rotated Garmin OAuth2 tokens safely across container restarts.

```bash
# 1. Enable APIs & create Always Free Firestore DB
gcloud services enable run.googleapis.com cloudbuild.googleapis.com artifactregistry.googleapis.com firestore.googleapis.com
gcloud firestore databases create --location=europe-west1 --type=firestore-native

# 2. Deploy multi-user backend from backend/
cd backend
gcloud run deploy garmin-live-api \
  --region=europe-west1 \
  --source . \
  --allow-unauthenticated \
  --memory=512Mi --min-instances=0 --max-instances=3 \
  --set-env-vars="USE_FIRESTORE=true,TOKEN_ENCRYPTION_KEY=<64-char-random-secret>,CACHE_TTL_SECONDS=900"
```

*(Optional)* Add `GEMINI_API_KEY=<key>` to `--set-env-vars` if you want Gemini LLM phrasing for the 2-sentence AI Coach summary instead of the built-in sports-science coach engine.

### Option B — Connect to Garmin MCP & Run Locally (PC / Tailscale)

If you also use **`garmin-mcp`** with an AI assistant (Antigravity, Claude Desktop, Cursor), the backend can reuse `~/.garminconnect/garmin_tokens.json` directly:

```bash
# Install & authenticate garmin-mcp once
uv tool install garmin-mcp
garmin-mcp-auth
```

Register `garmin` in your MCP client config:
```json
{
  "mcpServers": {
    "garmin": {
      "command": "uvx",
      "args": ["garmin-mcp"],
      "env": {
        "GARMINTOKENS": "~/.garminconnect"
      }
    }
  }
}
```

Then run the local FastAPI backend (`backend/`):
```bash
cd backend
python3.12 -m venv .venv
# Windows: .\.venv\Scripts\pip install -r requirements.txt
# macOS/Linux: ./.venv/bin/pip install -r requirements.txt
./.venv/bin/uvicorn app:app --host 0.0.0.0 --port 8080
```
*(On Windows, run `.\start-backend.ps1` to launch and print your LAN/Tailscale URL.)*

### Option C — Single-User Deploy on Fly.io (with Persistent Volume)

```bash
cd backend
# Edit backend/fly.toml with your own unique app name
fly apps create <your-app-name> --org personal
fly volumes create garmin_data -a <your-app-name> -r fra -s 1 --yes

# Upload base64-encoded ~/.garminconnect/garmin_tokens.json + API key
B64=$(base64 < ~/.garminconnect/garmin_tokens.json | tr -d '\n')
fly secrets set -a <your-app-name> --stage \
  GARMIN_TOKENS_B64="$B64" \
  DASHBOARD_API_KEY="<your-secret-key>" \
  DISPLAY_TZ="Asia/Jerusalem"

fly deploy -a <your-app-name> --remote-only --yes
```

---

## Building the Android App From Source (`android/`)

### Requirements
- **JDK 17 or 21**
- **Android SDK Platform 34** (`compileSdk = 34`, `minSdk = 31`)

### Build a Pre-Wired Compact Release APK (`~3.6 MB`)
```bash
cd android
# macOS / Linux
./gradlew assembleRelease -PDEFAULT_BACKEND_URL="https://<your-cloud-run-url>"

# Windows
.\gradlew.bat assembleRelease "-PDEFAULT_BACKEND_URL=https://<your-cloud-run-url>"
```

*(To sign release builds automatically, create a gitignored `android/release-signing.properties` with `storeFile`, `storePassword`, `keyAlias`, and `keyPassword`.)*

Install over USB:
```bash
adb install -r android/app/build/outputs/apk/release/app-release.apk
# Or on Windows: .\install-pixel.ps1
```

---

## Security & Privacy
- **No passwords stored:** Multi-user login authenticates with Garmin once, discards the password, and stores only **Fernet-encrypted** OAuth tokens in Firestore keyed by a SHA-256 hash of the user's Bearer session token (fails closed on Cloud Run if `TOKEN_ENCRYPTION_KEY` is missing).
- **Android Hardening:** Session tokens & API keys are encrypted at rest with **Android Keystore (AES-256-GCM)**, cloud backups (`allowBackup=false`) and cleartext HTTP (`usesCleartextTraffic=false`) are disabled, and external links are strictly restricted to `https://connect.garmin.com`.
- **Rate Limiting & Optional Access Gate:** Built-in per-IP login/MFA limits, per-user daily AI Coach caps (`AI_DAILY_LIMIT`), and optional `INVITE_CODE` / `ALLOWED_EMAILS` env vars on Cloud Run.
- **Explicit Garmin Writes Only:** Background dashboard syncs are read-only; workouts and strength set corrections are only written to Garmin Connect when explicitly triggered by the user.
- **Zero secrets in Git:** `.gitignore` excludes `.env`, `.garminconnect*`, `*garmin_tokens*`, `.local_sessions.json`, `*.jks`, `release-signing.properties`, and `*.apk`.

---

## Project Structure

```text
garmin-pixel-dashboard/
├── backend/
│   ├── app.py                 # FastAPI multi-user Garmin API, auth/MFA & AI Coach engine
│   ├── storage.py             # Fernet-encrypted Firestore + local session store
│   ├── requirements.txt       # fastapi, uvicorn, garminconnect, cryptography, firestore
│   ├── Dockerfile             # Python 3.12 container for Cloud Run / Fly.io
│   ├── fly.toml               # Optional Fly.io config with /data volume
│   └── .env.example           # Environment variable template
├── android/
│   ├── app/src/main/java/com/garmin/pixeldashboard/
│   │   ├── data/              # Models, DataStore session/cache, OkHttp repository
│   │   ├── worker/            # WorkManager background sync
│   │   ├── widget/            # Material You Glance widgets & Canvas ring/bar renderers
│   │   └── ui/                # Login screen, 3-tab Compose dashboard & 6 detail sheets
│   └── ...
├── start-backend.ps1          # One-click local backend launcher (Windows)
├── install-pixel.ps1          # One-click ADB installer (Windows)
└── README.md
```
