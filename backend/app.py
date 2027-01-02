import base64
import hashlib
import hmac
import json
import logging
import os
import re
import secrets
import tempfile
import threading
import time
from collections import deque
from datetime import date, datetime, timedelta, timezone
from pathlib import Path
from typing import Any, Deque, Dict, List, Optional, Tuple
from zoneinfo import ZoneInfo

import requests
from dotenv import load_dotenv
from fastapi import BackgroundTasks, FastAPI, Header, HTTPException, Query, Request
from fastapi.middleware.cors import CORSMiddleware
from fastapi.responses import HTMLResponse
from garminconnect import Garmin
from garminconnect.exceptions import GarminConnectAuthenticationError
from pydantic import BaseModel

from analytics import (
    fetch_strength_progression,
    fetch_trends_report,
    update_strength_activity_sets,
)
from coach import (
    EXTRA_SPORT_LABELS,
    classify_extra_sport,
    default_training_profile,
    generate_coach_plan,
    normalize_training_profile,
    push_run_workout_to_garmin,
    push_strength_workout_to_garmin,
    refine_coach_plan,
)
from routes import (
    fetch_past_run_routes,
    fetch_route_for_activity,
    list_garmin_run_history,
    plan_running_routes,
    push_route_course_to_garmin,
    search_places,
)
from storage import SessionStore

load_dotenv()

logging.basicConfig(level=logging.INFO, format="%(asctime)s [%(levelname)s] %(message)s")
logger = logging.getLogger("garmin-dashboard")

CACHE_TTL_SECONDS = int(os.getenv("CACHE_TTL_SECONDS", "900"))  # 15 min default
COACH_CACHE_TTL_SECONDS = int(os.getenv("COACH_CACHE_TTL_SECONDS", "14400"))  # 4h default
FORCE_MIN_INTERVAL_SECONDS = int(os.getenv("FORCE_MIN_INTERVAL_SECONDS", "60"))
AI_DAILY_LIMIT = int(os.getenv("AI_DAILY_LIMIT", "15"))
INVITE_CODE = os.getenv("INVITE_CODE", "").strip()
ALLOWED_EMAILS = {
    e.strip().lower()
    for e in os.getenv("ALLOWED_EMAILS", "").split(",")
    if e.strip()
}
IS_CLOUD_RUN = bool(os.getenv("K_SERVICE"))
CORS_ORIGINS = [
    o.strip() for o in os.getenv("CORS_ORIGINS", "").split(",") if o.strip()
]
API_KEY = os.getenv("DASHBOARD_API_KEY", "").strip()
GEMINI_API_KEY = os.getenv("GEMINI_API_KEY", "").strip()
GEMINI_MODEL = os.getenv("GEMINI_MODEL", "gemini-3-flash-preview").strip()
DISPLAY_TZ = os.getenv("DISPLAY_TZ", "").strip()
WEEK_START_DAY = os.getenv("WEEK_START_DAY", "sunday").strip().lower()  # sunday or monday
GARMIN_TOKENS_DIR = os.getenv("GARMIN_TOKENS_DIR", str(Path.home() / ".garminconnect"))
GARMIN_TOKENS_B64 = os.getenv("GARMIN_TOKENS_B64", "").strip()
GARMIN_TOKENS_B64_FILE = os.getenv(
    "GARMIN_TOKENS_B64_FILE", str(Path.home() / ".garminconnect_base64")
)
CACHE_FILE = Path(os.getenv("CACHE_FILE", str(Path(__file__).parent / ".dashboard_cache.json")))
PROFILE_FILE = Path(os.getenv("PROFILE_FILE", str(Path(__file__).parent / ".training_profile.json")))

app = FastAPI(
    title="Garmin Pixel Live Dashboard API",
    version="2.3.0",
    docs_url=None if IS_CLOUD_RUN else "/docs",
    redoc_url=None if IS_CLOUD_RUN else "/redoc",
    openapi_url=None if IS_CLOUD_RUN else "/openapi.json",
)
if CORS_ORIGINS or not IS_CLOUD_RUN:
    app.add_middleware(
        CORSMiddleware,
        allow_origins=CORS_ORIGINS or ["http://localhost", "http://127.0.0.1"],
        allow_methods=["GET", "POST", "PUT"],
        allow_headers=["Authorization", "Content-Type", "X-API-Key", "X-Timezone"],
    )


@app.middleware("http")
async def add_security_headers(request: Request, call_next):
    response = await call_next(request)
    response.headers["X-Content-Type-Options"] = "nosniff"
    response.headers["X-Frame-Options"] = "DENY"
    response.headers["Referrer-Policy"] = "no-referrer"
    if request.url.path.startswith("/api/"):
        response.headers["Cache-Control"] = "no-store"
    return response


class _RateLimiter:
    """Thread-safe sliding-window in-memory rate limiter."""

    def __init__(self) -> None:
        self._lock = threading.Lock()
        self._hits: Dict[str, Deque[float]] = {}

    def check(self, key: str, max_requests: int, window_seconds: int, error_msg: str) -> None:
        now = time.time()
        cutoff = now - window_seconds
        with self._lock:
            dq = self._hits.get(key)
            if dq is None:
                dq = deque()
                self._hits[key] = dq
            while dq and dq[0] <= cutoff:
                dq.popleft()
            if len(dq) >= max_requests:
                raise HTTPException(status_code=429, detail=error_msg)
            dq.append(now)
            # Occasional memory pruning if many keys accumulate
            if len(self._hits) > 2000:
                stale = [k for k, v in self._hits.items() if not v or v[-1] <= cutoff]
                for k in stale:
                    self._hits.pop(k, None)


_rate_limiter = _RateLimiter()


def _client_ip(request: Request) -> str:
    xff = request.headers.get("x-forwarded-for", "").strip()
    if xff:
        return xff.split(",")[0].strip()
    return request.client.host if request.client else "unknown"


def _rate_key_for_user(bearer: Optional[str], request: Request) -> str:
    if bearer:
        return "u:" + hashlib.sha256(bearer.encode("utf-8")).hexdigest()[:16]
    return "ip:" + _client_ip(request)

_client_lock = threading.Lock()
_cache_lock = threading.Lock()
_mfa_lock = threading.Lock()
_garmin_client: Optional[Garmin] = None
_cached_payload: Optional[Dict[str, Any]] = None
_cached_at: float = 0.0
_cached_coach_plan: Optional[Dict[str, Any]] = None
_cached_coach_at: float = 0.0
_session_store: Optional[SessionStore] = None
# In-memory short-lived MFA tickets: {ticket: {"client": Garmin, "state": ..., "email": ..., "tz": ..., "expires": float}}
_pending_mfa: Dict[str, Dict[str, Any]] = {}


def _get_session_store() -> SessionStore:
    global _session_store
    if _session_store is None:
        _session_store = SessionStore()
    return _session_store


def _now_local(tz_override: Optional[str] = None) -> datetime:
    tz_name = (tz_override or "").strip() or DISPLAY_TZ
    if tz_name:
        try:
            return datetime.now(ZoneInfo(tz_name))
        except Exception as exc:
            logger.warning("Invalid timezone '%s': %s", tz_name, exc)
    return datetime.now().astimezone()


def _load_disk_cache() -> None:
    global _cached_payload, _cached_at
    if CACHE_FILE.exists():
        try:
            raw = json.loads(CACHE_FILE.read_text(encoding="utf-8"))
            _cached_payload = raw.get("payload")
            _cached_at = float(raw.get("cached_at", 0.0))
        except Exception as exc:
            logger.warning("Failed to load disk cache: %s", exc)


def _save_disk_cache(payload: Dict[str, Any], ts: float) -> None:
    try:
        CACHE_FILE.write_text(
            json.dumps({"cached_at": ts, "payload": payload}, ensure_ascii=False),
            encoding="utf-8",
        )
    except Exception as exc:
        logger.warning("Failed to save disk cache: %s", exc)


def _init_garmin_client(force_relogin: bool = False) -> Garmin:
    global _garmin_client
    with _client_lock:
        if _garmin_client is not None and not force_relogin:
            return _garmin_client

        tokens_path = Path(GARMIN_TOKENS_DIR).expanduser()

        # Resolve optional base64 seed (env var or ~/.garminconnect_base64)
        b64_token = GARMIN_TOKENS_B64
        if not b64_token and Path(GARMIN_TOKENS_B64_FILE).expanduser().exists():
            b64_token = Path(GARMIN_TOKENS_B64_FILE).expanduser().read_text(encoding="utf-8").strip()

        # If a base64 seed is provided, write it to tokens_path ONLY on first boot or when the seed changed,
        # so rotated refresh tokens persisted on a volume are preserved across VM restarts.
        if b64_token:
            tokens_path.mkdir(parents=True, exist_ok=True)
            token_file = tokens_path / "garmin_tokens.json"
            seed_hash_file = tokens_path / ".seed_sha256"
            new_hash = hashlib.sha256(b64_token.encode("utf-8")).hexdigest()
            prev_hash = seed_hash_file.read_text(encoding="utf-8").strip() if seed_hash_file.exists() else ""

            if not token_file.exists() or prev_hash != new_hash:
                logger.info("Seeding Garmin token store at %s from GARMIN_TOKENS_B64", tokens_path)
                try:
                    decoded = base64.b64decode(b64_token).decode("utf-8")
                    token_file.write_text(decoded, encoding="utf-8")
                    seed_hash_file.write_text(new_hash, encoding="utf-8")
                except Exception as exc:
                    logger.warning("Base64 decode to garmin_tokens.json failed (%s); will try direct login", exc)

        # 1. Authenticate using persistent token directory (auto-rotates & persists refresh tokens!)
        if tokens_path.exists() and any(p.name != ".seed_sha256" for p in tokens_path.iterdir()):
            logger.info("Authenticating Garmin using token directory: %s", tokens_path)
            client = Garmin()
            client.login(str(tokens_path))
            _garmin_client = client
            return client

        # 2. Direct base64 fallback if directory seeding wasn't applicable
        if b64_token:
            logger.info("Authenticating Garmin using direct base64 token payload")
            client = Garmin()
            client.login(b64_token)
            _garmin_client = client
            return client

        # 3. Fallback to email/password env vars
        email = os.getenv("GARMIN_EMAIL", "").strip()
        password = os.getenv("GARMIN_PASSWORD", "").strip()
        if email and password:
            logger.info("Authenticating Garmin using email/password")
            client = Garmin(email, password)
            client.login()
            tokens_path.mkdir(parents=True, exist_ok=True)
            if hasattr(client, "client") and hasattr(client.client, "dump"):
                client.client.dump(str(tokens_path))
            _garmin_client = client
            return client

        raise RuntimeError(
            "No Garmin credentials found. Provide ~/.garminconnect tokens, "
            "GARMIN_TOKENS_B64, or GARMIN_EMAIL + GARMIN_PASSWORD."
        )


def _safe_call(name: str, fn, *args, **kwargs) -> Any:
    try:
        return fn(*args, **kwargs)
    except Exception as exc:
        logger.warning("Garmin call %s failed: %s", name, exc)
        return None


def _format_pace(sec_per_km: Optional[float]) -> Optional[str]:
    if not sec_per_km or sec_per_km <= 0:
        return None
    total = int(round(sec_per_km))
    mins, secs = divmod(total, 60)
    return f"{mins}:{secs:02d} /km"


def _format_race_time(total_seconds: Optional[float]) -> Optional[str]:
    if not total_seconds or total_seconds <= 0:
        return None
    total = int(round(total_seconds))
    hrs, rem = divmod(total, 3600)
    mins, secs = divmod(rem, 60)
    if hrs > 0:
        return f"{hrs}:{mins:02d}:{secs:02d}"
    return f"{mins}:{secs:02d}"


def _clean_status_label(phrase: Optional[str]) -> str:
    if not phrase:
        return "No Status"
    base = phrase.split("_")[0] if phrase.split("_")[-1].isdigit() else phrase
    mapping = {
        "PRODUCTIVE": "Productive",
        "PEAKING": "Peaking",
        "MAINTAINING": "Maintaining",
        "RECOVERY": "Recovery",
        "UNPRODUCTIVE": "Unproductive",
        "DETRAINING": "Detraining",
        "OVERREACHING": "Overreaching",
        "STRAINED": "Strained",
        "NO_STATUS": "No Status",
    }
    return mapping.get(base.upper(), base.replace("_", " ").title())


def _clean_exercise_name(category: Optional[str], name: Optional[str]) -> str:
    raw = name or category or "UNKNOWN"
    if raw.upper() == "UNKNOWN":
        return "Unlabeled"
    return raw.replace("_", " ").title()


def _band_status(val: float, low: float, high: float) -> str:
    if val < low:
        return "below"
    if val > high:
        return "above"
    return "within"


def _extract_primary_device_record(mapping: Any) -> Optional[Dict[str, Any]]:
    if not isinstance(mapping, dict):
        return None
    for v in mapping.values():
        if isinstance(v, dict) and v.get("primaryTrainingDevice"):
            return v
    for v in mapping.values():
        if isinstance(v, dict):
            return v
    return None


def _format_activity_summary(act: Dict[str, Any], splits_raw: Optional[Dict[str, Any]] = None) -> Dict[str, Any]:
    dist_m = act.get("distance") or 0.0
    dur_s = act.get("duration") or 0.0
    pace_str = _format_pace(dur_s / (dist_m / 1000.0)) if dist_m and dist_m > 100 and dur_s else None
    act_type_dto = act.get("activityType") or {}
    act_id = act.get("activityId")

    splits: List[Dict[str, Any]] = []
    if isinstance(splits_raw, dict):
        for idx, lap in enumerate(splits_raw.get("lapDTOs") or [], start=1):
            l_dist = float(lap.get("distance") or 0.0)
            l_dur = float(lap.get("duration") or 0.0)
            l_pace = _format_pace(l_dur / (l_dist / 1000.0)) if l_dist >= 50 and l_dur > 0 else None
            splits.append(
                {
                    "lap": idx,
                    "distance_meters": round(l_dist, 1),
                    "duration_seconds": int(round(l_dur)),
                    "pace_display": l_pace,
                    "avg_hr_bpm": int(round(lap["averageHR"])) if lap.get("averageHR") else None,
                    "max_hr_bpm": int(round(lap["maxHR"])) if lap.get("maxHR") else None,
                    "elevation_gain_m": int(round(lap["elevationGain"])) if lap.get("elevationGain") is not None else None,
                }
            )

    return {
        "id": act_id,
        "garmin_url": f"https://connect.garmin.com/modern/activity/{act_id}" if act_id else None,
        "name": act.get("activityName") or "Workout",
        "type": act_type_dto.get("typeKey") or "other",
        "start_time": act.get("startTimeLocal"),
        "duration_seconds": int(round(dur_s)) if dur_s else 0,
        "distance_meters": round(dist_m, 1) if dist_m else 0.0,
        "avg_hr_bpm": int(round(act["averageHR"])) if act.get("averageHR") else None,
        "max_hr_bpm": int(round(act["maxHR"])) if act.get("maxHR") else None,
        "calories": int(round(act["calories"])) if act.get("calories") else None,
        "pace_display": pace_str,
        "elevation_gain_m": int(round(act["elevationGain"])) if act.get("elevationGain") is not None else None,
        "elevation_loss_m": int(round(act["elevationLoss"])) if act.get("elevationLoss") is not None else None,
        "avg_cadence": int(round(act["averageRunningCadenceInStepsPerMinute"]))
        if act.get("averageRunningCadenceInStepsPerMinute")
        else None,
        "avg_power_watts": int(round(act["avgPower"])) if act.get("avgPower") else None,
        "aerobic_te": round(float(act["aerobicTrainingEffect"]), 1)
        if act.get("aerobicTrainingEffect") is not None
        else None,
        "anaerobic_te": round(float(act["anaerobicTrainingEffect"]), 1)
        if act.get("anaerobicTrainingEffect") is not None
        else None,
        "training_effect_label": act.get("trainingEffectLabel"),
        "activity_load": int(round(act["activityTrainingLoad"]))
        if act.get("activityTrainingLoad") is not None
        else None,
        "splits": splits,
    }


def _summarize_strength_workout(
    act: Dict[str, Any], sets_payload: Optional[Dict[str, Any]]
) -> Dict[str, Any]:
    dur_s = act.get("duration") or 0.0
    raw_sets = (sets_payload or {}).get("exerciseSets") or []
    grouped: Dict[str, Dict[str, Any]] = {}
    order: List[str] = []

    total_sets = 0
    total_reps = 0
    total_volume_kg = 0.0
    set_details: List[Dict[str, Any]] = []

    for item in raw_sets:
        if item.get("setType") != "ACTIVE":
            continue
        total_sets += 1
        reps = int(item.get("repetitionCount") or 0)
        weight_grams = float(item.get("weight") or 0.0)
        weight_kg = round(weight_grams / 1000.0, 1) if weight_grams > 0 else 0.0
        vol = weight_kg * reps if weight_kg > 0 and reps > 0 else 0.0

        total_reps += reps
        total_volume_kg += vol

        ex_list = item.get("exercises") or []
        top_ex = ex_list[0] if ex_list else {}
        label = _clean_exercise_name(top_ex.get("category"), top_ex.get("name"))

        set_details.append(
            {
                "set_number": total_sets,
                "exercise": label,
                "reps": reps,
                "weight_kg": weight_kg,
                "duration_seconds": int(round(float(item.get("duration") or 0.0))),
            }
        )

        if label not in grouped:
            grouped[label] = {
                "name": label,
                "sets": 0,
                "total_reps": 0,
                "max_weight_kg": 0.0,
                "volume_kg": 0.0,
            }
            order.append(label)

        entry = grouped[label]
        entry["sets"] += 1
        entry["total_reps"] += reps
        if weight_kg > entry["max_weight_kg"]:
            entry["max_weight_kg"] = weight_kg
        entry["volume_kg"] += vol

    exercises = []
    for label in order:
        e = grouped[label]
        exercises.append(
            {
                "name": e["name"],
                "sets": e["sets"],
                "total_reps": e["total_reps"],
                "max_weight_kg": round(e["max_weight_kg"], 1),
                "volume_kg": int(round(e["volume_kg"])),
            }
        )

    # Build a crisp compact summary for the widget
    highlights: List[str] = []
    # Prefer named exercises with heaviest weights / most sets
    for ex in sorted(
        [e for e in exercises if e["name"] != "Unlabeled"],
        key=lambda x: (x["max_weight_kg"] > 0, x["volume_kg"], x["sets"]),
        reverse=True,
    )[:2]:
        if ex["max_weight_kg"] > 0:
            w_txt = f"{int(ex['max_weight_kg']) if ex['max_weight_kg'].is_integer() else ex['max_weight_kg']}kg"
            highlights.append(f"{ex['name']} {w_txt}")
        else:
            highlights.append(f"{ex['name']} {ex['total_reps']}r")

    summary_parts = [f"{total_sets} sets"]
    if total_volume_kg > 0:
        summary_parts.append(f"{int(round(total_volume_kg)):,} kg")
    summary_parts.extend(highlights)

    act_id = act.get("activityId")
    return {
        "id": act_id,
        "garmin_url": f"https://connect.garmin.com/modern/activity/{act_id}" if act_id else None,
        "name": act.get("activityName") or "Strength",
        "start_time": act.get("startTimeLocal"),
        "duration_seconds": int(round(dur_s)) if dur_s else 0,
        "avg_hr_bpm": int(round(act["averageHR"])) if act.get("averageHR") else None,
        "max_hr_bpm": int(round(act["maxHR"])) if act.get("maxHR") else None,
        "calories": int(round(act["calories"])) if act.get("calories") else None,
        "total_sets": total_sets,
        "total_reps": total_reps,
        "total_volume_kg": int(round(total_volume_kg)),
        "summary_line": " · ".join(summary_parts),
        "exercises": exercises,
        "set_details": set_details,
    }


def _current_week_start(today: date) -> date:
    if WEEK_START_DAY == "monday":
        return today - timedelta(days=today.weekday())
    # Default: Sunday-based week (weekday(): Mon=0..Sat=5, Sun=6)
    days_since_sunday = (today.weekday() + 1) % 7
    return today - timedelta(days=days_since_sunday)


def _has_stats_data(d: Any) -> bool:
    if not isinstance(d, dict):
        return False
    if any(
        d.get(k) is not None
        for k in ("bodyBatteryMostRecentValue", "bodyBatteryHighestValue", "restingHeartRate")
    ):
        return True
    steps = d.get("totalSteps")
    stress = d.get("averageStressLevel")
    return (isinstance(steps, (int, float)) and steps > 0) or (
        isinstance(stress, (int, float)) and stress > 0
    )


def _has_training_status_data(d: Any) -> bool:
    if not isinstance(d, dict):
        return False
    ts_map = (d.get("mostRecentTrainingStatus") or {}).get("latestTrainingStatusData") or {}
    lb_map = (d.get("mostRecentTrainingLoadBalance") or {}).get("metricsTrainingLoadBalanceDTOMap") or {}
    ts_rec = _extract_primary_device_record(ts_map) or {}
    lb_rec = _extract_primary_device_record(lb_map) or {}
    acute = (ts_rec.get("acuteTrainingLoadDTO") or {}).get("dailyTrainingLoadAcute")
    has_load_focus = any(
        (lb_rec.get(k) or 0) > 0
        for k in (
            "monthlyLoadAerobicLowTargetMax",
            "monthlyLoadAerobicHighTargetMax",
            "monthlyLoadAnaerobicTargetMax",
            "monthlyLoadAerobicLow",
            "monthlyLoadAerobicHigh",
            "monthlyLoadAnaerobic",
        )
    )
    return acute is not None or has_load_focus or bool(ts_rec.get("trainingStatusFeedbackPhrase"))


def _has_readiness_data(d: Any) -> bool:
    rec = d[0] if isinstance(d, list) and d else (d if isinstance(d, dict) else {})
    return isinstance(rec, dict) and (
        rec.get("score") is not None or rec.get("recoveryTime") is not None
    )


def _has_fitness_age_data(d: Any) -> bool:
    return isinstance(d, dict) and d.get("fitnessAge") is not None


def _has_hrv_data(d: Any) -> bool:
    if not isinstance(d, dict):
        return False
    summary = d.get("hrvSummary") or {}
    return isinstance(summary, dict) and (
        summary.get("status") is not None or summary.get("weeklyAvg") is not None
    )


def _fetch_with_fallback(
    name: str,
    fn,
    today: date,
    has_data,
    max_lookback_days: int = 3,
) -> tuple[Any, str]:
    """Query Garmin for today; if empty (e.g. before morning watch sync), fall back up to N days."""
    today_iso = today.isoformat()
    data = _safe_call(name, fn, today_iso)
    if has_data(data):
        return data, today_iso
    for offset in range(1, max_lookback_days + 1):
        fallback_iso = (today - timedelta(days=offset)).isoformat()
        fallback_data = _safe_call(f"{name}({fallback_iso})", fn, fallback_iso)
        if has_data(fallback_data):
            logger.info("Garmin %s empty for %s; using fallback %s", name, today_iso, fallback_iso)
            return fallback_data, fallback_iso
    return data, today_iso


def _fetch_live_dashboard(
    client: Optional[Garmin] = None,
    tz_override: Optional[str] = None,
    cache_key: str = "single_user",
) -> Dict[str, Any]:
    client = client or _init_garmin_client()
    now_dt = _now_local(tz_override)
    today = now_dt.date()
    today_iso = today.isoformat()
    start_14d = (today - timedelta(days=14)).isoformat()

    stats_raw, stats_date = _fetch_with_fallback(
        "get_stats", client.get_stats, today, _has_stats_data, max_lookback_days=3
    )
    stats = stats_raw or {}
    training_status_raw, _ts_date = _fetch_with_fallback(
        "get_training_status",
        client.get_training_status,
        today,
        _has_training_status_data,
        max_lookback_days=3,
    )
    training_status_raw = training_status_raw or {}
    readiness_list, readiness_date = _fetch_with_fallback(
        "get_training_readiness",
        client.get_training_readiness,
        today,
        _has_readiness_data,
        max_lookback_days=3,
    )
    activities = _safe_call("get_activities", client.get_activities, 0, 40) or []
    lactate = _safe_call("get_lactate_threshold", client.get_lactate_threshold) or {}
    endurance = _safe_call("get_endurance_score", client.get_endurance_score, start_14d, today_iso) or {}
    hill_raw = _safe_call("get_hill_score", client.get_hill_score, start_14d, today_iso) or {}
    race_pred_raw = _safe_call("get_race_predictions", client.get_race_predictions) or {}
    fitness_age_raw, _fa_date = _fetch_with_fallback(
        "get_fitnessage_data",
        client.get_fitnessage_data,
        today,
        _has_fitness_age_data,
        max_lookback_days=3,
    )
    fitness_age = fitness_age_raw or {}
    sleep_raw = _safe_call("get_sleep_data", client.get_sleep_data, stats_date) or {}
    hrv_raw, _hrv_date = _fetch_with_fallback(
        "get_hrv_data", client.get_hrv_data, today, _has_hrv_data, max_lookback_days=3
    )
    hrv_raw = hrv_raw or {}
    intensity_raw = _safe_call(
        "get_weekly_intensity_minutes",
        client.get_weekly_intensity_minutes,
        (today - timedelta(days=7)).isoformat(),
        today_iso,
    )

    # --- Readiness & Recovery ---
    readiness_latest: Dict[str, Any] = {}
    if isinstance(readiness_list, list) and readiness_list:
        readiness_latest = readiness_list[0]
    elif isinstance(readiness_list, dict):
        readiness_latest = readiness_list

    recovery_minutes = readiness_latest.get("recoveryTime")
    recovery_hours = round(recovery_minutes / 60.0, 1) if isinstance(recovery_minutes, (int, float)) else None
    if readiness_date != today_iso and recovery_hours is not None:
        elapsed_h = _hours_since_local_str(
            readiness_latest.get("timestampLocal") or readiness_latest.get("timestamp"),
            now_dt,
        )
        if elapsed_h is not None:
            recovery_hours = round(max(0.0, recovery_hours - elapsed_h), 1)
    readiness_score = readiness_latest.get("score")
    readiness_level = readiness_latest.get("level") or "UNKNOWN"
    readiness_state = (
        "recovered"
        if recovery_hours is not None and recovery_hours <= 0.5
        else ("not_recovered" if recovery_hours is not None and recovery_hours >= 24 else "recovering")
    )

    # --- Sleep & Overnight HRV ---
    daily_sleep = (sleep_raw.get("dailySleepDTO") or {}) if isinstance(sleep_raw, dict) else {}
    sleep_scores = daily_sleep.get("sleepScores") or {}
    overall_sleep = sleep_scores.get("overall") or {}
    sleep_score = overall_sleep.get("value")
    sleep_qualifier = overall_sleep.get("qualifierKey")
    sleep_secs = daily_sleep.get("sleepTimeSeconds")
    sleep_hours = round(sleep_secs / 3600.0, 1) if isinstance(sleep_secs, (int, float)) and sleep_secs > 0 else None

    hrv_summary = (hrv_raw.get("hrvSummary") or {}) if isinstance(hrv_raw, dict) else {}
    hrv_baseline = hrv_summary.get("baseline") or {}
    recovery_details = {
        "sleep_score": int(sleep_score) if isinstance(sleep_score, (int, float)) else None,
        "sleep_duration_hours": sleep_hours,
        "sleep_qualifier": sleep_qualifier,
        "hrv_status": hrv_summary.get("status"),
        "hrv_weekly_avg": hrv_summary.get("weeklyAvg"),
        "hrv_last_night": hrv_summary.get("lastNightAvg"),
        "hrv_baseline_low": hrv_baseline.get("balancedLow"),
        "hrv_baseline_high": hrv_baseline.get("balancedUpper"),
    }

    # --- Training Status & Load Focus ---
    most_recent_ts = training_status_raw.get("mostRecentTrainingStatus") or {}
    latest_ts_map = most_recent_ts.get("latestTrainingStatusData") or {}
    ts_rec = _extract_primary_device_record(latest_ts_map) or {}

    most_recent_vo2 = training_status_raw.get("mostRecentVO2Max") or {}
    vo2_generic = most_recent_vo2.get("generic") or most_recent_vo2.get("cycling") or {}
    vo2_precise = vo2_generic.get("vo2MaxPreciseValue")
    vo2_display = vo2_generic.get("vo2MaxValue") or (round(vo2_precise) if vo2_precise else None)

    # Garmin fitnessTrend: 1=maintaining/flat, 2=improving/up, 3=declining/down
    fitness_trend_code = ts_rec.get("fitnessTrend")
    vo2_trend_map = {1: "flat", 2: "up", 3: "down"}
    vo2_max_trend = vo2_trend_map.get(fitness_trend_code, "flat")

    load_balance = training_status_raw.get("mostRecentTrainingLoadBalance") or {}
    lb_map = load_balance.get("metricsTrainingLoadBalanceDTOMap") or {}
    lb_rec = _extract_primary_device_record(lb_map) or {}

    acute_dto = ts_rec.get("acuteTrainingLoadDTO") or {}
    acute_load = acute_dto.get("dailyTrainingLoadAcute")
    chronic_load = acute_dto.get("dailyTrainingLoadChronic")
    load_ratio = acute_dto.get("dailyAcuteChronicWorkloadRatio")
    acwr_status = acute_dto.get("acwrStatus") or "UNKNOWN"
    opt_min = acute_dto.get("minTrainingLoadChronic")
    opt_max = acute_dto.get("maxTrainingLoadChronic")

    low_val = float(lb_rec.get("monthlyLoadAerobicLow") or 0.0)
    low_min = float(lb_rec.get("monthlyLoadAerobicLowTargetMin") or 0.0)
    low_max = float(lb_rec.get("monthlyLoadAerobicLowTargetMax") or 0.0)

    high_val = float(lb_rec.get("monthlyLoadAerobicHigh") or 0.0)
    high_min = float(lb_rec.get("monthlyLoadAerobicHighTargetMin") or 0.0)
    high_max = float(lb_rec.get("monthlyLoadAerobicHighTargetMax") or 0.0)

    ana_val = float(lb_rec.get("monthlyLoadAnaerobic") or 0.0)
    ana_min = float(lb_rec.get("monthlyLoadAnaerobicTargetMin") or 0.0)
    ana_max = float(lb_rec.get("monthlyLoadAnaerobicTargetMax") or 0.0)

    # --- Lactate Threshold ---
    lt_speed_hr = lactate.get("speed_and_heart_rate") or {}
    lt_power = lactate.get("power") or {}
    raw_speed = lt_speed_hr.get("speed")
    lt_speed_mps: Optional[float] = None
    if isinstance(raw_speed, (int, float)) and raw_speed > 0:
        lt_speed_mps = raw_speed * 10.0 if raw_speed < 1.0 else float(raw_speed)
    lt_pace_sec = (1000.0 / lt_speed_mps) if lt_speed_mps else None
    lt_hr = lt_speed_hr.get("heartRate")
    running_ftp = lt_power.get("functionalThresholdPower")

    # --- Endurance & Hill Scores ---
    endurance_score = None
    endurance_class = None
    if isinstance(endurance, dict):
        endurance_score = endurance.get("overallScore") or (endurance.get("enduranceScoreDTO") or {}).get("overallScore")
        class_id = endurance.get("classification") or (endurance.get("enduranceScoreDTO") or {}).get("classification")
        class_map = {1: "Recreational", 2: "Intermediate", 3: "Trained", 4: "Well Trained", 5: "Expert", 6: "Superior", 7: "Elite"}
        if isinstance(class_id, int):
            endurance_class = class_map.get(class_id)
        elif isinstance(class_id, str):
            endurance_class = class_id.replace("_", " ").title()

    hill_score = None
    hill_strength_score = None
    hill_endurance_score = None
    if isinstance(hill_raw, dict):
        hill_score = hill_raw.get("overallScore")
        hill_strength_score = hill_raw.get("strengthScore")
        hill_endurance_score = hill_raw.get("enduranceScore")
        if hill_score is None:
            daily_hill = hill_raw.get("hillScoreDTOList") or []
            if daily_hill and isinstance(daily_hill, list):
                hill_score = daily_hill[-1].get("overallScore")
                hill_strength_score = daily_hill[-1].get("strengthScore")
                hill_endurance_score = daily_hill[-1].get("enduranceScore")

    # --- Race Predictions ---
    race_predictions = None
    if isinstance(race_pred_raw, dict):
        rp_5k = _format_race_time(race_pred_raw.get("time5K"))
        rp_10k = _format_race_time(race_pred_raw.get("time10K"))
        rp_hm = _format_race_time(race_pred_raw.get("timeHalfMarathon"))
        rp_m = _format_race_time(race_pred_raw.get("timeMarathon"))
        if any([rp_5k, rp_10k, rp_hm, rp_m]):
            race_predictions = {
                "5k": rp_5k,
                "10k": rp_10k,
                "half_marathon": rp_hm,
                "marathon": rp_m,
            }

    # --- Daily Sensors ---
    body_battery_curr = (
        stats.get("bodyBatteryMostRecentValue")
        or stats.get("bodyBatteryHighestValue")
    )
    sensors = {
        "body_battery": body_battery_curr,
        "body_battery_high": stats.get("bodyBatteryHighestValue"),
        "body_battery_low": stats.get("bodyBatteryLowestValue"),
        "body_battery_charged": stats.get("bodyBatteryChargedValue"),
        "body_battery_drained": stats.get("bodyBatteryDrainedValue"),
        "resting_hr": stats.get("restingHeartRate"),
        "rhr_7d_avg": stats.get("lastSevenDaysAvgRestingHeartRate"),
        "min_hr": stats.get("minHeartRate"),
        "max_hr": stats.get("maxHeartRate"),
        "stress_avg": stats.get("averageStressLevel"),
        "max_stress": stats.get("maxStressLevel"),
        "steps": stats.get("totalSteps"),
        "step_goal": stats.get("dailyStepGoal"),
        "active_calories": int(round(stats["activeKilocalories"])) if stats.get("activeKilocalories") is not None else None,
        "total_calories": int(round(stats["totalKilocalories"])) if stats.get("totalKilocalories") is not None else None,
    }

    # --- Weekly Intensity Minutes & Hybrid Split Counts ---
    weekly_mod = 0
    weekly_vig = 0
    weekly_goal = stats.get("intensityMinutesGoal") or 150
    if isinstance(intensity_raw, list) and intensity_raw:
        latest_wk = intensity_raw[-1]
        weekly_mod = int(latest_wk.get("moderateValue") or 0)
        weekly_vig = int(latest_wk.get("vigorousValue") or 0)
        weekly_goal = int(latest_wk.get("weeklyGoal") or weekly_goal)
    else:
        weekly_mod = int(stats.get("moderateIntensityMinutes") or 0)
        weekly_vig = int(stats.get("vigorousIntensityMinutes") or 0)
    weekly_total = weekly_mod + 2 * weekly_vig

    week_start = _current_week_start(today)
    runs_this_week = 0
    strength_this_week = 0
    other_this_week = 0

    latest_act_payload = None
    last_run_act: Optional[Dict[str, Any]] = None
    last_strength_act: Optional[Dict[str, Any]] = None
    extra_by_sport: Dict[str, Dict[str, Any]] = {}
    cutoff_30d = today - timedelta(days=30)

    if isinstance(activities, list):
        if activities:
            latest_act_payload = _format_activity_summary(activities[0])

        for act in activities:
            type_key = ((act.get("activityType") or {}).get("typeKey") or "").lower()
            act_name = str(act.get("activityName") or "")
            start_str = act.get("startTimeLocal") or ""
            act_date: Optional[date] = None
            if len(start_str) >= 10:
                try:
                    act_date = date.fromisoformat(start_str[:10])
                except ValueError:
                    act_date = None

            is_run = "running" in type_key or type_key == "treadmill_running"
            is_strength = type_key == "strength_training"

            if is_run and last_run_act is None:
                last_run_act = act
            if is_strength and last_strength_act is None:
                last_strength_act = act

            if act_date is not None and act_date >= cutoff_30d:
                extra_key = classify_extra_sport(type_key, act_name)
                if extra_key is not None and extra_key not in extra_by_sport:
                    aid = act.get("activityId")
                    extra_by_sport[extra_key] = {
                        "id": int(aid) if aid is not None else None,
                        "sport": extra_key,
                        "sport_label": EXTRA_SPORT_LABELS[extra_key],
                        "name": act_name or EXTRA_SPORT_LABELS[extra_key],
                        "start_time": start_str,
                        "duration_seconds": int(round(float(act.get("duration") or 0.0))),
                        "distance_meters": round(float(act.get("distance") or 0.0), 1),
                        "avg_hr_bpm": int(round(float(act["averageHR"]))) if act.get("averageHR") else None,
                        "calories": int(round(float(act["calories"]))) if act.get("calories") else None,
                        "elevation_gain_m": int(round(float(act["elevationGain"]))) if act.get("elevationGain") else None,
                        "garmin_url": f"https://connect.garmin.com/modern/activity/{aid}" if aid is not None else None,
                    }

            if act_date is not None and act_date >= week_start:
                if is_run:
                    runs_this_week += 1
                elif is_strength:
                    strength_this_week += 1
                else:
                    other_this_week += 1

    last_run_payload = None
    if last_run_act is not None:
        run_splits = (
            _safe_call("get_activity_splits", client.get_activity_splits, last_run_act["activityId"])
            if last_run_act.get("activityId")
            else None
        )
        last_run_payload = _format_activity_summary(last_run_act, run_splits)
        if latest_act_payload and latest_act_payload.get("id") == last_run_payload.get("id"):
            latest_act_payload = last_run_payload

    last_strength_payload = None
    if last_strength_act is not None and last_strength_act.get("activityId"):
        sets_raw = _safe_call(
            "get_activity_exercise_sets",
            client.get_activity_exercise_sets,
            last_strength_act["activityId"],
        )
        last_strength_payload = _summarize_strength_workout(last_strength_act, sets_raw)

    # Device name lookup if present + seed device cache for instant watch queueing
    device_name = "Garmin Device"
    recorded_devices = most_recent_ts.get("recordedDevices") or []
    if recorded_devices and isinstance(recorded_devices, list):
        device_name = recorded_devices[0].get("deviceName") or device_name
    if _get_cached_device(cache_key) is None:
        last_dev = _safe_call("get_device_last_used", client.get_device_last_used)
        if isinstance(last_dev, dict) and last_dev.get("userDeviceId") is not None:
            _set_cached_device(
                cache_key,
                last_dev.get("userDeviceId"),
                last_dev.get("lastUsedDeviceName"),
            )
            if device_name == "Garmin Device" and last_dev.get("lastUsedDeviceName"):
                device_name = last_dev["lastUsedDeviceName"]

    status_phrase = ts_rec.get("trainingStatusFeedbackPhrase")

    payload = {
        "synced_at": now_dt.isoformat(timespec="seconds"),
        "date": today_iso,
        "device_name": device_name,
        "readiness": {
            "score": readiness_score,
            "level": readiness_level,
            "recovery_hours": recovery_hours,
            "state": readiness_state,
            "feedback": readiness_latest.get("feedbackShort") or readiness_latest.get("feedbackLong"),
            "recovery_factor_percent": readiness_latest.get("recoveryTimeFactorPercent"),
            "recovery_factor_feedback": readiness_latest.get("recoveryTimeFactorFeedback"),
            "sleep_factor_percent": readiness_latest.get("sleepScoreFactorPercent"),
            "sleep_factor_feedback": readiness_latest.get("sleepScoreFactorFeedback"),
            "sleep_history_factor_percent": readiness_latest.get("sleepHistoryFactorPercent"),
            "sleep_history_factor_feedback": readiness_latest.get("sleepHistoryFactorFeedback"),
            "hrv_factor_percent": readiness_latest.get("hrvFactorPercent"),
            "hrv_factor_feedback": readiness_latest.get("hrvFactorFeedback"),
            "stress_history_factor_percent": readiness_latest.get("stressHistoryFactorPercent"),
            "stress_history_factor_feedback": readiness_latest.get("stressHistoryFactorFeedback"),
            "acwr_factor_percent": readiness_latest.get("acwrFactorPercent"),
            "acwr_factor_feedback": readiness_latest.get("acwrFactorFeedback"),
        },
        "recovery_details": recovery_details,
        "training_status": {
            "status": _clean_status_label(status_phrase),
            "status_raw": status_phrase,
            "acute_load": int(round(acute_load)) if acute_load is not None else None,
            "chronic_load": int(round(chronic_load)) if chronic_load is not None else None,
            "load_ratio": round(float(load_ratio), 2) if load_ratio is not None else None,
            "acwr_status": acwr_status,
            "optimal_min": int(round(opt_min)) if opt_min is not None else None,
            "optimal_max": int(round(opt_max)) if opt_max is not None else None,
        },
        "load_focus": {
            "feedback": lb_rec.get("trainingBalanceFeedbackPhrase") or "UNKNOWN",
            "aerobic_low": {
                "load": int(round(low_val)),
                "min": int(round(low_min)),
                "max": int(round(low_max)),
                "status": _band_status(low_val, low_min, low_max) if low_max > 0 else "unknown",
            },
            "aerobic_high": {
                "load": int(round(high_val)),
                "min": int(round(high_min)),
                "max": int(round(high_max)),
                "status": _band_status(high_val, high_min, high_max) if high_max > 0 else "unknown",
            },
            "anaerobic": {
                "load": int(round(ana_val)),
                "min": int(round(ana_min)),
                "max": int(round(ana_max)),
                "status": _band_status(ana_val, ana_min, ana_max) if ana_max > 0 else "unknown",
            },
        },
        "fitness": {
            "vo2_max": round(float(vo2_precise), 1) if vo2_precise is not None else vo2_display,
            "vo2_max_display": int(round(float(vo2_display))) if vo2_display is not None else None,
            "vo2_max_trend": vo2_max_trend,
            "lt_pace_sec_per_km": int(round(lt_pace_sec)) if lt_pace_sec else None,
            "lt_pace_display": _format_pace(lt_pace_sec),
            "lt_hr_bpm": int(round(lt_hr)) if lt_hr else None,
            "running_ftp_watts": int(round(running_ftp)) if running_ftp else None,
            "power_to_weight": round(float(lt_power["powerToWeight"]), 2)
            if isinstance(lt_power, dict) and lt_power.get("powerToWeight")
            else None,
            "endurance_score": int(round(endurance_score)) if endurance_score else None,
            "endurance_classification": endurance_class,
            "hill_score": int(round(hill_score)) if isinstance(hill_score, (int, float)) else None,
            "hill_strength_score": int(round(hill_strength_score)) if isinstance(hill_strength_score, (int, float)) else None,
            "hill_endurance_score": int(round(hill_endurance_score)) if isinstance(hill_endurance_score, (int, float)) else None,
            "fitness_age": round(float(fitness_age["fitnessAge"]), 1)
            if isinstance(fitness_age, dict) and fitness_age.get("fitnessAge")
            else None,
            "chronological_age": int(round(float(fitness_age["chronologicalAge"])))
            if isinstance(fitness_age, dict) and fitness_age.get("chronologicalAge")
            else None,
            "achievable_fitness_age": round(float(fitness_age["achievableFitnessAge"]), 1)
            if isinstance(fitness_age, dict) and fitness_age.get("achievableFitnessAge")
            else None,
            "race_predictions": race_predictions,
        },
        "sensors": sensors,
        "weekly": {
            "week_start": week_start.isoformat(),
            "intensity_minutes": weekly_total,
            "intensity_goal": weekly_goal,
            "moderate_minutes": weekly_mod,
            "vigorous_minutes": weekly_vig,
            "runs_count": runs_this_week,
            "strength_count": strength_this_week,
            "other_count": other_this_week,
        },
        "latest_activity": latest_act_payload,
        "last_run": last_run_payload,
        "last_strength": last_strength_payload,
        "recent_extra_activities": list(extra_by_sport.values()),
    }
    payload["ai_summary"] = _build_ai_summary(payload, now_dt)
    return payload


def _hours_since_local_str(ts_str: Optional[str], now_dt: datetime) -> Optional[float]:
    if not ts_str or len(ts_str) < 16:
        return None
    try:
        parsed = datetime.strptime(ts_str[:19].replace("T", " "), "%Y-%m-%d %H:%M:%S")
        naive_now = now_dt.replace(tzinfo=None)
        delta_h = (naive_now - parsed).total_seconds() / 3600.0
        return round(max(0.0, delta_h), 1)
    except Exception:
        return None


def _trim_to_two_sentences(text: str) -> str:
    cleaned = re.sub(r"\s+", " ", text).strip()
    parts = re.split(r"(?<=[.!?])\s+", cleaned)
    return " ".join(parts[:2]).strip()


def _try_gemini_summary(metrics_brief: Dict[str, Any]) -> Optional[str]:
    if not GEMINI_API_KEY:
        return None
    prompt = (
        "You are a concise sports coach reading live Garmin metrics. "
        "Answer two questions in EXACTLY 2 short sentences (max 36 words total): "
        "Sentence 1: Am I ready for running today (and what intensity)? "
        "Sentence 2: Am I ready for strength training today (and what focus)? "
        "No markdown, no bullets, reference key numbers briefly.\n"
        f"Metrics: {json.dumps(metrics_brief)}"
    )
    url = f"https://generativelanguage.googleapis.com/v1beta/models/{GEMINI_MODEL}:generateContent"
    try:
        resp = requests.post(
            url,
            params={"key": GEMINI_API_KEY},
            json={
                "contents": [{"parts": [{"text": prompt}]}],
                "generationConfig": {"temperature": 0.3, "maxOutputTokens": 120},
            },
            timeout=6,
        )
        if resp.status_code == 200:
            data = resp.json()
            text = (
                data.get("candidates", [{}])[0]
                .get("content", {})
                .get("parts", [{}])[0]
                .get("text", "")
            )
            if text and len(text.strip()) > 10:
                return _trim_to_two_sentences(text)
    except Exception as exc:
        logger.warning("Gemini summary fallback triggered: %s", exc)
    return None


def _build_ai_summary(payload: Dict[str, Any], now_dt: datetime) -> Dict[str, Any]:
    r = payload.get("readiness") or {}
    ts = payload.get("training_status") or {}
    lf = payload.get("load_focus") or {}
    s = payload.get("sensors") or {}
    rec = payload.get("recovery_details") or {}
    last_run = payload.get("last_run") or {}
    last_str = payload.get("last_strength") or {}

    rdy = r.get("score")
    recov_h = r.get("recovery_hours")
    acwr = ts.get("load_ratio")
    acwr_status = (ts.get("acwr_status") or "UNKNOWN").upper()
    lf_fb = (lf.get("feedback") or "").upper()
    bb = s.get("body_battery")
    hrv_status = rec.get("hrv_status")

    h_run = _hours_since_local_str(last_run.get("start_time"), now_dt)
    h_str = _hours_since_local_str(last_str.get("start_time"), now_dt)
    run_te = last_run.get("aerobic_te") or 0.0

    # --- Running readiness verdict ---
    if (
        (recov_h is not None and recov_h >= 34)
        or (rdy is not None and rdy < 22)
        or acwr_status == "VERY_HIGH"
        or (h_run is not None and h_run < 16 and run_te >= 3.5)
    ):
        run_status = "rest"
        reason_bits = []
        if recov_h is not None:
            reason_bits.append(f"{int(round(recov_h))}h recovery left")
        if acwr is not None and acwr_status in ("HIGH", "VERY_HIGH"):
            reason_bits.append(f"ACWR {acwr} high")
        elif rdy is not None and rdy < 25:
            reason_bits.append(f"readiness {rdy}")
        reason = " & ".join(reason_bits) or "high fatigue"
        run_sentence = f"Running: Rest legs today ({reason}) — skip hard miles."
    elif (
        (recov_h is not None and recov_h >= 14)
        or (rdy is not None and rdy < 55)
        or acwr_status == "HIGH"
        or (bb is not None and bb < 35)
    ):
        run_status = "easy"
        reason_bits = []
        if acwr is not None and acwr_status == "HIGH":
            reason_bits.append(f"ACWR {acwr} high")
        if recov_h is not None and recov_h >= 14:
            reason_bits.append(f"{int(round(recov_h))}h recovery left")
        elif bb is not None and bb < 40:
            reason_bits.append(f"BB {bb}")
        reason = ", ".join(reason_bits) or f"readiness {rdy}"
        run_sentence = f"Running: Easy Zone 2 only ({reason}) — save intensity for later."
    else:
        run_status = "go"
        if lf_fb == "AEROBIC_HIGH_SHORTAGE":
            run_sentence = f"Running: Ready for a tempo/Z3-4 run (readiness {rdy or '--'}, High Aerobic below target)."
        elif lf_fb == "AEROBIC_LOW_SHORTAGE":
            run_sentence = f"Running: Ready for a steady Z2 base run (readiness {rdy or '--'}, ACWR {acwr or '--'})."
        else:
            run_sentence = f"Running: Green light to run (readiness {rdy or '--'}, ACWR {acwr or '--'} optimal)."

    # --- Strength readiness verdict ---
    if (
        (h_str is not None and h_str < 20)
        or (rdy is not None and rdy < 15 and recov_h is not None and recov_h >= 44)
        or (bb is not None and bb < 20)
    ):
        strength_status = "rest"
        if h_str is not None and h_str < 20:
            strength_sentence = f"Strength: Rest today — only {int(round(h_str))}h since your last lift."
        else:
            strength_sentence = f"Strength: Take a rest or mobility day (BB {bb or '--'}, {int(round(recov_h or 0))}h recovery)."
    elif (
        (recov_h is not None and recov_h >= 24)
        or (h_str is not None and h_str < 36)
        or acwr_status in ("HIGH", "VERY_HIGH")
        or (rdy is not None and rdy < 45)
    ):
        strength_status = "light"
        if h_run is not None and h_run < 30 and run_te >= 3.5:
            strength_sentence = f"Strength: Upper body or light core is fine ({int(round(h_str or 48))}h since last lift), go easy on legs."
        elif h_str is not None and h_str < 36:
            strength_sentence = f"Strength: Light/moderate session only ({int(round(h_str))}h since last lift, BB {bb or '--'})."
        else:
            strength_sentence = f"Strength: Moderate upper/full-body ok ({int(round(recov_h or 0))}h recov), avoid max-effort failure."
    else:
        strength_status = "go"
        hrs_note = f"{int(round(h_str))}h since last lift" if h_str is not None else "well rested"
        strength_sentence = f"Strength: Green light for a full session ({hrs_note}, BB {bb or '--'})."

    metrics_brief = {
        "readiness_score": rdy,
        "recovery_hours": recov_h,
        "acwr": acwr,
        "acwr_status": acwr_status,
        "load_focus": lf_fb,
        "body_battery": bb,
        "hrv_status": hrv_status,
        "hours_since_run": h_run,
        "last_run_aerobic_te": run_te,
        "hours_since_strength": h_str,
        "run_verdict": run_status,
        "strength_verdict": strength_status,
    }
    gemini_text = _try_gemini_summary(metrics_brief)
    summary_text = gemini_text or f"{run_sentence} {strength_sentence}"

    return {
        "run_status": run_status,           # go | easy | rest
        "strength_status": strength_status, # go | light | rest
        "summary": summary_text,
        "source": "gemini" if gemini_text else "coach_engine",
    }


class LoginRequest(BaseModel):
    email: str
    password: str
    tz: Optional[str] = None
    invite_code: Optional[str] = None


class MfaRequest(BaseModel):
    mfa_ticket: str
    code: str
    tz: Optional[str] = None


class TrainingProfileUpdate(BaseModel):
    goal_race: Optional[str] = None
    race_date: Optional[str] = None
    goal_weeks: Optional[int] = None
    target_time: Optional[str] = None
    strength_style: Optional[str] = None
    weekly_runs_goal: Optional[int] = None
    weekly_strength_goal: Optional[int] = None
    enabled_sports: Optional[List[str]] = None
    notes: Optional[str] = None


class PushWorkoutRequest(BaseModel):
    workout_type: str  # "run" or "strength"
    schedule_date: Optional[str] = None
    workout: Optional[Dict[str, Any]] = None


class RefineCoachRequest(BaseModel):
    feedback: str
    target: str = "both"  # "run" | "strength" | "both"


class StrengthSetEditItem(BaseModel):
    set_number: int
    exercise: str
    reps: int
    weight_kg: float = 0.0


class StrengthSetsUpdateRequest(BaseModel):
    sets: List[StrengthSetEditItem]


class RoutePlanRequest(BaseModel):
    start_lat: float
    start_lon: float
    distance_km: float = 8.0
    mode: str = "round_trip"  # "round_trip" | "one_way"
    prefer_beach: bool = True
    avoid_crossings: bool = True
    end_lat: Optional[float] = None
    end_lon: Optional[float] = None
    via_lat: Optional[float] = None
    via_lon: Optional[float] = None


class PushRouteGarminRequest(BaseModel):
    route_name: str
    points: List[List[float]]
    activity_id: Optional[int] = None


class AddSavedRouteRequest(BaseModel):
    activity_id: int
    custom_name: Optional[str] = None


def _extract_bearer(authorization: Optional[str]) -> Optional[str]:
    if not authorization:
        return None
    parts = authorization.strip().split(" ", 1)
    if len(parts) == 2 and parts[0].lower() == "bearer" and parts[1].strip():
        return parts[1].strip()
    return None


_WARM_CLIENTS_LOCK = threading.Lock()
_WARM_CLIENTS: Dict[str, Tuple[float, Garmin]] = {}
_WARM_CLIENT_TTL_SECONDS = 1200
_WARM_CLIENT_MAX_ENTRIES = 32

_DEVICE_CACHE_LOCK = threading.Lock()
_DEVICE_CACHE: Dict[str, Tuple[float, Optional[int], Optional[str]]] = {}
_DEVICE_CACHE_TTL_SECONDS = 21600  # 6 hours
_DEVICE_CACHE_MAX_ENTRIES = 64


def _client_from_tokens_json(tokens_json_str: str) -> Garmin:
    with tempfile.TemporaryDirectory(prefix="garmin_u_") as tmp_dir:
        token_file = Path(tmp_dir) / "garmin_tokens.json"
        token_file.write_text(tokens_json_str, encoding="utf-8")
        client = Garmin()
        client.login(tmp_dir)
        return client


def _get_warm_client(session_token: str, tokens_json_str: str) -> Garmin:
    key = session_token or "single_user"
    now = time.time()
    with _WARM_CLIENTS_LOCK:
        cached = _WARM_CLIENTS.get(key)
        if cached and (now - cached[0]) < _WARM_CLIENT_TTL_SECONDS:
            return cached[1]
    client = _client_from_tokens_json(tokens_json_str)
    with _WARM_CLIENTS_LOCK:
        expired = [k for k, (ts, _) in _WARM_CLIENTS.items() if (now - ts) >= _WARM_CLIENT_TTL_SECONDS]
        for k in expired:
            _WARM_CLIENTS.pop(k, None)
        while len(_WARM_CLIENTS) >= _WARM_CLIENT_MAX_ENTRIES and key not in _WARM_CLIENTS:
            oldest_key = min(_WARM_CLIENTS.items(), key=lambda kv: kv[1][0])[0]
            _WARM_CLIENTS.pop(oldest_key, None)
        _WARM_CLIENTS[key] = (time.time(), client)
    return client


def _evict_warm_client(session_token: str) -> None:
    key = session_token or "single_user"
    with _WARM_CLIENTS_LOCK:
        _WARM_CLIENTS.pop(key, None)


def _get_cached_device(key: str) -> Optional[Tuple[Optional[int], Optional[str]]]:
    cache_key = key or "single_user"
    now = time.time()
    with _DEVICE_CACHE_LOCK:
        cached = _DEVICE_CACHE.get(cache_key)
        if cached and (now - cached[0]) < _DEVICE_CACHE_TTL_SECONDS:
            return (cached[1], cached[2])
        if cached:
            _DEVICE_CACHE.pop(cache_key, None)
    return None


def _set_cached_device(key: str, dev_id: Optional[int], dev_name: Optional[str]) -> None:
    if dev_id is None:
        return
    cache_key = key or "single_user"
    try:
        parsed_id = int(dev_id)
    except (TypeError, ValueError):
        return
    now = time.time()
    with _DEVICE_CACHE_LOCK:
        expired = [k for k, (ts, _, _) in _DEVICE_CACHE.items() if (now - ts) >= _DEVICE_CACHE_TTL_SECONDS]
        for k in expired:
            _DEVICE_CACHE.pop(k, None)
        while len(_DEVICE_CACHE) >= _DEVICE_CACHE_MAX_ENTRIES and cache_key not in _DEVICE_CACHE:
            oldest_key = min(_DEVICE_CACHE.items(), key=lambda kv: kv[1][0])[0]
            _DEVICE_CACHE.pop(oldest_key, None)
        _DEVICE_CACHE[cache_key] = (now, parsed_id, dev_name)


def _persist_tokens_background(
    session_token: str,
    tokens_json_str: str,
    cached_dashboard: Dict[str, Any],
    cached_at: float,
) -> None:
    try:
        _get_session_store().update_tokens_and_cache(
            session_token=session_token,
            tokens_json_str=tokens_json_str,
            cached_dashboard=cached_dashboard,
            cached_at=cached_at,
        )
    except Exception as exc:
        logger.warning("Background token persist failed: %s", exc)


def _dump_client_tokens(client: Garmin) -> Optional[str]:
    try:
        if hasattr(client, "client") and hasattr(client.client, "dumps"):
            return client.client.dumps()
    except Exception as exc:
        logger.warning("Failed to dump Garmin tokens: %s", exc)
    return None


def _prune_expired_mfa() -> None:
    now = time.time()
    expired = [k for k, v in _pending_mfa.items() if v.get("expires", 0) < now]
    for k in expired:
        _pending_mfa.pop(k, None)


@app.on_event("startup")
def on_startup() -> None:
    _load_disk_cache()
    _get_session_store()


@app.get("/health")
def health() -> Dict[str, Any]:
    store = _get_session_store()
    return {
        "status": "ok",
        "version": "2.3.0",
        "multi_user": True,
        "firestore": store._use_firestore,
        "coach_enabled": True,
        "trends_enabled": True,
        "routes_enabled": True,
        "invite_required": bool(INVITE_CODE),
    }


@app.post("/api/auth/login")
def auth_login(req: LoginRequest, request: Request) -> Dict[str, Any]:
    ip = _client_ip(request)
    _rate_limiter.check(
        f"login:{ip}",
        max_requests=5,
        window_seconds=60,
        error_msg="Too many login attempts. Please wait a minute and try again.",
    )

    email = req.email.strip()
    password = req.password
    if not email or not password:
        raise HTTPException(status_code=400, detail="Email and password are required")

    if ALLOWED_EMAILS and email.lower() not in ALLOWED_EMAILS:
        raise HTTPException(
            status_code=403,
            detail="This server is private. Ask the owner to add your email.",
        )

    if INVITE_CODE:
        supplied = (req.invite_code or "").strip()
        if not supplied or not hmac.compare_digest(supplied, INVITE_CODE):
            raise HTTPException(status_code=403, detail="invite_code_required")

    try:
        client = Garmin(email=email, password=password, return_on_mfa=True)
        status, state = client.login()
    except GarminConnectAuthenticationError as exc:
        raise HTTPException(status_code=401, detail=f"Garmin login failed: {exc}") from exc
    except Exception as exc:
        logger.exception("Garmin login error for user")
        raise HTTPException(status_code=502, detail=f"Could not connect to Garmin: {exc}") from exc

    if status == "needs_mfa":
        ticket = secrets.token_urlsafe(24)
        with _mfa_lock:
            _prune_expired_mfa()
            _pending_mfa[ticket] = {
                "client": client,
                "state": state,
                "email": email,
                "tz": req.tz,
                "attempts": 0,
                "expires": time.time() + 300,
            }
        return {"status": "mfa_required", "mfa_ticket": ticket}

    tokens_json = _dump_client_tokens(client)
    if not tokens_json:
        raise HTTPException(status_code=500, detail="Login succeeded but token export failed")

    session_token = secrets.token_urlsafe(32)
    display_name = getattr(client, "display_name", "") or email.split("@")[0]

    # Fetch initial live dashboard right away so the phone loads immediately
    try:
        dashboard = _fetch_live_dashboard(client=client, tz_override=req.tz)
        cached_at = time.time()
    except Exception as exc:
        logger.warning("Initial post-login dashboard fetch failed: %s", exc)
        dashboard = None
        cached_at = 0.0

    # Re-dump in case initial fetch rotated tokens
    fresh_tokens = _dump_client_tokens(client) or tokens_json
    _get_session_store().save_session(
        session_token=session_token,
        email=email,
        display_name=display_name,
        tokens_json_str=fresh_tokens,
        cached_dashboard=dashboard,
        cached_at=cached_at,
    )

    return {
        "status": "ok",
        "session_token": session_token,
        "email": email,
        "display_name": display_name,
        "dashboard": dashboard,
    }


@app.post("/api/auth/mfa")
def auth_mfa(req: MfaRequest, request: Request) -> Dict[str, Any]:
    ip = _client_ip(request)
    _rate_limiter.check(
        f"mfa:{ip}",
        max_requests=6,
        window_seconds=300,
        error_msg="Too many MFA attempts. Please sign in again shortly.",
    )
    ticket_key = req.mfa_ticket.strip()
    with _mfa_lock:
        _prune_expired_mfa()
        entry = _pending_mfa.get(ticket_key)
        if not entry:
            raise HTTPException(status_code=400, detail="MFA session expired. Please sign in again.")
        entry["attempts"] = int(entry.get("attempts") or 0) + 1
        if entry["attempts"] > 3:
            _pending_mfa.pop(ticket_key, None)
            raise HTTPException(status_code=400, detail="Too many incorrect codes. Please sign in again.")
        _pending_mfa.pop(ticket_key, None)

    client: Garmin = entry["client"]
    state = entry["state"]
    email: str = entry["email"]
    tz_name = req.tz or entry.get("tz")

    try:
        client.resume_login(state, req.code.strip())
    except Exception as exc:
        raise HTTPException(status_code=401, detail=f"Invalid MFA code: {exc}") from exc

    tokens_json = _dump_client_tokens(client)
    if not tokens_json:
        raise HTTPException(status_code=500, detail="MFA succeeded but token export failed")

    session_token = secrets.token_urlsafe(32)
    display_name = getattr(client, "display_name", "") or email.split("@")[0]

    try:
        dashboard = _fetch_live_dashboard(client=client, tz_override=tz_name)
        cached_at = time.time()
    except Exception as exc:
        logger.warning("Initial post-MFA dashboard fetch failed: %s", exc)
        dashboard = None
        cached_at = 0.0

    fresh_tokens = _dump_client_tokens(client) or tokens_json
    _get_session_store().save_session(
        session_token=session_token,
        email=email,
        display_name=display_name,
        tokens_json_str=fresh_tokens,
        cached_dashboard=dashboard,
        cached_at=cached_at,
    )

    return {
        "status": "ok",
        "session_token": session_token,
        "email": email,
        "display_name": display_name,
        "dashboard": dashboard,
    }


@app.post("/api/auth/logout")
def auth_logout(authorization: Optional[str] = Header(default=None)) -> Dict[str, Any]:
    bearer = _extract_bearer(authorization)
    if bearer:
        _evict_warm_client(bearer)
        with _DEVICE_CACHE_LOCK:
            _DEVICE_CACHE.pop(bearer, None)
        _get_session_store().delete_session(bearer)
    return {"status": "ok"}


@app.get("/api/dashboard")
def get_dashboard(
    force: bool = Query(default=False, description="Force live fetch from Garmin Connect"),
    tz: Optional[str] = Query(default=None, description="Optional IANA timezone"),
    x_timezone: Optional[str] = Header(default=None),
    authorization: Optional[str] = Header(default=None),
    x_api_key: Optional[str] = Header(default=None),
) -> Dict[str, Any]:
    effective_tz = (tz or x_timezone or "").strip() or None
    bearer = _extract_bearer(authorization)

    # --- Path 1: Multi-user Bearer Session (Friends & Cloud Run default) ---
    if bearer:
        store = _get_session_store()
        session = store.get_session(bearer)
        if not session:
            raise HTTPException(status_code=401, detail="garmin_session_expired")

        now = time.time()
        cached_dash = session.get("cached_dashboard")
        cached_at = float(session.get("cached_at") or 0.0)
        age = now - cached_at

        if cached_dash is not None:
            if not force and age < CACHE_TTL_SECONDS:
                return {**cached_dash, "from_cache": True, "cache_age_seconds": int(age)}
            if force and age < FORCE_MIN_INTERVAL_SECONDS:
                return {**cached_dash, "from_cache": True, "cache_age_seconds": int(age)}

        try:
            user_client = _get_warm_client(bearer, session["tokens_json"])
            payload = _fetch_live_dashboard(client=user_client, tz_override=effective_tz, cache_key=bearer)
            rotated_tokens = _dump_client_tokens(user_client)
            store.update_tokens_and_cache(
                session_token=bearer,
                tokens_json_str=rotated_tokens,
                cached_dashboard=payload,
                cached_at=time.time(),
            )
            return {**payload, "from_cache": False, "cache_age_seconds": 0}
        except GarminConnectAuthenticationError as exc:
            _evict_warm_client(bearer)
            raise HTTPException(status_code=401, detail="garmin_session_expired") from exc
        except Exception as exc:
            logger.exception("Multi-user Garmin sync failed")
            if cached_dash is not None:
                return {**cached_dash, "from_cache": True, "stale": True, "error": str(exc)}
            raise HTTPException(status_code=502, detail=f"Garmin sync failed: {exc}") from exc

    # --- Path 2: Legacy Single-User X-API-Key Mode ---
    if API_KEY and x_api_key != API_KEY:
        raise HTTPException(status_code=401, detail="Invalid or missing credentials")
    if not API_KEY and os.getenv("K_SERVICE"):
        raise HTTPException(status_code=401, detail="Sign in with Garmin required")

    global _cached_payload, _cached_at
    now = time.time()

    with _cache_lock:
        age = now - _cached_at
        if _cached_payload is not None:
            if not force and age < CACHE_TTL_SECONDS:
                return {**_cached_payload, "from_cache": True, "cache_age_seconds": int(age)}
            if force and age < FORCE_MIN_INTERVAL_SECONDS:
                return {**_cached_payload, "from_cache": True, "cache_age_seconds": int(age)}

        try:
            payload = _fetch_live_dashboard(tz_override=effective_tz)
        except Exception as exc:
            logger.exception("Live Garmin fetch failed; retrying fresh login")
            try:
                _init_garmin_client(force_relogin=True)
                payload = _fetch_live_dashboard(tz_override=effective_tz)
            except Exception as retry_exc:
                if _cached_payload is not None:
                    return {
                        **_cached_payload,
                        "from_cache": True,
                        "stale": True,
                        "error": str(retry_exc),
                    }
                raise HTTPException(status_code=502, detail=f"Garmin sync failed: {retry_exc}") from exc

        _cached_payload = payload
        _cached_at = time.time()
        _save_disk_cache(payload, _cached_at)
        return {**payload, "from_cache": False, "cache_age_seconds": 0}


def _load_legacy_profile(today: date) -> Dict[str, Any]:
    if PROFILE_FILE.exists():
        try:
            raw = json.loads(PROFILE_FILE.read_text(encoding="utf-8"))
            return normalize_training_profile(raw, today=today)
        except Exception:
            pass
    return default_training_profile(today=today)


def _save_legacy_profile(profile: Dict[str, Any]) -> None:
    try:
        PROFILE_FILE.write_text(json.dumps(profile, ensure_ascii=False, indent=2), encoding="utf-8")
    except Exception as exc:
        logger.warning("Failed to save legacy training profile: %s", exc)


@app.get("/api/training-profile")
def get_training_profile(
    tz: Optional[str] = Query(default=None),
    x_timezone: Optional[str] = Header(default=None),
    authorization: Optional[str] = Header(default=None),
    x_api_key: Optional[str] = Header(default=None),
) -> Dict[str, Any]:
    effective_tz = (tz or x_timezone or "").strip() or None
    today = _now_local(effective_tz).date()
    bearer = _extract_bearer(authorization)

    if bearer:
        session = _get_session_store().get_session(bearer)
        if not session:
            raise HTTPException(status_code=401, detail="garmin_session_expired")
        stored = session.get("training_profile")
        return normalize_training_profile(stored, today=today) if stored else default_training_profile(today=today)

    if API_KEY and x_api_key != API_KEY:
        raise HTTPException(status_code=401, detail="Invalid or missing credentials")
    if not API_KEY and os.getenv("K_SERVICE"):
        raise HTTPException(status_code=401, detail="Sign in with Garmin required")

    return _load_legacy_profile(today)


@app.put("/api/training-profile")
def update_training_profile(
    req: TrainingProfileUpdate,
    tz: Optional[str] = Query(default=None),
    x_timezone: Optional[str] = Header(default=None),
    authorization: Optional[str] = Header(default=None),
    x_api_key: Optional[str] = Header(default=None),
) -> Dict[str, Any]:
    global _cached_coach_plan, _cached_coach_at
    effective_tz = (tz or x_timezone or "").strip() or None
    today = _now_local(effective_tz).date()
    bearer = _extract_bearer(authorization)

    patch = req.model_dump(exclude_none=True)
    # Full PUT from the Android Goal Sheet may omit fields that match client defaults (e.g. strength_style='functional_blocks').
    # When goal_race is supplied, treat omitted fields as reset to defaults rather than keeping stale values.
    if "goal_race" in patch:
        patch.setdefault("strength_style", "functional_blocks")
        patch.setdefault("weekly_runs_goal", 2)
        patch.setdefault("weekly_strength_goal", 3)
        patch.setdefault("target_time", "")
        patch.setdefault("notes", "")

    if bearer:
        store = _get_session_store()
        session = store.get_session(bearer)
        if not session:
            raise HTTPException(status_code=401, detail="garmin_session_expired")
        existing = dict(session.get("training_profile") or default_training_profile(today=today))
        # If user changed goal_weeks without passing a new race_date, recompute race_date from today
        if "goal_weeks" in patch and "race_date" not in patch:
            existing.pop("race_date", None)
        merged = {**existing, **patch}
        normalized = normalize_training_profile(merged, today=today)
        store.save_training_profile(bearer, normalized)
        return normalized

    if API_KEY and x_api_key != API_KEY:
        raise HTTPException(status_code=401, detail="Invalid or missing credentials")
    if not API_KEY and os.getenv("K_SERVICE"):
        raise HTTPException(status_code=401, detail="Sign in with Garmin required")

    existing = _load_legacy_profile(today)
    if "goal_weeks" in patch and "race_date" not in patch:
        existing.pop("race_date", None)
    normalized = normalize_training_profile({**existing, **patch}, today=today)
    _save_legacy_profile(normalized)
    _cached_coach_plan = None
    _cached_coach_at = 0.0
    return normalized


@app.get("/api/coach/plan")
def get_coach_plan(
    request: Request,
    force: bool = Query(default=False, description="Force fresh AI workout generation"),
    tz: Optional[str] = Query(default=None),
    x_timezone: Optional[str] = Header(default=None),
    authorization: Optional[str] = Header(default=None),
    x_api_key: Optional[str] = Header(default=None),
) -> Dict[str, Any]:
    global _cached_payload, _cached_at, _cached_coach_plan, _cached_coach_at
    effective_tz = (tz or x_timezone or "").strip() or None
    now_dt = _now_local(effective_tz)
    today_iso = now_dt.date().isoformat()
    bearer = _extract_bearer(authorization)
    if force:
        ukey = _rate_key_for_user(bearer, request)
        _rate_limiter.check(f"ai_burst:{ukey}", 3, 60, "Please wait a moment before regenerating again.")
        _rate_limiter.check(f"ai_day:{ukey}", AI_DAILY_LIMIT, 86400, "Daily AI Coach limit reached. Try again tomorrow.")

    if bearer:
        store = _get_session_store()
        session = store.get_session(bearer)
        if not session:
            raise HTTPException(status_code=401, detail="garmin_session_expired")

        now = time.time()
        cached_plan = session.get("cached_coach_plan")
        coach_at = float(session.get("coach_cached_at") or 0.0)
        if (
            not force
            and isinstance(cached_plan, dict)
            and cached_plan.get("date") == today_iso
            and (now - coach_at) < COACH_CACHE_TTL_SECONDS
        ):
            return {**cached_plan, "from_cache": True}

        try:
            user_client = _get_warm_client(bearer, session["tokens_json"])
            dashboard = session.get("cached_dashboard")
            if not isinstance(dashboard, dict) or (now - float(session.get("cached_at") or 0.0)) > CACHE_TTL_SECONDS:
                dashboard = _fetch_live_dashboard(client=user_client, tz_override=effective_tz, cache_key=bearer)
                store.update_tokens_and_cache(
                    session_token=bearer,
                    tokens_json_str=_dump_client_tokens(user_client),
                    cached_dashboard=dashboard,
                    cached_at=time.time(),
                )
            profile = session.get("training_profile") or default_training_profile(today=now_dt.date())
            plan = generate_coach_plan(
                dashboard=dashboard,
                profile_raw=profile,
                client=user_client,
                now_dt=now_dt,
            )
            store.save_coach_plan(
                session_token=bearer,
                coach_plan=plan,
                generated_at=time.time(),
                tokens_json_str=_dump_client_tokens(user_client),
            )
            return {**plan, "from_cache": False}
        except GarminConnectAuthenticationError as exc:
            _evict_warm_client(bearer)
            raise HTTPException(status_code=401, detail="garmin_session_expired") from exc
        except Exception as exc:
            logger.exception("Coach plan generation failed")
            if isinstance(cached_plan, dict):
                return {**cached_plan, "from_cache": True, "stale": True}
            raise HTTPException(status_code=502, detail=f"Coach generation failed: {exc}") from exc

    # Legacy single-user mode
    if API_KEY and x_api_key != API_KEY:
        raise HTTPException(status_code=401, detail="Invalid or missing credentials")
    if not API_KEY and os.getenv("K_SERVICE"):
        raise HTTPException(status_code=401, detail="Sign in with Garmin required")

    now = time.time()
    if (
        not force
        and isinstance(_cached_coach_plan, dict)
        and _cached_coach_plan.get("date") == today_iso
        and (now - _cached_coach_at) < COACH_CACHE_TTL_SECONDS
    ):
        return {**_cached_coach_plan, "from_cache": True}

    client = _init_garmin_client()
    if _cached_payload is None or (now - _cached_at) > CACHE_TTL_SECONDS:
        _cached_payload = _fetch_live_dashboard(client=client, tz_override=effective_tz)
        _cached_at = time.time()
        _save_disk_cache(_cached_payload, _cached_at)
    profile = _load_legacy_profile(now_dt.date())
    plan = generate_coach_plan(
        dashboard=_cached_payload,
        profile_raw=profile,
        client=client,
        now_dt=now_dt,
    )
    _cached_coach_plan = plan
    _cached_coach_at = time.time()
    return {**plan, "from_cache": False}


@app.post("/api/coach/refine")
def post_refine_coach_plan(
    req: RefineCoachRequest,
    request: Request,
    tz: Optional[str] = Query(default=None),
    x_timezone: Optional[str] = Header(default=None),
    authorization: Optional[str] = Header(default=None),
    x_api_key: Optional[str] = Header(default=None),
) -> Dict[str, Any]:
    global _cached_payload, _cached_at, _cached_coach_plan, _cached_coach_at
    feedback = (req.feedback or "").strip()
    if not feedback:
        raise HTTPException(status_code=400, detail="Please enter a correction or request for the coach.")

    effective_tz = (tz or x_timezone or "").strip() or None
    now_dt = _now_local(effective_tz)
    bearer = _extract_bearer(authorization)
    ukey = _rate_key_for_user(bearer, request)
    _rate_limiter.check(f"ai_burst:{ukey}", 3, 60, "Please wait a moment before sending another tweak.")
    _rate_limiter.check(f"ai_day:{ukey}", AI_DAILY_LIMIT, 86400, "Daily AI Coach limit reached. Try again tomorrow.")

    if bearer:
        store = _get_session_store()
        session = store.get_session(bearer)
        if not session:
            raise HTTPException(status_code=401, detail="garmin_session_expired")

        dashboard = session.get("cached_dashboard") or {}
        profile = session.get("training_profile") or default_training_profile(today=now_dt.date())
        current_plan = session.get("cached_coach_plan")
        if not isinstance(current_plan, dict):
            user_client = _get_warm_client(bearer, session["tokens_json"])
            if not dashboard:
                dashboard = _fetch_live_dashboard(client=user_client, tz_override=effective_tz, cache_key=bearer)
            current_plan = generate_coach_plan(dashboard, profile, user_client, now_dt)

        refined = refine_coach_plan(
            current_plan=current_plan,
            feedback=feedback,
            target=req.target,
            dashboard=dashboard,
            profile_raw=profile,
            now_dt=now_dt,
        )
        store.save_coach_plan(
            session_token=bearer,
            coach_plan=refined,
            generated_at=time.time(),
        )
        return {**refined, "from_cache": False}

    if API_KEY and x_api_key != API_KEY:
        raise HTTPException(status_code=401, detail="Invalid or missing credentials")
    if not API_KEY and os.getenv("K_SERVICE"):
        raise HTTPException(status_code=401, detail="Sign in with Garmin required")

    profile = _load_legacy_profile(now_dt.date())
    if not isinstance(_cached_coach_plan, dict):
        client = _init_garmin_client()
        if _cached_payload is None:
            _cached_payload = _fetch_live_dashboard(client=client, tz_override=effective_tz)
            _cached_at = time.time()
        _cached_coach_plan = generate_coach_plan(_cached_payload, profile, client, now_dt)

    refined = refine_coach_plan(
        current_plan=_cached_coach_plan,
        feedback=feedback,
        target=req.target,
        dashboard=_cached_payload or {},
        profile_raw=profile,
        now_dt=now_dt,
    )
    _cached_coach_plan = refined
    _cached_coach_at = time.time()
    return {**refined, "from_cache": False}


_TRENDS_TTL = {"7d": 1800, "30d": 7200, "12m": 21600}
_legacy_trends_cache: Dict[str, Tuple[float, Dict[str, Any]]] = {}
_legacy_progression_cache: Dict[str, Tuple[float, Dict[str, Any]]] = {}


@app.get("/api/trends")
def get_trends(
    request: Request,
    range: str = Query(default="7d", description="7d | 30d | 12m"),
    force: bool = Query(default=False),
    tz: Optional[str] = Query(default=None),
    x_timezone: Optional[str] = Header(default=None),
    authorization: Optional[str] = Header(default=None),
    x_api_key: Optional[str] = Header(default=None),
) -> Dict[str, Any]:
    rk = range.strip().lower()
    if rk not in ("7d", "30d", "12m"):
        rk = "7d"
    ttl = _TRENDS_TTL[rk]
    cache_field = f"cached_trends_v2_{rk}"
    effective_tz = (tz or x_timezone or "").strip() or None
    now_dt = _now_local(effective_tz)
    bearer = _extract_bearer(authorization)
    if force:
        _rate_limiter.check(f"trends:{_rate_key_for_user(bearer, request)}", 6, 3600, "Hourly trends refresh limit reached.")

    if bearer:
        store = _get_session_store()
        session = store.get_session(bearer)
        if not session:
            raise HTTPException(status_code=401, detail="garmin_session_expired")

        now = time.time()
        cached_entry = session.get(cache_field)
        if (
            not force
            and isinstance(cached_entry, dict)
            and isinstance(cached_entry.get("payload"), dict)
            and (now - float(cached_entry.get("cached_at") or 0.0)) < ttl
        ):
            return {**cached_entry["payload"], "from_cache": True}

        try:
            user_client = _get_warm_client(bearer, session["tokens_json"])
            report = fetch_trends_report(user_client, rk, now_dt)
            store.save_cached_field(
                session_token=bearer,
                field_name=cache_field,
                value={"cached_at": time.time(), "payload": report},
                tokens_json_str=_dump_client_tokens(user_client),
            )
            return {**report, "from_cache": False}
        except GarminConnectAuthenticationError as exc:
            _evict_warm_client(bearer)
            raise HTTPException(status_code=401, detail="garmin_session_expired") from exc
        except Exception as exc:
            logger.exception("Trends fetch (%s) failed", rk)
            if isinstance(cached_entry, dict) and isinstance(cached_entry.get("payload"), dict):
                return {**cached_entry["payload"], "from_cache": True, "stale": True}
            raise HTTPException(status_code=502, detail=f"Trends fetch failed: {exc}") from exc

    if API_KEY and x_api_key != API_KEY:
        raise HTTPException(status_code=401, detail="Invalid or missing credentials")
    if not API_KEY and os.getenv("K_SERVICE"):
        raise HTTPException(status_code=401, detail="Sign in with Garmin required")

    now = time.time()
    cached = _legacy_trends_cache.get(rk)
    if not force and cached and (now - cached[0]) < ttl:
        return {**cached[1], "from_cache": True}

    client = _init_garmin_client()
    report = fetch_trends_report(client, rk, now_dt)
    _legacy_trends_cache[rk] = (time.time(), report)
    return {**report, "from_cache": False}


@app.get("/api/strength/progression")
def get_strength_progression(
    range: str = Query(default="12m", description="30d | 12m"),
    force: bool = Query(default=False),
    tz: Optional[str] = Query(default=None),
    x_timezone: Optional[str] = Header(default=None),
    authorization: Optional[str] = Header(default=None),
    x_api_key: Optional[str] = Header(default=None),
) -> Dict[str, Any]:
    rk = "12m" if range.strip().lower() == "12m" else "30d"
    ttl = 7200 if rk == "12m" else 1800
    cache_field = f"cached_strength_prog_{rk}"
    effective_tz = (tz or x_timezone or "").strip() or None
    now_dt = _now_local(effective_tz)
    bearer = _extract_bearer(authorization)

    if bearer:
        store = _get_session_store()
        session = store.get_session(bearer)
        if not session:
            raise HTTPException(status_code=401, detail="garmin_session_expired")

        now = time.time()
        cached_entry = session.get(cache_field)
        if (
            not force
            and isinstance(cached_entry, dict)
            and isinstance(cached_entry.get("payload"), dict)
            and (now - float(cached_entry.get("cached_at") or 0.0)) < ttl
        ):
            return {**cached_entry["payload"], "from_cache": True}

        try:
            user_client = _get_warm_client(bearer, session["tokens_json"])
            prog = fetch_strength_progression(user_client, rk, now_dt)
            store.save_cached_field(
                session_token=bearer,
                field_name=cache_field,
                value={"cached_at": time.time(), "payload": prog},
                tokens_json_str=_dump_client_tokens(user_client),
            )
            return {**prog, "from_cache": False}
        except GarminConnectAuthenticationError as exc:
            _evict_warm_client(bearer)
            raise HTTPException(status_code=401, detail="garmin_session_expired") from exc
        except Exception as exc:
            logger.exception("Strength progression fetch (%s) failed", rk)
            if isinstance(cached_entry, dict) and isinstance(cached_entry.get("payload"), dict):
                return {**cached_entry["payload"], "from_cache": True}
            raise HTTPException(status_code=502, detail=f"Strength progression failed: {exc}") from exc

    if API_KEY and x_api_key != API_KEY:
        raise HTTPException(status_code=401, detail="Invalid or missing credentials")
    if not API_KEY and os.getenv("K_SERVICE"):
        raise HTTPException(status_code=401, detail="Sign in with Garmin required")

    now = time.time()
    cached = _legacy_progression_cache.get(rk)
    if not force and cached and (now - cached[0]) < ttl:
        return {**cached[1], "from_cache": True}

    client = _init_garmin_client()
    prog = fetch_strength_progression(client, rk, now_dt)
    _legacy_progression_cache[rk] = (time.time(), prog)
    return {**prog, "from_cache": False}


@app.post("/api/strength/{activity_id}/sets")
def post_update_strength_sets(
    activity_id: int,
    req: StrengthSetsUpdateRequest,
    request: Request,
    tz: Optional[str] = Query(default=None),
    x_timezone: Optional[str] = Header(default=None),
    authorization: Optional[str] = Header(default=None),
    x_api_key: Optional[str] = Header(default=None),
) -> Dict[str, Any]:
    if not req.sets:
        raise HTTPException(status_code=400, detail="At least one edited set is required.")
    effective_tz = (tz or x_timezone or "").strip() or None
    bearer = _extract_bearer(authorization)
    _rate_limiter.check(f"write:{_rate_key_for_user(bearer, request)}", 10, 3600, "Hourly Garmin write limit reached.")
    edits_dicts = [s.model_dump() for s in req.sets]

    if bearer:
        store = _get_session_store()
        session = store.get_session(bearer)
        if not session:
            raise HTTPException(status_code=401, detail="garmin_session_expired")
        try:
            user_client = _get_warm_client(bearer, session["tokens_json"])
            res = update_strength_activity_sets(user_client, activity_id, edits_dicts)
            # Refresh cached dashboard last_strength if it matches this activity
            cached_dash = session.get("cached_dashboard")
            updated_strength = None
            if isinstance(cached_dash, dict):
                ls = cached_dash.get("last_strength") or {}
                if ls.get("id") == activity_id:
                    fake_act = {
                        "activityId": activity_id,
                        "activityName": ls.get("name"),
                        "startTimeLocal": ls.get("start_time"),
                        "duration": ls.get("duration_seconds"),
                        "averageHR": ls.get("avg_hr_bpm"),
                        "maxHR": ls.get("max_hr_bpm"),
                        "calories": ls.get("calories"),
                    }
                    updated_strength = _summarize_strength_workout(fake_act, res["raw_sets"])
                    cached_dash = {**cached_dash, "last_strength": updated_strength}
                store.update_tokens_and_cache(
                    session_token=bearer,
                    tokens_json_str=_dump_client_tokens(user_client),
                    cached_dashboard=cached_dash,
                    cached_at=float(session.get("cached_at") or time.time()),
                )
            return {
                "status": "ok",
                "activity_id": activity_id,
                "updated_sets_count": res["updated_sets_count"],
                "last_strength": updated_strength,
            }
        except GarminConnectAuthenticationError as exc:
            _evict_warm_client(bearer)
            raise HTTPException(status_code=401, detail="garmin_session_expired") from exc
        except Exception as exc:
            logger.exception("Failed updating Garmin strength sets for %s", activity_id)
            raise HTTPException(status_code=502, detail=f"Garmin set update failed: {exc}") from exc

    if API_KEY and x_api_key != API_KEY:
        raise HTTPException(status_code=401, detail="Invalid or missing credentials")
    if not API_KEY and os.getenv("K_SERVICE"):
        raise HTTPException(status_code=401, detail="Sign in with Garmin required")

    client = _init_garmin_client()
    res = update_strength_activity_sets(client, activity_id, edits_dicts)
    return {
        "status": "ok",
        "activity_id": activity_id,
        "updated_sets_count": res["updated_sets_count"],
    }


def _require_auth_for_routes(
    authorization: Optional[str],
    x_api_key: Optional[str],
) -> Optional[Dict[str, Any]]:
    bearer = _extract_bearer(authorization)
    if bearer:
        session = _get_session_store().get_session(bearer)
        if not session:
            raise HTTPException(status_code=401, detail="garmin_session_expired")
        return session
    if API_KEY and x_api_key != API_KEY:
        raise HTTPException(status_code=401, detail="Invalid or missing credentials")
    if not API_KEY and IS_CLOUD_RUN:
        raise HTTPException(status_code=401, detail="Sign in with Garmin required")
    return None


@app.get("/api/routes/search")
def route_place_search(
    request: Request,
    q: str = Query(default="", min_length=2, max_length=120),
    lat: Optional[float] = Query(default=None),
    lon: Optional[float] = Query(default=None),
    authorization: Optional[str] = Header(default=None),
    x_api_key: Optional[str] = Header(default=None),
) -> Dict[str, Any]:
    _require_auth_for_routes(authorization, x_api_key)
    bearer = _extract_bearer(authorization)
    _rate_limiter.check(f"geo:{_rate_key_for_user(bearer, request)}", 30, 60, "Too many searches. Wait a moment.")
    bias_lat = lat if (lat is not None and -90.0 <= lat <= 90.0) else None
    bias_lon = lon if (lon is not None and -180.0 <= lon <= 180.0) else None
    return {"results": search_places(q, limit=6, lat=bias_lat, lon=bias_lon)}


@app.post("/api/routes/plan")
def route_plan(
    req: RoutePlanRequest,
    request: Request,
    authorization: Optional[str] = Header(default=None),
    x_api_key: Optional[str] = Header(default=None),
) -> Dict[str, Any]:
    _require_auth_for_routes(authorization, x_api_key)
    bearer = _extract_bearer(authorization)
    _rate_limiter.check(
        f"route:{_rate_key_for_user(bearer, request)}",
        15,
        3600,
        "Hourly route planner limit reached. Try again shortly.",
    )
    if not (-90.0 <= req.start_lat <= 90.0 and -180.0 <= req.start_lon <= 180.0):
        raise HTTPException(status_code=400, detail="Invalid start coordinates.")
    if req.end_lat is not None and req.end_lon is not None:
        if not (-90.0 <= req.end_lat <= 90.0 and -180.0 <= req.end_lon <= 180.0):
            raise HTTPException(status_code=400, detail="Invalid destination coordinates.")
    if req.via_lat is not None and req.via_lon is not None:
        if not (-90.0 <= req.via_lat <= 90.0 and -180.0 <= req.via_lon <= 180.0):
            raise HTTPException(status_code=400, detail="Invalid middle waypoint coordinates.")
    try:
        return plan_running_routes(
            start_lat=req.start_lat,
            start_lon=req.start_lon,
            distance_km=req.distance_km,
            mode=req.mode,
            prefer_beach=req.prefer_beach,
            avoid_crossings=req.avoid_crossings,
            end_lat=req.end_lat,
            end_lon=req.end_lon,
            via_lat=req.via_lat,
            via_lon=req.via_lon,
        )
    except ValueError as exc:
        raise HTTPException(status_code=400, detail=str(exc)) from exc
    except Exception as exc:
        logger.exception("Running route optimization failed")
        raise HTTPException(status_code=502, detail=f"Route planner failed: {exc}") from exc


_cached_past_routes: Optional[Dict[str, Any]] = None
SAVED_ROUTES_RECENT_DEFAULT = 5
SAVED_ROUTES_TOTAL_MAX = 25
SAVED_ROUTES_TTL_SECONDS = 21600  # 6 hours auto-refresh unless user taps Sync


def _load_saved_routes_from_session(session: Optional[Dict[str, Any]]) -> Tuple[List[Dict[str, Any]], float]:
    if not session:
        return [], 0.0
    raw_saved = session.get("saved_past_routes_json")
    saved_at = float(session.get("saved_past_routes_at") or 0.0)
    if isinstance(raw_saved, str) and raw_saved.strip():
        try:
            parsed = json.loads(raw_saved)
            if isinstance(parsed, list):
                return parsed, saved_at
        except Exception:
            pass
    return [], saved_at


def _persist_saved_routes(
    bearer: Optional[str],
    routes_list: List[Dict[str, Any]],
    now: float,
    rotated_tokens: Optional[str] = None,
) -> None:
    global _cached_past_routes
    if bearer:
        store = _get_session_store()
        store.save_cached_field(
            session_token=bearer,
            field_name="saved_past_routes_json",
            value=json.dumps(routes_list, ensure_ascii=False),
            tokens_json_str=rotated_tokens,
        )
        store.save_cached_field(
            session_token=bearer,
            field_name="saved_past_routes_at",
            value=now,
        )
    else:
        _cached_past_routes = {
            "ts": now,
            "synced_at": datetime.fromtimestamp(now, tz=timezone.utc).isoformat(timespec="seconds"),
            "routes": routes_list,
        }


@app.get("/api/routes/saved")
def route_saved_past_runs(
    request: Request,
    refresh: bool = Query(default=False),
    authorization: Optional[str] = Header(default=None),
    x_api_key: Optional[str] = Header(default=None),
) -> Dict[str, Any]:
    """Return the user's saved Garmin running routes (last 5 auto-synced + manually pinned older runs)."""
    session = _require_auth_for_routes(authorization, x_api_key)
    bearer = _extract_bearer(authorization)
    now = time.time()

    if bearer and session is not None:
        existing_routes, saved_at = _load_saved_routes_from_session(session)
        if existing_routes and not refresh and (now - saved_at) < SAVED_ROUTES_TTL_SECONDS:
            return {
                "routes": existing_routes[:SAVED_ROUTES_TOTAL_MAX],
                "synced_at": datetime.fromtimestamp(saved_at, tz=timezone.utc).isoformat(timespec="seconds") if saved_at else None,
                "max_saved": SAVED_ROUTES_TOTAL_MAX,
                "from_cache": True,
            }

        _rate_limiter.check(
            f"saved_routes:{_rate_key_for_user(bearer, request)}",
            15,
            3600,
            "Hourly Garmin saved-routes sync limit reached. Try again shortly.",
        )
        try:
            user_client = _get_warm_client(bearer, session["tokens_json"])
            fresh_routes = fetch_past_run_routes(
                user_client,
                limit=SAVED_ROUTES_RECENT_DEFAULT,
                existing_routes=existing_routes,
                max_total=SAVED_ROUTES_TOTAL_MAX,
            )
            rotated = _dump_client_tokens(user_client)
            _persist_saved_routes(bearer, fresh_routes, now, rotated)
            return {
                "routes": fresh_routes,
                "synced_at": datetime.fromtimestamp(now, tz=timezone.utc).isoformat(timespec="seconds"),
                "max_saved": SAVED_ROUTES_TOTAL_MAX,
                "from_cache": False,
            }
        except GarminConnectAuthenticationError as exc:
            _evict_warm_client(bearer)
            raise HTTPException(status_code=401, detail="garmin_session_expired") from exc
        except Exception as exc:
            logger.exception("Failed fetching past Garmin running routes")
            if existing_routes:
                return {
                    "routes": existing_routes[:SAVED_ROUTES_TOTAL_MAX],
                    "synced_at": datetime.fromtimestamp(saved_at, tz=timezone.utc).isoformat(timespec="seconds") if saved_at else None,
                    "max_saved": SAVED_ROUTES_TOTAL_MAX,
                    "from_cache": True,
                }
            raise HTTPException(status_code=502, detail=f"Could not sync past Garmin routes: {exc}") from exc

    # Single-user local mode
    if _cached_past_routes and not refresh and (now - float(_cached_past_routes.get("ts") or 0)) < SAVED_ROUTES_TTL_SECONDS:
        return {
            "routes": (_cached_past_routes.get("routes") or [])[:SAVED_ROUTES_TOTAL_MAX],
            "synced_at": _cached_past_routes.get("synced_at"),
            "max_saved": SAVED_ROUTES_TOTAL_MAX,
            "from_cache": True,
        }
    client = _init_garmin_client()
    existing = (_cached_past_routes or {}).get("routes") or []
    fresh = fetch_past_run_routes(
        client,
        limit=SAVED_ROUTES_RECENT_DEFAULT,
        existing_routes=existing,
        max_total=SAVED_ROUTES_TOTAL_MAX,
    )
    _persist_saved_routes(None, fresh, now)
    return {
        "routes": fresh,
        "synced_at": datetime.fromtimestamp(now, tz=timezone.utc).isoformat(timespec="seconds"),
        "max_saved": SAVED_ROUTES_TOTAL_MAX,
        "from_cache": False,
    }


@app.get("/api/routes/garmin-history")
def route_garmin_run_history(
    request: Request,
    offset: int = Query(default=0, ge=0, le=1000),
    limit: int = Query(default=40, ge=10, le=60),
    q: str = Query(default="", max_length=80),
    authorization: Optional[str] = Header(default=None),
    x_api_key: Optional[str] = Header(default=None),
) -> Dict[str, Any]:
    """Browse older outdoor GPS runs from Garmin Connect so user can manually add any route."""
    session = _require_auth_for_routes(authorization, x_api_key)
    bearer = _extract_bearer(authorization)
    _rate_limiter.check(
        f"history:{_rate_key_for_user(bearer, request)}",
        30,
        3600,
        "Hourly Garmin run history browse limit reached.",
    )
    if bearer and session is not None:
        existing_routes, _ = _load_saved_routes_from_session(session)
        saved_ids = {int(r["activity_id"]) for r in existing_routes if r.get("activity_id")}
        try:
            user_client = _get_warm_client(bearer, session["tokens_json"])
            return list_garmin_run_history(user_client, offset=offset, page_size=limit, saved_ids=saved_ids, query=q)
        except GarminConnectAuthenticationError as exc:
            _evict_warm_client(bearer)
            raise HTTPException(status_code=401, detail="garmin_session_expired") from exc
        except Exception as exc:
            logger.exception("Failed listing Garmin run history")
            raise HTTPException(status_code=502, detail=f"Could not load Garmin run history: {exc}") from exc

    existing = (_cached_past_routes or {}).get("routes") or []
    saved_ids = {int(r["activity_id"]) for r in existing if r.get("activity_id")}
    client = _init_garmin_client()
    return list_garmin_run_history(client, offset=offset, page_size=limit, saved_ids=saved_ids, query=q)


@app.post("/api/routes/saved/add")
def route_add_saved_run(
    req: AddSavedRouteRequest,
    request: Request,
    authorization: Optional[str] = Header(default=None),
    x_api_key: Optional[str] = Header(default=None),
) -> Dict[str, Any]:
    """Manually add an older Garmin running activity to the user's saved routes (pinned in memory)."""
    session = _require_auth_for_routes(authorization, x_api_key)
    bearer = _extract_bearer(authorization)
    _rate_limiter.check(
        f"saved_add:{_rate_key_for_user(bearer, request)}",
        25,
        3600,
        "Hourly saved-route add limit reached.",
    )
    if req.activity_id <= 0:
        raise HTTPException(status_code=400, detail="Invalid Garmin activity ID.")

    now = time.time()
    if bearer and session is not None:
        existing_routes, _ = _load_saved_routes_from_session(session)
        # If already saved, mark pinned and optionally update custom name
        for item in existing_routes:
            if int(item.get("activity_id") or 0) == req.activity_id:
                item["pinned"] = True
                if req.custom_name and req.custom_name.strip():
                    item["name"] = req.custom_name.strip()[:64]
                _persist_saved_routes(bearer, existing_routes, now)
                return {
                    "routes": existing_routes,
                    "added_activity_id": req.activity_id,
                    "synced_at": datetime.fromtimestamp(now, tz=timezone.utc).isoformat(timespec="seconds"),
                    "max_saved": SAVED_ROUTES_TOTAL_MAX,
                }
        if len(existing_routes) >= SAVED_ROUTES_TOTAL_MAX:
            raise HTTPException(
                status_code=400,
                detail=f"Saved routes limit ({SAVED_ROUTES_TOTAL_MAX}) reached — remove an older saved route first.",
            )
        try:
            user_client = _get_warm_client(bearer, session["tokens_json"])
            built = fetch_route_for_activity(
                user_client,
                req.activity_id,
                pinned=True,
                custom_name=req.custom_name,
            )
            if not built:
                raise HTTPException(
                    status_code=400,
                    detail="That run doesn't have a GPS map track (e.g. treadmill or indoor run).",
                )
            updated = [built] + existing_routes
            rotated = _dump_client_tokens(user_client)
            _persist_saved_routes(bearer, updated, now, rotated)
            return {
                "routes": updated,
                "added_activity_id": req.activity_id,
                "synced_at": datetime.fromtimestamp(now, tz=timezone.utc).isoformat(timespec="seconds"),
                "max_saved": SAVED_ROUTES_TOTAL_MAX,
            }
        except HTTPException:
            raise
        except GarminConnectAuthenticationError as exc:
            _evict_warm_client(bearer)
            raise HTTPException(status_code=401, detail="garmin_session_expired") from exc
        except Exception as exc:
            logger.exception("Failed adding older Garmin run %s", req.activity_id)
            raise HTTPException(status_code=502, detail=f"Could not save route: {exc}") from exc

    existing = list((_cached_past_routes or {}).get("routes") or [])
    client = _init_garmin_client()
    built = fetch_route_for_activity(client, req.activity_id, pinned=True, custom_name=req.custom_name)
    if not built:
        raise HTTPException(status_code=400, detail="That run doesn't have a GPS map track.")
    updated = [built] + [r for r in existing if int(r.get("activity_id") or 0) != req.activity_id]
    _persist_saved_routes(None, updated[:SAVED_ROUTES_TOTAL_MAX], now)
    return {
        "routes": updated[:SAVED_ROUTES_TOTAL_MAX],
        "added_activity_id": req.activity_id,
        "synced_at": datetime.fromtimestamp(now, tz=timezone.utc).isoformat(timespec="seconds"),
        "max_saved": SAVED_ROUTES_TOTAL_MAX,
    }


@app.delete("/api/routes/saved/{activity_id}")
def route_delete_saved_run(
    activity_id: int,
    authorization: Optional[str] = Header(default=None),
    x_api_key: Optional[str] = Header(default=None),
) -> Dict[str, Any]:
    """Remove a saved route from memory."""
    session = _require_auth_for_routes(authorization, x_api_key)
    bearer = _extract_bearer(authorization)
    now = time.time()
    if bearer and session is not None:
        existing_routes, _ = _load_saved_routes_from_session(session)
        updated = [r for r in existing_routes if int(r.get("activity_id") or 0) != activity_id]
        _persist_saved_routes(bearer, updated, now)
        return {
            "routes": updated,
            "synced_at": datetime.fromtimestamp(now, tz=timezone.utc).isoformat(timespec="seconds"),
            "max_saved": SAVED_ROUTES_TOTAL_MAX,
        }
    existing = list((_cached_past_routes or {}).get("routes") or [])
    updated = [r for r in existing if int(r.get("activity_id") or 0) != activity_id]
    _persist_saved_routes(None, updated, now)
    return {
        "routes": updated,
        "synced_at": datetime.fromtimestamp(now, tz=timezone.utc).isoformat(timespec="seconds"),
        "max_saved": SAVED_ROUTES_TOTAL_MAX,
    }


@app.post("/api/routes/push-garmin")
def route_push_garmin(
    req: PushRouteGarminRequest,
    request: Request,
    background_tasks: BackgroundTasks,
    authorization: Optional[str] = Header(default=None),
    x_api_key: Optional[str] = Header(default=None),
) -> Dict[str, Any]:
    session = _require_auth_for_routes(authorization, x_api_key)
    bearer = _extract_bearer(authorization)
    _rate_limiter.check(f"write:{_rate_key_for_user(bearer, request)}", 10, 3600, "Hourly Garmin write limit reached.")

    if len(req.points) < 2 or len(req.points) > 4000:
        raise HTTPException(status_code=400, detail="Route must have between 2 and 4000 GPS points.")

    route_title = req.route_name.strip() or "Garmin Live Run"
    if bearer and session is not None:
        cached_dev = _get_cached_device(bearer)
        user_client: Optional[Garmin] = None
        try:
            try:
                user_client = _get_warm_client(bearer, session["tokens_json"])
                res = push_route_course_to_garmin(
                    user_client,
                    route_title,
                    req.points,
                    activity_id=req.activity_id,
                    cached_device=cached_dev,
                )
            except GarminConnectAuthenticationError:
                _evict_warm_client(bearer)
                user_client = _client_from_tokens_json(session["tokens_json"])
                res = push_route_course_to_garmin(
                    user_client,
                    route_title,
                    req.points,
                    activity_id=req.activity_id,
                    cached_device=cached_dev,
                )
                with _WARM_CLIENTS_LOCK:
                    _WARM_CLIENTS[bearer] = (time.time(), user_client)

            if res.get("device_id") is not None:
                _set_cached_device(bearer, res.get("device_id"), res.get("device_name"))

            rotated = _dump_client_tokens(user_client)
            if (
                rotated
                and rotated != session.get("tokens_json")
                and isinstance(session.get("cached_dashboard"), dict)
            ):
                background_tasks.add_task(
                    _persist_tokens_background,
                    bearer,
                    rotated,
                    session["cached_dashboard"],
                    float(session.get("cached_at") or time.time()),
                )
            return res
        except GarminConnectAuthenticationError as exc:
            _evict_warm_client(bearer)
            raise HTTPException(status_code=401, detail="garmin_session_expired") from exc
        except Exception as exc:
            logger.exception("Failed uploading Garmin GPX course")
            raise HTTPException(status_code=502, detail=f"Garmin course upload failed: {exc}") from exc

    client = _init_garmin_client()
    res = push_route_course_to_garmin(
        client,
        route_title,
        req.points,
        activity_id=req.activity_id,
        cached_device=_get_cached_device("single_user"),
    )
    if res.get("device_id") is not None:
        _set_cached_device("single_user", res.get("device_id"), res.get("device_name"))
    return res


@app.post("/api/coach/push-workout")
def push_coach_workout(
    req: PushWorkoutRequest,
    request: Request,
    background_tasks: BackgroundTasks,
    tz: Optional[str] = Query(default=None),
    x_timezone: Optional[str] = Header(default=None),
    authorization: Optional[str] = Header(default=None),
    x_api_key: Optional[str] = Header(default=None),
) -> Dict[str, Any]:
    wtype = (req.workout_type or "").strip().lower()
    if wtype not in ("run", "strength"):
        raise HTTPException(status_code=400, detail="workout_type must be 'run' or 'strength'")

    effective_tz = (tz or x_timezone or "").strip() or None
    now_dt = _now_local(effective_tz)
    explicit_date = (req.schedule_date or "").strip()[:10]
    today_iso = now_dt.date().isoformat()
    bearer = _extract_bearer(authorization)
    _rate_limiter.check(f"write:{_rate_key_for_user(bearer, request)}", 10, 3600, "Hourly Garmin write limit reached.")

    if bearer:
        store = _get_session_store()
        session = store.get_session(bearer)
        if not session:
            raise HTTPException(status_code=401, detail="garmin_session_expired")

        workout_data = req.workout
        if not isinstance(workout_data, dict):
            cached_plan = session.get("cached_coach_plan") or {}
            workout_data = cached_plan.get("run_workout" if wtype == "run" else "strength_workout")
        if not isinstance(workout_data, dict):
            raise HTTPException(status_code=400, detail="Generate a coach plan first before pushing to Garmin.")

        schedule_date = (
            explicit_date
            or (str(workout_data.get("next_run_date") or "").strip()[:10] if wtype == "run" else "")
            or today_iso
        )

        cached_dev = _get_cached_device(bearer)
        user_client: Optional[Garmin] = None
        try:
            try:
                user_client = _get_warm_client(bearer, session["tokens_json"])
                res = (
                    push_run_workout_to_garmin(user_client, workout_data, schedule_date, cached_device=cached_dev)
                    if wtype == "run"
                    else push_strength_workout_to_garmin(user_client, workout_data, schedule_date, cached_device=cached_dev)
                )
            except GarminConnectAuthenticationError:
                _evict_warm_client(bearer)
                user_client = _client_from_tokens_json(session["tokens_json"])
                res = (
                    push_run_workout_to_garmin(user_client, workout_data, schedule_date, cached_device=cached_dev)
                    if wtype == "run"
                    else push_strength_workout_to_garmin(user_client, workout_data, schedule_date, cached_device=cached_dev)
                )
                with _WARM_CLIENTS_LOCK:
                    _WARM_CLIENTS[bearer] = (time.time(), user_client)

            if res.get("device_id") is not None:
                _set_cached_device(bearer, res.get("device_id"), res.get("device_name"))

            rotated = _dump_client_tokens(user_client)
            if (
                rotated
                and rotated != session.get("tokens_json")
                and isinstance(session.get("cached_dashboard"), dict)
            ):
                background_tasks.add_task(
                    _persist_tokens_background,
                    bearer,
                    rotated,
                    session["cached_dashboard"],
                    float(session.get("cached_at") or time.time()),
                )
            return res
        except GarminConnectAuthenticationError as exc:
            _evict_warm_client(bearer)
            raise HTTPException(status_code=401, detail="garmin_session_expired") from exc
        except Exception as exc:
            logger.exception("Failed to push %s workout to Garmin Connect", wtype)
            raise HTTPException(status_code=502, detail=f"Garmin upload failed: {exc}") from exc

    if API_KEY and x_api_key != API_KEY:
        raise HTTPException(status_code=401, detail="Invalid or missing credentials")
    if not API_KEY and os.getenv("K_SERVICE"):
        raise HTTPException(status_code=401, detail="Sign in with Garmin required")

    workout_data = req.workout
    if not isinstance(workout_data, dict) and isinstance(_cached_coach_plan, dict):
        workout_data = _cached_coach_plan.get("run_workout" if wtype == "run" else "strength_workout")
    if not isinstance(workout_data, dict):
        raise HTTPException(status_code=400, detail="Generate a coach plan first before pushing to Garmin.")

    schedule_date = (
        explicit_date
        or (str(workout_data.get("next_run_date") or "").strip()[:10] if wtype == "run" else "")
        or today_iso
    )

    client = _init_garmin_client()
    cached_dev = _get_cached_device("single_user")
    res = (
        push_run_workout_to_garmin(client, workout_data, schedule_date, cached_device=cached_dev)
        if wtype == "run"
        else push_strength_workout_to_garmin(client, workout_data, schedule_date, cached_device=cached_dev)
    )
    if res.get("device_id") is not None:
        _set_cached_device("single_user", res.get("device_id"), res.get("device_name"))
    return res


@app.get("/", response_class=HTMLResponse)
def web_preview() -> str:
    return """<!doctype html>
<html>
<head>
  <meta charset="utf-8" />
  <meta name="viewport" content="width=device-width,initial-scale=1" />
  <title>Garmin Live Dashboard API</title>
  <style>
    body { font-family: system-ui, sans-serif; background: #0B101B; color: #F1F5F9; margin: 0; padding: 24px; }
    .card { max-width: 520px; margin: auto; background: #141C2E; border-radius: 20px; padding: 20px; border: 1px solid #24314D; }
  </style>
</head>
<body>
  <div class="card">
    <h2>Garmin Live Dashboard API v2</h2>
    <p>Multi-user Cloud Run backend for the Garmin Live Android app &amp; widgets.</p>
  </div>
</body>
</html>"""
