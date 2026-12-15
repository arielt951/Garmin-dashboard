# Garmin Live Dashboard for Android (Pixel Home & Lock Screen Widgets)

A live **Garmin sensor & training dashboard** for Android (built for Pixel devices, Android 12+) powered by **Kotlin + Jetpack Compose + Jetpack Glance** and a lightweight **FastAPI + `garminconnect`** sync service that pairs seamlessly with **Garmin MCP**.

## Architecture

```mermaid
flowchart LR
    Watch["Garmin Watch\n(fenix / Forerunner)"] -->|Bluetooth Sync| GC["Garmin Connect"]
    GC -->|garminconnect OAuth tokens| MCP["Garmin MCP\n(AI Coaching & Analysis)"]
    GC -->|Same ~/.garminconnect tokens| API["FastAPI Sync Backend\n(Local PC / Tailscale or Fly.io)"]
    API -->|HTTPS + X-API-Key| App["Android App & Glance Widgets\n(Home Screen & Lock Screen)"]
```

### What’s Shown on Your Widgets
- **Top AI Coach Summary (2 Sentences):** Instant **RUN (`GO / EASY / REST`)** & **LIFT (`GO / LIGHT / REST`)** verdicts + a live 2-sentence summary right at the top of both the app and widgets (powered by a built-in sports-science coach engine, with optional `GEMINI_API_KEY` LLM phrasing).
- **Garmin Lock & Compact Strip** (`home_screen|keyguard`): Readiness score, Recovery hours, VO2 Max (with `↑/→/↓` trend), Body Battery, Resting HR, Weekly Run/Strength split, AI Coach verdict strip, and tap-to-refresh.
- **Garmin Training Dashboard** (`home_screen|keyguard`, resizable `4×2` → `4×4`):
  - Training Status, ACWR ratio & Acute Load vs. Optimal window
  - Weekly Hybrid Split (`Runs X/2 · Strength Y/3`, configurable) + Intensity Minutes progress bar
  - Training Readiness, Recovery time, Sleep score & overnight HRV status
  - VO2 Max (`↑/→/↓` trend), Lactate Threshold (pace & HR), Endurance Score, Hill Score, Fitness Age & Race Predictions (5K / 10K / Half / Marathon)
  - Body Battery, Resting HR (7-day avg), Stress
  - 4-Week Load Focus bars (Low Aerobic / High Aerobic / Anaerobic)
  - Separate **Latest Run** & **Last Strength Session** cards (including exercise-by-exercise sets, reps, top weight, and total volume in the companion app)
- **Interactive Deep Links:** Tap any tile on the widget (Readiness, VO2 Max, Sensors, or Load Focus) to open its detailed breakdown sheet in the app (Readiness factor %, LT/FTP, per-km splits, set-by-set strength log), or tap **RUN** / **LIFT** directly to jump straight into that exact workout in **Garmin Connect**.
- **Companion App:** Full scrollable live dashboard, interactive detail sheets, one-tap **Open in Garmin Connect** buttons, backend URL / API key / weekly split goals config, automatic local timezone formatting, background `WorkManager` sync (`15m` / `30m` / `60m`), and one-tap **Pin Full / Pin Compact** widget buttons.

---

## Step 1 — Connect to Garmin MCP (and Generate Shared OAuth Tokens)

This dashboard reuses the exact same `~/.garminconnect/garmin_tokens.json` OAuth token file created by **`garmin-mcp`** (`garminconnect >= 0.3.2`), so you only authenticate with Garmin once for both your AI training assistant and your phone widgets.

### 1.1 Install & Authenticate `garmin-mcp`
Using [`uv`](https://docs.astral.sh/uv/):

```bash
# Install garmin-mcp globally as a uv tool (Python 3.12+)
uv tool install garmin-mcp

# Run initial Garmin Connect authentication (handles MFA once and saves tokens to ~/.garminconnect/)
garmin-mcp-auth
```

*(Alternatively, authenticate directly with Python + `garminconnect`:)*
```python
from garminconnect import Garmin
client = Garmin("your-email@example.com", "your-password")
client.login()
client.garth.dump("~/.garminconnect")  # or client.client.dump("~/.garminconnect") in v0.3+
```

Verify your token directory exists:
- **Windows:** `C:\Users\<YOU>\.garminconnect\garmin_tokens.json`
- **macOS / Linux:** `~/.garminconnect/garmin_tokens.json`

### 1.2 Register Garmin MCP in Your AI IDE / Client
Add the `garmin` server to your MCP config (e.g. Antigravity, Claude Desktop, or Cursor):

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

Once connected, you can ask your AI assistant to inspect your training status, edit HR zones, review strength sets, or schedule workouts — while this dashboard displays the same live metrics right on your Pixel Home Screen and Lock Screen.

---

## Step 2 — Run the Live Dashboard Backend (`backend/`)

The FastAPI service caches `GET /api/dashboard` for 15 minutes (`CACHE_TTL_SECONDS=900`) so your widgets load fast without hitting Garmin rate limits, while supporting `?force=true` (60s cooldown) for tap-to-refresh.

### Option A — Deploy to Google Cloud Run + Firestore *(Recommended — \$0 Always Free + Multi-User for Friends)*

Friends install one pre-wired APK and simply enter their **Garmin Email + Password** *(+ MFA code if enabled)*. Passwords are never stored — only Fernet-encrypted OAuth tokens per user in Firestore.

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

Then build the compact signed Release APK with your Cloud Run URL pre-wired so friends never enter a URL:
```bash
cd android
./gradlew assembleRelease -PDEFAULT_BACKEND_URL="https://<your-cloud-run-url>"
```

### Option B — Run Locally on Your PC (Same Wi-Fi or Tailscale)

```bash
cd backend
python3.12 -m venv .venv
# Windows: .\.venv\Scripts\pip install -r requirements.txt
# macOS/Linux: ./.venv/bin/pip install -r requirements.txt
```

Start the server (automatically picks up `~/.garminconnect/garmin_tokens.json`):

```powershell
# Windows (also prints your LAN / Tailscale URLs)
.\start-backend.ps1
```
```bash
# macOS / Linux
cd backend
./.venv/bin/uvicorn app:app --host 0.0.0.0 --port 8080
```

Optionally create `backend/.env` from `backend/.env.example` to require an `X-API-Key` header (`DASHBOARD_API_KEY=...`).

### Option C — Deploy Single-User to Fly.io (with Persistent Volume)

1. Install `flyctl` and sign in (`fly auth login`).
2. Edit `backend/fly.toml` and set `app = "<your-unique-app-name>"`.
3. Create the app, upload your base64-encoded Garmin tokens + a strong API key as encrypted Fly secrets, and deploy:

**Windows (PowerShell):**
```powershell
cd backend
fly apps create <your-unique-app-name> --org personal

$b64 = [Convert]::ToBase64String([IO.File]::ReadAllBytes("$env:USERPROFILE\.garminconnect\garmin_tokens.json"))
fly secrets set -a <your-unique-app-name> --stage `
  "GARMIN_TOKENS_B64=$b64" `
  "DASHBOARD_API_KEY=<choose-a-strong-random-key>" `
  "CACHE_TTL_SECONDS=900"

fly deploy --remote-only --yes
fly scale count 1 --yes -a <your-unique-app-name>
```

**macOS / Linux:**
```bash
cd backend
fly apps create <your-unique-app-name> --org personal

B64=$(base64 < ~/.garminconnect/garmin_tokens.json | tr -d '\n')
fly secrets set -a <your-unique-app-name> --stage \
  GARMIN_TOKENS_B64="$B64" \
  DASHBOARD_API_KEY="<choose-a-strong-random-key>" \
  CACHE_TTL_SECONDS=900

fly deploy --remote-only --yes
fly scale count 1 --yes -a <your-unique-app-name>
```

Test your live endpoint:
```bash
curl -H "X-API-Key: <your-api-key>" https://<your-unique-app-name>.fly.dev/api/dashboard
```

---

## Step 3 — Build & Install the Android App (`android/`)

### Requirements
- **JDK 17 or 21** (Android Studio's bundled JBR works great)
- **Android SDK Platform 34** (`compileSdk = 34`, `minSdk = 31`)

### Build the APK
```bash
cd android
# macOS / Linux
./gradlew assembleDebug

# Windows
.\gradlew.bat assembleDebug
```

The APK is generated at:
`android/app/build/outputs/apk/debug/app-debug.apk`

### Install on Your Pixel / Android Phone
Enable **USB Debugging** on your phone, connect via USB, and run:
```bash
adb install -r android/app/build/outputs/apk/debug/app-debug.apk
```
*(Or copy `app-debug.apk` to your phone and tap to sideload.)*

---

## Step 4 — Connect & Pin Widgets on Pixel

1. Open **Garmin Live** on your phone.
2. Under **Live Backend Connection**, enter:
   - **Backend URL:** `https://<your-unique-app-name>.fly.dev` *(or `http://<your-lan-or-tailscale-ip>:8080`)*
   - **API Key:** `<your-api-key>`
   - **Auto-sync:** `30m` *(or `15m` / `60m`)*
3. Tap **Save & Sync Live Now**.
4. Tap **Pin Full** or **Pin Compact** for your Home Screen, or add either widget to your Pixel **Lock Screen** widget page (`Settings → Display → Lock screen → Widgets` or swipe on Lock Screen).

---

## Security & Privacy Notes
- **Your Garmin credentials never live on your phone** and are **never committed to Git** (`.gitignore` excludes `.env`, `.garminconnect*`, and `*garmin_tokens*`).
- On Fly.io, `GARMIN_TOKENS_B64` and `DASHBOARD_API_KEY` are stored as encrypted runtime secrets.
- `GET /api/dashboard` returns `401 Unauthorized` without a valid `X-API-Key` header.
- The backend uses **read-only** Garmin endpoints only — it cannot modify activities or account settings.

---

## Project Structure

```text
garmin-pixel-dashboard/
├── backend/
│   ├── app.py                 # FastAPI live Garmin sync API + caching
│   ├── requirements.txt       # fastapi, uvicorn, garminconnect>=0.3.2
│   ├── Dockerfile             # Python 3.12 container for Fly.io / cloud
│   ├── fly.toml               # Fly.io single-VM auto-stop config
│   └── .env.example           # Environment variable template
├── android/
│   ├── app/src/main/java/com/garmin/pixeldashboard/
│   │   ├── data/              # Models, DataStore cache, OkHttp repository
│   │   ├── worker/            # WorkManager background sync
│   │   ├── widget/            # Jetpack Glance Full & Compact widgets
│   │   └── ui/                # Compose companion app & settings
│   └── ...
├── start-backend.ps1          # One-click local backend launcher (Windows)
├── install-pixel.ps1          # One-click ADB installer (Windows)
└── README.md
```
