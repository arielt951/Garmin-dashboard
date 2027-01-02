import concurrent.futures
import json
import logging
import math
import os
import re
from datetime import date, datetime, timedelta
from typing import Any, Dict, List, Optional, Tuple

import requests
from garminconnect import Garmin
from garminconnect import exercises as garmin_exercises
from garminconnect.workout import (
    HeartRateZoneTarget,
    PaceTarget,
    RunningWorkout,
    SportType,
    StrengthWorkout,
    WorkoutSegment,
    create_cooldown_step,
    create_interval_step,
    create_recovery_step,
    create_repeat_group,
    create_strength_set,
    create_strength_timed_set,
    create_targeted_distance_interval_step,
    create_targeted_interval_step,
    create_warmup_step,
)

logger = logging.getLogger("garmin-dashboard.coach")

GEMINI_API_KEY = os.getenv("GEMINI_API_KEY", "").strip()
GEMINI_MODEL = os.getenv("GEMINI_MODEL", "gemini-3-flash-preview").strip()
VERTEX_LOCATION = os.getenv("VERTEX_LOCATION", "global").strip()
VERTEX_FALLBACK_MODELS = ("gemini-3.1-flash-lite",)

RACE_LABELS = {
    "5k": "5K Race",
    "10k": "10K Race",
    "half_marathon": "Half Marathon",
    "marathon": "Marathon",
    "hybrid_fitness": "Hybrid Fitness",
}

STYLE_LABELS = {
    "functional_blocks": "Functional Strength (A–E)",
    "hybrid_athlete": "Hybrid Athlete Strength",
}

EXTRA_SPORT_LABELS = {
    "bike": "Cycling",
    "hike": "Hiking",
    "swim": "Swimming",
    "kitesurfing": "Kitesurfing",
}


def classify_extra_sport(type_key: str, activity_name: str = "") -> Optional[str]:
    """Classify a Garmin activity into one of our optional extra sports."""
    tk = (type_key or "").lower()
    nm = (activity_name or "").lower()
    if "kite" in tk or "kite" in nm:
        return "kitesurfing"
    if "swim" in tk:
        return "swim"
    if "hik" in tk or "mountaineering" in tk:
        return "hike"
    if any(k in tk for k in ("cycling", "biking", "bike", "virtual_ride", "gravel", "mountain_biking")):
        return "bike"
    return None


def normalize_enabled_sports(raw: Any) -> List[str]:
    if not isinstance(raw, list):
        return []
    out: List[str] = []
    for item in raw:
        key = str(item or "").strip().lower()
        if key == "cycling":
            key = "bike"
        elif key == "hiking":
            key = "hike"
        elif key == "swimming":
            key = "swim"
        elif key == "kiteboarding":
            key = "kitesurfing"
        if key in EXTRA_SPORT_LABELS and key not in out:
            out.append(key)
    return out


def default_training_profile(today: Optional[date] = None) -> Dict[str, Any]:
    today = today or date.today()
    goal_race = os.getenv("DEFAULT_GOAL_RACE", "half_marathon").strip().lower()
    if goal_race not in RACE_LABELS:
        goal_race = "half_marathon"
    goal_weeks = int(os.getenv("DEFAULT_GOAL_WEEKS", "10"))
    race_date_env = os.getenv("DEFAULT_RACE_DATE", "").strip()
    strength_style = os.getenv("DEFAULT_STRENGTH_STYLE", "functional_blocks").strip().lower()
    if strength_style not in STYLE_LABELS:
        strength_style = "hybrid_athlete" if "hybrid" in strength_style else "functional_blocks"
    return normalize_training_profile(
        {
            "goal_race": goal_race,
            "race_date": race_date_env or None,
            "goal_weeks": goal_weeks,
            "target_time": os.getenv("DEFAULT_TARGET_TIME", "").strip(),
            "strength_style": strength_style,
            "weekly_runs_goal": int(os.getenv("DEFAULT_WEEKLY_RUNS_GOAL", "2")),
            "weekly_strength_goal": int(os.getenv("DEFAULT_WEEKLY_STRENGTH_GOAL", "3")),
            "enabled_sports": [],
            "notes": "",
        },
        today=today,
    )


def normalize_training_profile(
    raw: Optional[Dict[str, Any]],
    today: Optional[date] = None,
) -> Dict[str, Any]:
    today = today or date.today()
    data = dict(raw or {})

    goal_race = str(data.get("goal_race") or "half_marathon").strip().lower()
    if goal_race not in RACE_LABELS:
        goal_race = "half_marathon"

    strength_style = str(data.get("strength_style") or "functional_blocks").strip().lower()
    if strength_style not in STYLE_LABELS:
        strength_style = "hybrid_athlete" if "hybrid" in strength_style else "functional_blocks"

    race_date_str: Optional[str] = None
    raw_date = (data.get("race_date") or "").strip() if isinstance(data.get("race_date"), str) else ""
    raw_weeks = data.get("goal_weeks")

    # If user explicitly supplied goal_weeks and no explicit race_date, derive race_date from today
    if raw_date:
        try:
            parsed_d = date.fromisoformat(raw_date[:10])
            race_date_str = parsed_d.isoformat()
        except ValueError:
            race_date_str = None

    if not race_date_str and goal_race != "hybrid_fitness":
        try:
            wks = int(raw_weeks) if raw_weeks is not None else 10
        except (TypeError, ValueError):
            wks = 10
        wks = max(1, min(52, wks))
        race_date_str = (today + timedelta(weeks=wks)).isoformat()

    weeks_to_race: Optional[int] = None
    if race_date_str and goal_race != "hybrid_fitness":
        try:
            delta_days = (date.fromisoformat(race_date_str) - today).days
            weeks_to_race = max(0, int(math.ceil(delta_days / 7.0)))
        except ValueError:
            weeks_to_race = None

    if goal_race == "hybrid_fitness":
        phase = "hybrid_general"
        phase_label = "Hybrid Base & Strength"
    elif weeks_to_race is None:
        phase = "build"
        phase_label = f"{RACE_LABELS[goal_race]} · Build"
    elif weeks_to_race <= 1:
        phase = "taper"
        phase_label = f"{RACE_LABELS[goal_race]} · Race Week / Taper"
    elif weeks_to_race <= 3:
        phase = "peak"
        phase_label = f"{RACE_LABELS[goal_race]} · Peak ({weeks_to_race}w out)"
    elif weeks_to_race <= 8:
        phase = "build"
        phase_label = f"{RACE_LABELS[goal_race]} · Build ({weeks_to_race}w out)"
    else:
        phase = "base"
        phase_label = f"{RACE_LABELS[goal_race]} · Base ({weeks_to_race}w out)"

    def _clamp_int(val: Any, default: int, lo: int, hi: int) -> int:
        try:
            return max(lo, min(hi, int(val)))
        except (TypeError, ValueError):
            return default

    return {
        "goal_race": goal_race,
        "goal_label": RACE_LABELS[goal_race],
        "race_date": race_date_str,
        "goal_weeks": weeks_to_race if weeks_to_race is not None else _clamp_int(raw_weeks, 10, 1, 52),
        "weeks_to_race": weeks_to_race,
        "phase": phase,
        "phase_label": phase_label,
        "target_time": str(data.get("target_time") or "").strip()[:24],
        "strength_style": strength_style,
        "strength_style_label": STYLE_LABELS[strength_style],
        "weekly_runs_goal": _clamp_int(data.get("weekly_runs_goal"), 2, 1, 7),
        "weekly_strength_goal": _clamp_int(data.get("weekly_strength_goal"), 3, 1, 7),
        "enabled_sports": normalize_enabled_sports(data.get("enabled_sports")),
        "notes": str(data.get("notes") or "").strip()[:300],
    }


def _fmt_pace(sec_per_km: Optional[float]) -> str:
    if not sec_per_km or sec_per_km <= 0:
        return "5:15 /km"
    total = int(round(sec_per_km))
    mins, secs = divmod(total, 60)
    return f"{mins}:{secs:02d} /km"


def _parse_pace_str_to_sec(pace_str: Optional[str]) -> Optional[int]:
    if not pace_str:
        return None
    m = re.search(r"(\d{1,2}):(\d{2})", str(pace_str))
    if not m:
        return None
    mins, secs = int(m.group(1)), int(m.group(2))
    if mins < 2 or mins > 12 or secs >= 60:
        return None
    return mins * 60 + secs


def _classify_strength_focus(exercises: List[str]) -> str:
    text = " ".join(e.lower() for e in exercises)
    lower_hits = sum(
        1
        for kw in ("squat", "deadlift", "lunge", "rdl", "leg", "split", "calf", "hip thrust", "glute", "hamstring")
        if kw in text
    )
    upper_hits = sum(
        1
        for kw in ("bench", "press", "pull", "row", "push", "curl", "tricep", "dip", "fly", "shoulder", "lat")
        if kw in text
    )
    if lower_hits > 0 and upper_hits > 0:
        return "full_body"
    if lower_hits > upper_hits:
        return "lower"
    if upper_hits > lower_hits:
        return "upper"
    return "unknown"


def collect_recent_history(
    client: Optional[Garmin],
    dashboard: Dict[str, Any],
    today: date,
    enabled_sports: Optional[List[str]] = None,
) -> Dict[str, Any]:
    """Build a 10-day run/strength history AND a strict 30-day history for enabled extra sports."""
    cutoff_10d = today - timedelta(days=10)
    cutoff_30d = today - timedelta(days=30)
    enabled_list = normalize_enabled_sports(enabled_sports)

    runs: List[Dict[str, Any]] = []
    strengths: List[Dict[str, Any]] = []
    recent_extra_30d: Dict[str, List[Dict[str, Any]]] = {s: [] for s in EXTRA_SPORT_LABELS}

    activities: List[Dict[str, Any]] = []
    if client is not None:
        try:
            activities = client.get_activities(0, 60) or []
        except Exception as exc:
            logger.warning("Coach history get_activities failed: %s", exc)

    strength_sets_fetched = 0
    for act in activities:
        start_str = act.get("startTimeLocal") or ""
        try:
            act_date = date.fromisoformat(start_str[:10])
        except ValueError:
            continue
        if act_date < cutoff_30d:
            continue

        type_key = ((act.get("activityType") or {}).get("typeKey") or "").lower()
        act_name = str(act.get("activityName") or "")
        dur_min = int(round((act.get("duration") or 0.0) / 60.0))
        dist_km = round((act.get("distance") or 0.0) / 1000.0, 2)

        # Extra sports tracked across full 30-day window
        extra_key = classify_extra_sport(type_key, act_name)
        if extra_key is not None:
            recent_extra_30d[extra_key].append(
                {
                    "date": act_date.isoformat(),
                    "name": act_name or EXTRA_SPORT_LABELS[extra_key],
                    "distance_km": dist_km,
                    "duration_min": dur_min,
                    "avg_hr": int(round(act["averageHR"])) if act.get("averageHR") else None,
                    "elevation_gain_m": int(round(act["elevationGain"])) if act.get("elevationGain") else None,
                    "load": int(round(act["activityTrainingLoad"]))
                    if act.get("activityTrainingLoad") is not None
                    else None,
                }
            )

        if act_date < cutoff_10d:
            continue

        if "running" in type_key or type_key == "treadmill_running":
            pace_s = (act.get("duration") / dist_km) if dist_km > 0.2 and act.get("duration") else None
            runs.append(
                {
                    "date": act_date.isoformat(),
                    "name": act_name or "Run",
                    "distance_km": dist_km,
                    "duration_min": dur_min,
                    "pace": _fmt_pace(pace_s) if pace_s else None,
                    "avg_hr": int(round(act["averageHR"])) if act.get("averageHR") else None,
                    "aerobic_te": round(float(act["aerobicTrainingEffect"]), 1)
                    if act.get("aerobicTrainingEffect") is not None
                    else None,
                    "label": act.get("trainingEffectLabel"),
                    "load": int(round(act["activityTrainingLoad"]))
                    if act.get("activityTrainingLoad") is not None
                    else None,
                }
            )
        elif type_key == "strength_training":
            ex_names: List[str] = []
            if client is not None and act.get("activityId") and strength_sets_fetched < 2:
                strength_sets_fetched += 1
                try:
                    sets_raw = client.get_activity_exercise_sets(act["activityId"]) or {}
                    seen = set()
                    for s in sets_raw.get("exerciseSets") or []:
                        if s.get("setType") != "ACTIVE":
                            continue
                        ex_list = s.get("exercises") or []
                        if ex_list:
                            raw_name = ex_list[0].get("name") or ex_list[0].get("category") or ""
                            clean = raw_name.replace("_", " ").title()
                            if clean and clean.upper() != "UNKNOWN" and clean not in seen:
                                seen.add(clean)
                                ex_names.append(clean)
                except Exception as exc:
                    logger.debug("Strength sets lookup skipped: %s", exc)
            strengths.append(
                {
                    "date": act_date.isoformat(),
                    "name": act_name or "Strength",
                    "duration_min": dur_min,
                    "avg_hr": int(round(act["averageHR"])) if act.get("averageHR") else None,
                    "exercises": ex_names[:8],
                    "focus": _classify_strength_focus(ex_names),
                }
            )

    # Also check dashboard's cached recent_extra_activities if activity list fetch failed
    if not activities:
        for item in dashboard.get("recent_extra_activities") or []:
            if not isinstance(item, dict):
                continue
            sp = str(item.get("sport") or "").lower()
            sdate_str = str(item.get("start_time") or "")[:10]
            if sp not in EXTRA_SPORT_LABELS:
                continue
            try:
                d_obj = date.fromisoformat(sdate_str)
            except ValueError:
                continue
            if d_obj >= cutoff_30d:
                recent_extra_30d[sp].append(
                    {
                        "date": d_obj.isoformat(),
                        "name": item.get("name") or EXTRA_SPORT_LABELS[sp],
                        "distance_km": round(float(item.get("distance_meters") or 0.0) / 1000.0, 2),
                        "duration_min": int(round(float(item.get("duration_seconds") or 0.0) / 60.0)),
                        "avg_hr": item.get("avg_hr_bpm"),
                        "elevation_gain_m": item.get("elevation_gain_m"),
                        "load": None,
                    }
                )

    # Sort each extra sport list newest-first
    for sp in recent_extra_30d:
        recent_extra_30d[sp].sort(key=lambda x: x.get("date") or "", reverse=True)

    # Fallback to dashboard's last_run / last_strength if activity list was empty
    if not runs and dashboard.get("last_run"):
        lr = dashboard["last_run"]
        runs.append(
            {
                "date": (lr.get("start_time") or "")[:10],
                "name": lr.get("name") or "Run",
                "distance_km": round((lr.get("distance_meters") or 0) / 1000.0, 2),
                "duration_min": int(round((lr.get("duration_seconds") or 0) / 60.0)),
                "pace": lr.get("pace_display"),
                "avg_hr": lr.get("avg_hr_bpm"),
                "aerobic_te": lr.get("aerobic_te"),
                "label": lr.get("training_effect_label"),
            }
        )
    if not strengths and dashboard.get("last_strength"):
        ls = dashboard["last_strength"]
        ex_names = [e.get("name") for e in (ls.get("exercises") or []) if e.get("name") and e.get("name") != "Unlabeled"]
        strengths.append(
            {
                "date": (ls.get("start_time") or "")[:10],
                "name": ls.get("name") or "Strength",
                "duration_min": int(round((ls.get("duration_seconds") or 0) / 60.0)),
                "avg_hr": ls.get("avg_hr_bpm"),
                "exercises": ex_names[:8],
                "focus": _classify_strength_focus(ex_names),
            }
        )

    active_extra_sports_30d = [s for s in enabled_list if recent_extra_30d.get(s)]
    enabled_sports_status = [
        {
            "sport": s,
            "label": EXTRA_SPORT_LABELS[s],
            "sessions_30d": len(recent_extra_30d.get(s, [])),
            "last_date": recent_extra_30d[s][0]["date"] if recent_extra_30d.get(s) else None,
            "active_for_ai": bool(recent_extra_30d.get(s)),
        }
        for s in enabled_list
    ]

    return {
        "recent_runs": runs[:6],
        "recent_strengths": strengths[:5],
        "last_strength_focus": strengths[0]["focus"] if strengths else "unknown",
        "recent_extra_sports_30d": {s: recent_extra_30d[s][:5] for s in active_extra_sports_30d},
        "active_extra_sports_30d": active_extra_sports_30d,
        "enabled_sports_status": enabled_sports_status,
    }


def _get_vertex_token_and_project() -> Tuple[Optional[str], Optional[str]]:
    """Obtain an OAuth2 access token and GCP project ID via Cloud Run ADC."""
    try:
        import google.auth
        from google.auth.transport.requests import Request as GoogleAuthRequest

        creds, project_id = google.auth.default(
            scopes=["https://www.googleapis.com/auth/cloud-platform"]
        )
        project = os.getenv("VERTEX_PROJECT") or os.getenv("GOOGLE_CLOUD_PROJECT") or project_id
        if not project:
            return None, None
        creds.refresh(GoogleAuthRequest())
        return creds.token, project
    except Exception as exc:
        logger.debug("Vertex AI ADC unavailable: %s", exc)
        return None, None


def _call_gemini_json(system_prompt: str, user_prompt: str) -> Tuple[Optional[Dict[str, Any]], Optional[str]]:
    """Call Gemini (API Key first, then GCP Vertex AI via ADC on global endpoint) requesting strict JSON."""
    payload = {
        "systemInstruction": {"parts": [{"text": system_prompt}]},
        "contents": [{"role": "user", "parts": [{"text": user_prompt}]}],
        "generationConfig": {
            "temperature": 0.45,
            "maxOutputTokens": 4096,
            "responseMimeType": "application/json",
        },
    }

    # 1. Google AI Studio API key (self-hosted or explicit key)
    if GEMINI_API_KEY:
        url = f"https://generativelanguage.googleapis.com/v1beta/models/{GEMINI_MODEL}:generateContent"
        try:
            resp = requests.post(url, params={"key": GEMINI_API_KEY}, json=payload, timeout=30)
            if resp.status_code == 200:
                text = (
                    resp.json()
                    .get("candidates", [{}])[0]
                    .get("content", {})
                    .get("parts", [{}])[0]
                    .get("text", "")
                )
                parsed = _parse_json_block(text)
                if parsed:
                    return parsed, "gemini_api"
            else:
                logger.warning("Gemini API returned %s: %s", resp.status_code, resp.text[:200])
        except Exception as exc:
            logger.warning("Gemini API call failed: %s", exc)

    # 2. Vertex AI on Google Cloud Run (zero API keys — uses Cloud Run service account)
    token, project = _get_vertex_token_and_project()
    if token and project:
        models_to_try = [GEMINI_MODEL] + [m for m in VERTEX_FALLBACK_MODELS if m != GEMINI_MODEL]
        loc = VERTEX_LOCATION or "global"
        host = "aiplatform.googleapis.com" if loc == "global" else f"{loc}-aiplatform.googleapis.com"
        for model_id in models_to_try:
            url = (
                f"https://{host}/v1/projects/{project}"
                f"/locations/{loc}/publishers/google/models/{model_id}:generateContent"
            )
            for attempt in range(2):
                try:
                    resp = requests.post(
                        url,
                        headers={"Authorization": f"Bearer {token}", "Content-Type": "application/json"},
                        json=payload,
                        timeout=35,
                    )
                    if resp.status_code == 200:
                        parts = (
                            resp.json()
                            .get("candidates", [{}])[0]
                            .get("content", {})
                            .get("parts", [])
                        )
                        # Gemini 3 thinking models may return thought parts before the JSON text part
                        text = "".join(
                            p.get("text", "") for p in parts if isinstance(p, dict) and not p.get("thought")
                        )
                        parsed = _parse_json_block(text)
                        if parsed:
                            logger.info("Vertex AI Coach generated plan via %s (%s)", model_id, loc)
                            return parsed, "vertex_gemini"
                        logger.warning("Vertex AI (%s) returned unparseable JSON: %s", model_id, text[:200])
                        break
                    else:
                        logger.warning(
                            "Vertex AI (%s @ %s, try %d) returned %s: %s",
                            model_id,
                            loc,
                            attempt + 1,
                            resp.status_code,
                            resp.text[:220],
                        )
                        if resp.status_code == 401:
                            return None, None
                        if resp.status_code in (403, 429, 500, 503) and attempt == 0:
                            import time as _time
                            _time.sleep(0.5)
                            continue
                        break
                except Exception as exc:
                    logger.warning("Vertex AI (%s @ %s) call failed: %s", model_id, loc, exc)
                    break

    return None, None


def _parse_json_block(raw_text: str) -> Optional[Dict[str, Any]]:
    if not raw_text:
        return None
    cleaned = raw_text.strip()
    if cleaned.startswith("```"):
        cleaned = re.sub(r"^```(?:json)?\s*", "", cleaned)
        cleaned = re.sub(r"\s*```$", "", cleaned)
    try:
        obj = json.loads(cleaned)
        return obj if isinstance(obj, dict) else None
    except Exception:
        start = cleaned.find("{")
        end = cleaned.rfind("}")
        if start != -1 and end > start:
            try:
                obj = json.loads(cleaned[start : end + 1])
                return obj if isinstance(obj, dict) else None
            except Exception:
                return None
    return None


def _pick_recommended_modality(
    dashboard: Dict[str, Any],
    profile: Dict[str, Any],
    history: Dict[str, Any],
) -> str:
    ai = dashboard.get("ai_summary") or {}
    run_s = (ai.get("run_status") or "easy").lower()
    str_s = (ai.get("strength_status") or "light").lower()
    weekly = dashboard.get("weekly") or {}
    runs_done = int(weekly.get("runs_count") or 0)
    str_done = int(weekly.get("strength_count") or 0)
    runs_goal = int(profile.get("weekly_runs_goal") or 2)
    str_goal = int(profile.get("weekly_strength_goal") or 3)

    if run_s == "rest" and str_s == "rest":
        return "rest"
    if run_s == "rest" and str_s in ("go", "light"):
        return "strength"
    if str_s == "rest" and run_s in ("go", "easy"):
        return "run"

    # Prefer whichever weekly target is further behind, breaking ties by last session type
    run_remaining = runs_goal - runs_done
    str_remaining = str_goal - str_done
    if run_remaining > str_remaining and run_s in ("go", "easy"):
        return "run"
    if str_remaining > run_remaining and str_s in ("go", "light"):
        return "strength"

    latest = dashboard.get("latest_activity") or {}
    latest_type = (latest.get("type") or "").lower()
    if "running" in latest_type:
        return "strength"
    return "run"


def _compute_next_run_window(
    dashboard: Dict[str, Any],
    history: Dict[str, Any],
    now_dt: datetime,
) -> Tuple[str, str]:
    """Compute a realistic next run time window & ISO date from current hour, recovery, and recent sessions."""
    rdy = (dashboard.get("readiness") or {}).get("score")
    recov_h = (dashboard.get("readiness") or {}).get("recovery_hours")
    ai = dashboard.get("ai_summary") or {}
    run_verdict = (ai.get("run_status") or "go").lower()
    today = now_dt.date()

    # Check if user already ran today
    recent_runs = history.get("recent_runs") or []
    ran_today = bool(recent_runs and recent_runs[0].get("date") == today.isoformat())
    last_run_hard = bool(recent_runs and (recent_runs[0].get("aerobic_te") or 0) >= 3.5)

    # Determine minimum delay in hours before next quality/steady run
    delay_hours = 0.0
    if run_verdict == "rest" or (isinstance(recov_h, (int, float)) and recov_h >= 30):
        delay_hours = max(24.0, min(42.0, float(recov_h or 28.0) * 0.75))
    elif ran_today:
        delay_hours = 24.0 if last_run_hard else 18.0
    elif isinstance(recov_h, (int, float)) and recov_h >= 16:
        delay_hours = max(12.0, float(recov_h) * 0.6)
    elif isinstance(rdy, (int, float)) and rdy < 35:
        delay_hours = 16.0

    target_dt = now_dt + timedelta(hours=delay_hours)

    # Snap to sensible human running windows (avoid late night / 2 AM suggestions)
    if target_dt.hour >= 20:
        target_date = target_dt.date() + timedelta(days=1)
        slot = "Morning (07:00–09:00)"
    elif target_dt.hour < 6:
        target_date = target_dt.date()
        slot = "Morning (07:00–09:00)"
    elif target_dt.hour < 11:
        target_date = target_dt.date()
        slot = "Morning (07:00–10:00)" if target_date != today else "This Morning (now–11:00)"
    elif target_dt.hour < 16:
        target_date = target_dt.date()
        slot = "Late Afternoon (16:30–18:30)"
    else:
        target_date = target_dt.date()
        slot = "Evening (17:30–19:30)"

    days_diff = (target_date - today).days
    day_abbr = target_date.strftime("%a")
    if days_diff <= 0:
        day_prefix = "Today"
    elif days_diff == 1:
        day_prefix = f"Tomorrow ({day_abbr})"
    else:
        day_prefix = target_date.strftime("%a %b %d")

    return f"{day_prefix} · {slot}", target_date.isoformat()


def _build_fallback_extra_sport_workout(
    sport: str,
    dashboard: Dict[str, Any],
    history: Dict[str, Any],
    profile: Dict[str, Any],
) -> Dict[str, Any]:
    rdy = (dashboard.get("readiness") or {}).get("score")
    recov_h = (dashboard.get("readiness") or {}).get("recovery_hours")
    easy_day = (rdy is not None and rdy < 55) or (recov_h is not None and recov_h >= 20)
    sessions = (history.get("recent_extra_sports_30d") or {}).get(sport) or []
    recent_count = len(sessions)

    if sport == "bike":
        return {
            "sport": "bike",
            "sport_label": EXTRA_SPORT_LABELS["bike"],
            "title": "Low-Impact Zone 2 Spin" if easy_day else "Aerobic Endurance Ride",
            "duration_minutes": 45 if easy_day else 60,
            "intensity": "Zone 1–2 (easy)" if easy_day else "Zone 2–3 (steady)",
            "rationale": f"You logged {recent_count} ride(s) in the last 30 days. Cycling adds aerobic volume with minimal eccentric leg impact for your {profile['goal_label']}.",
            "coach_tip": "Keep cadence smooth at 85–95 rpm to flush legs without fatiguing quads.",
            "segments": [
                "10 min easy spin warm-up (Zone 1)",
                "30–40 min steady aerobic cruise (Zone 2)" if easy_day else "40 min aerobic endurance + 3×3 min tempo efforts",
                "5–10 min light high-cadence cool-down",
            ],
        }
    if sport == "swim":
        return {
            "sport": "swim",
            "sport_label": EXTRA_SPORT_LABELS["swim"],
            "title": "Recovery Pull & Technique Swim" if easy_day else "Aerobic Swim Conditioning",
            "duration_minutes": 30 if easy_day else 40,
            "intensity": "RPE 5–6 (easy)" if easy_day else "RPE 6–7 (steady)",
            "rationale": f"You logged {recent_count} swim(s) in the last 30 days. Swimming builds upper-body & lung capacity while unloading running joints completely.",
            "coach_tip": "Focus on relaxed exhale underwater and long glide per stroke.",
            "segments": [
                "200m easy choice warm-up + 4×50m drill/swim",
                "4×100m easy steady freestyle (20s rest)" if easy_day else "6×100m moderate aerobic freestyle (15–20s rest)",
                "200m easy backstroke/pull cool-down",
            ],
        }
    if sport == "hike":
        return {
            "sport": "hike",
            "sport_label": EXTRA_SPORT_LABELS["hike"],
            "title": "Easy Active Recovery Hike" if easy_day else "Endurance Trail Hike",
            "duration_minutes": 60 if easy_day else 90,
            "intensity": "Zone 1–2 (conversational)",
            "rationale": f"You logged {recent_count} hike(s) in the last 30 days. Time-on-feet hiking builds mitochondrial endurance and ankle/glute durability.",
            "coach_tip": "Keep uphill pace steady — shorten stride rather than spiking heart rate.",
            "segments": [
                "15 min relaxed flat trail warm-up",
                "35–60 min steady Zone 2 climb & rolling terrain",
                "10–15 min controlled easy descent cool-down",
            ],
        }
    # kitesurfing
    return {
        "sport": "kitesurfing",
        "sport_label": EXTRA_SPORT_LABELS["kitesurfing"],
        "title": "Controlled Cruising Session" if easy_day else "Freeride Conditioning Session",
        "duration_minutes": 60 if easy_day else 75,
        "intensity": "Moderate (core & isometric load)" if easy_day else "Active moderate–high",
        "rationale": f"You logged {recent_count} kitesurfing session(s) in the last 30 days. It trains isometric core stability and balance — count it toward aerobic/core load.",
        "coach_tip": "Stay hydrated and take short beach resets if forearms or lower back tighten up.",
        "segments": [
            "10 min dynamic shoulder, hip & core warm-up on beach",
            "40–55 min smooth upwind/downwind tacks (limit big jumps if legs feel heavy)" if easy_day else "55 min freeride session with progressive upwind runs",
            "10 min hip-flexor, lat & forearm mobility cool-down",
        ],
    }


def _build_fallback_plan(
    dashboard: Dict[str, Any],
    profile: Dict[str, Any],
    history: Dict[str, Any],
    now_dt: datetime,
) -> Dict[str, Any]:
    """Structured hybrid athlete fallback coach when Gemini is unavailable."""
    rdy = (dashboard.get("readiness") or {}).get("score")
    recov_h = (dashboard.get("readiness") or {}).get("recovery_hours")
    ts = dashboard.get("training_status") or {}
    acwr_status = (ts.get("acwr_status") or "OPTIMAL").upper()
    lf = dashboard.get("load_focus") or {}
    lf_fb = (lf.get("feedback") or "").upper()
    fitness = dashboard.get("fitness") or {}
    lt_sec = fitness.get("lt_pace_sec_per_km") or 300  # fallback 5:00/km
    ai_summary = dashboard.get("ai_summary") or {}
    run_verdict = (ai_summary.get("run_status") or "go").lower()
    str_verdict = (ai_summary.get("strength_status") or "go").lower()

    phase = profile["phase"]
    goal_label = profile["goal_label"]
    phase_label = profile["phase_label"]
    style = profile["strength_style"]
    recommended_today = _pick_recommended_modality(dashboard, profile, history)
    next_run_time, next_run_date = _compute_next_run_window(dashboard, history, now_dt)

    # Pace derivations from Garmin Lactate Threshold pace
    easy_lo = _fmt_pace(lt_sec + 55)
    easy_hi = _fmt_pace(lt_sec + 35)
    hm_pace = _fmt_pace(lt_sec + 14)
    tempo_lo = _fmt_pace(lt_sec + 12)
    tempo_hi = _fmt_pace(lt_sec + 2)
    int_lo = _fmt_pace(max(210, lt_sec - 8))
    int_hi = _fmt_pace(max(195, lt_sec - 20))

    recent_runs = history.get("recent_runs") or []
    last_run_hard = bool(recent_runs and (recent_runs[0].get("aerobic_te") or 0) >= 3.4)

    # --- Build Periodized Running Workout ---
    if run_verdict == "rest" or (recov_h is not None and recov_h >= 32) or phase == "taper":
        run_workout = {
            "title": "Shakeout & Aerobic Flush" if phase == "taper" else "Recovery Z1–Z2 Flush Run",
            "category": "recovery",
            "phase_label": phase_label,
            "duration_minutes": 30,
            "estimated_distance_km": 5.0,
            "target_pace": f"{_fmt_pace(lt_sec + 50)}–{_fmt_pace(lt_sec + 70)}",
            "target_hr_zone": "Zone 1–2",
            "rationale": f"Recovery is elevated ({int(round(recov_h or 0))}h left, readiness {rdy or '--'}). Keeping effort conversational protects legs while maintaining cadence for your {goal_label}.",
            "coach_tip": "Keep nasal breathing; cut to 20 min if heart rate drifts into Zone 3.",
            "steps": [
                {
                    "type": "warmup",
                    "label": "Easy Jog Warm-Up",
                    "duration_minutes": 5,
                    "distance_meters": None,
                    "repeats": 1,
                    "rest_seconds": 0,
                    "target_pace_min_per_km": _fmt_pace(lt_sec + 65).replace(" /km", ""),
                    "target_hr_zone": 1,
                    "notes": "Loose shoulders, light turnover",
                },
                {
                    "type": "interval",
                    "label": "Aerobic Recovery Cruise",
                    "duration_minutes": 20,
                    "distance_meters": None,
                    "repeats": 1,
                    "rest_seconds": 0,
                    "target_pace_min_per_km": _fmt_pace(lt_sec + 55).replace(" /km", ""),
                    "target_hr_zone": 2,
                    "notes": "Strictly conversational effort",
                },
                {
                    "type": "cooldown",
                    "label": "Walk + Mobility Cool-Down",
                    "duration_minutes": 5,
                    "distance_meters": None,
                    "repeats": 1,
                    "rest_seconds": 0,
                    "target_pace_min_per_km": None,
                    "target_hr_zone": 1,
                    "notes": "Calf & hip flexor stretch",
                },
            ],
        }
    elif run_verdict == "easy" or last_run_hard or lf_fb == "AEROBIC_LOW_SHORTAGE" or phase == "base":
        dur = 50 if profile["goal_race"] in ("half_marathon", "marathon") else 40
        dist = round((dur * 60.0) / (lt_sec + 45), 1)
        run_workout = {
            "title": f"{goal_label} Aerobic Base Builder (Z2)",
            "category": "easy_z2",
            "phase_label": phase_label,
            "duration_minutes": dur,
            "estimated_distance_km": dist,
            "target_pace": f"{easy_hi}–{easy_lo}",
            "target_hr_zone": "Zone 2",
            "rationale": f"Builds mitochondrial density and fills your Low Aerobic base for {phase_label} without spiking ACWR ({ts.get('load_ratio') or '--'}).",
            "coach_tip": "Finish with 4×20s relaxed strides on flat ground to sharpen mechanics.",
            "steps": [
                {
                    "type": "warmup",
                    "label": "Easy Warm-Up",
                    "duration_minutes": 8,
                    "distance_meters": None,
                    "repeats": 1,
                    "rest_seconds": 0,
                    "target_pace_min_per_km": _fmt_pace(lt_sec + 55).replace(" /km", ""),
                    "target_hr_zone": 2,
                    "notes": "Ease into rhythm",
                },
                {
                    "type": "interval",
                    "label": "Steady Zone 2 Base",
                    "duration_minutes": dur - 14,
                    "distance_meters": None,
                    "repeats": 1,
                    "rest_seconds": 0,
                    "target_pace_min_per_km": _fmt_pace(lt_sec + 42).replace(" /km", ""),
                    "target_hr_zone": 2,
                    "notes": f"Hold {easy_hi}–{easy_lo} steady",
                },
                {
                    "type": "cooldown",
                    "label": "Easy Cool-Down",
                    "duration_minutes": 6,
                    "distance_meters": None,
                    "repeats": 1,
                    "rest_seconds": 0,
                    "target_pace_min_per_km": None,
                    "target_hr_zone": 1,
                    "notes": "Bring HR below 130 bpm",
                },
            ],
        }
    elif phase in ("build", "peak") and profile["goal_race"] in ("half_marathon", "marathon", "10k"):
        # Race-specific cruise intervals / threshold session
        reps = 3 if profile["goal_race"] == "10k" else 4
        rep_min = 6 if profile["goal_race"] == "10k" else 7
        run_workout = {
            "title": f"{goal_label} Threshold Cruise ({reps}×{rep_min} min)",
            "category": "tempo",
            "phase_label": phase_label,
            "duration_minutes": 10 + reps * (rep_min + 2) + 8,
            "estimated_distance_km": round(((10 + reps * (rep_min + 2) + 8) * 60) / (lt_sec + 18), 1),
            "target_pace": f"{tempo_hi}–{tempo_lo}",
            "target_hr_zone": "Zone 3–4 (Threshold)",
            "rationale": f"Key {phase_label} session: extends lactate clearance at/near goal pace ({hm_pace}) while keeping readiness ({rdy or '--'}) and ACWR ({ts.get('load_ratio') or '--'}) in check.",
            "coach_tip": "Start rep 1 controlled at half-marathon feel; let effort build cleanly on the final rep.",
            "steps": [
                {
                    "type": "warmup",
                    "label": "Progressive Warm-Up",
                    "duration_minutes": 10,
                    "distance_meters": None,
                    "repeats": 1,
                    "rest_seconds": 0,
                    "target_pace_min_per_km": _fmt_pace(lt_sec + 50).replace(" /km", ""),
                    "target_hr_zone": 2,
                    "notes": "Easy jog + 2 short pickups",
                },
                {
                    "type": "interval",
                    "label": f"{reps}×{rep_min} min Threshold Cruise",
                    "duration_minutes": rep_min,
                    "distance_meters": None,
                    "repeats": reps,
                    "rest_seconds": 120,
                    "target_pace_min_per_km": _fmt_pace(lt_sec + 6).replace(" /km", ""),
                    "target_hr_zone": 4,
                    "notes": f"Target {tempo_hi}–{tempo_lo}, 2 min easy jog recovery",
                },
                {
                    "type": "cooldown",
                    "label": "Easy Cool-Down Jog",
                    "duration_minutes": 8,
                    "distance_meters": None,
                    "repeats": 1,
                    "rest_seconds": 0,
                    "target_pace_min_per_km": _fmt_pace(lt_sec + 60).replace(" /km", ""),
                    "target_hr_zone": 1,
                    "notes": "Flush legs gently",
                },
            ],
        }
    else:
        run_workout = {
            "title": f"{goal_label} VO2 / Aerobic Power (5×800m)",
            "category": "intervals",
            "phase_label": phase_label,
            "duration_minutes": 44,
            "estimated_distance_km": 8.0,
            "target_pace": f"{int_hi}–{int_lo}",
            "target_hr_zone": "Zone 4",
            "rationale": f"Boosts High Aerobic & VO2 capacity for {phase_label} while readiness ({rdy or '--'}) supports quality speed.",
            "coach_tip": "Run smooth and tall — never sprint rep 1 faster than rep 5.",
            "steps": [
                {
                    "type": "warmup",
                    "label": "Warm-Up Jog",
                    "duration_minutes": 10,
                    "distance_meters": None,
                    "repeats": 1,
                    "rest_seconds": 0,
                    "target_pace_min_per_km": _fmt_pace(lt_sec + 50).replace(" /km", ""),
                    "target_hr_zone": 2,
                    "notes": "Dynamic drills + strides",
                },
                {
                    "type": "interval",
                    "label": "5×800m Quality Repeats",
                    "duration_minutes": None,
                    "distance_meters": 800,
                    "repeats": 5,
                    "rest_seconds": 120,
                    "target_pace_min_per_km": _fmt_pace(max(200, lt_sec - 12)).replace(" /km", ""),
                    "target_hr_zone": 4,
                    "notes": f"Hold {int_hi}–{int_lo}, 2 min easy jog rest",
                },
                {
                    "type": "cooldown",
                    "label": "Cool-Down Jog",
                    "duration_minutes": 8,
                    "distance_meters": None,
                    "repeats": 1,
                    "rest_seconds": 0,
                    "target_pace_min_per_km": _fmt_pace(lt_sec + 60).replace(" /km", ""),
                    "target_hr_zone": 1,
                    "notes": "Relax stride and breathing",
                },
            ],
        }

    # Attach suggested next run window to every fallback run workout variant
    run_workout["next_run_time"] = next_run_time
    run_workout["next_run_date"] = next_run_date

    # --- Build Strength Workout (Functional Strength A–E vs Hybrid Athlete Strength) ---
    last_focus = history.get("last_strength_focus", "unknown")
    # Rotate away from last session AND spare legs if run was hard or recovery is high
    spare_legs = str_verdict in ("light", "rest") or last_focus == "lower" or last_run_hard
    target_focus = "Upper Push/Pull Hybrid" if spare_legs else "Lower Strength & Posterior Chain"
    rpe_target = "RPE 6.5–7 (Recovery-Adjusted)" if str_verdict in ("light", "rest") else "RPE 7.5–8.5"
    sets_mod = 3 if str_verdict in ("light", "rest") else 4

    if style == "hybrid_athlete":
        if spare_legs:
            blocks = [
                {
                    "label": "1. Warm-Up & Shoulder Prep",
                    "subtitle": "5–8 min mobility & scapular activation",
                    "exercises": [
                        {"name": "Band Pull-Apart", "sets": 2, "reps": 15, "duration_seconds": None, "rest_seconds": 30, "rpe": "Warm-up", "notes": "Control the squeeze", "garmin_query": "Band Pull Apart"},
                        {"name": "Push-Up", "sets": 2, "reps": 10, "duration_seconds": None, "rest_seconds": 45, "rpe": "Warm-up", "notes": "Crisp tempo, brace core", "garmin_query": "Push Up"},
                    ],
                },
                {
                    "label": "2. Primary Compound",
                    "subtitle": "Progressive overload · leave 1–2 RIR",
                    "exercises": [
                        {"name": "Incline Dumbbell Bench Press", "sets": sets_mod, "reps": 8, "duration_seconds": None, "rest_seconds": 120, "rpe": rpe_target, "notes": "Controlled 2s lower, strong drive", "garmin_query": "Incline Dumbbell Bench Press"},
                    ],
                },
                {
                    "label": "3. Secondary Pull Compound",
                    "subtitle": "Upper back density & posture for running",
                    "exercises": [
                        {"name": "Weighted Pull-Up", "sets": sets_mod, "reps": 8, "duration_seconds": None, "rest_seconds": 120, "rpe": rpe_target, "notes": "Full hang to chin over bar (bodyweight if fatigued)", "garmin_query": "Pull Up"},
                    ],
                },
                {
                    "label": "4. Hybrid Hypertrophy Superset",
                    "subtitle": "Time-efficient push/pull pairing",
                    "exercises": [
                        {"name": "Single-Arm Dumbbell Row", "sets": 3, "reps": 10, "duration_seconds": None, "rest_seconds": 60, "rpe": "RPE 8", "notes": "10/side, pause at hip", "garmin_query": "Dumbbell Row"},
                        {"name": "Seated Dumbbell Shoulder Press", "sets": 3, "reps": 10, "duration_seconds": None, "rest_seconds": 75, "rpe": "RPE 8", "notes": "Ribs stacked, no low-back arch", "garmin_query": "Dumbbell Shoulder Press"},
                        {"name": "Dumbbell Lateral Raise", "sets": 3, "reps": 14, "duration_seconds": None, "rest_seconds": 45, "rpe": "RPE 8", "notes": "Strict control", "garmin_query": "Lateral Raise"},
                    ],
                },
                {
                    "label": "5. Runner Core & Carries",
                    "subtitle": "Anti-rotation trunk stability for late-race form",
                    "exercises": [
                        {"name": "Farmer's Carry", "sets": 3, "reps": None, "duration_seconds": 45, "rest_seconds": 60, "rpe": "RPE 8", "notes": "Tall posture, heavy DBs/KBs", "garmin_query": "Farmers Carry"},
                        {"name": "Forearm Plank", "sets": 3, "reps": None, "duration_seconds": 45, "rest_seconds": 45, "rpe": "RPE 7.5", "notes": "Glutes & abs locked", "garmin_query": "Plank"},
                    ],
                },
            ]
        else:
            blocks = [
                {
                    "label": "1. Warm-Up & Hip Prep",
                    "subtitle": "5–8 min ankle, hip & glute activation",
                    "exercises": [
                        {"name": "Bodyweight Squat", "sets": 2, "reps": 12, "duration_seconds": None, "rest_seconds": 30, "rpe": "Warm-up", "notes": "Deep controlled pause", "garmin_query": "Bodyweight Squat"},
                        {"name": "Glute Bridge", "sets": 2, "reps": 15, "duration_seconds": None, "rest_seconds": 30, "rpe": "Warm-up", "notes": "Full hip lockout", "garmin_query": "Glute Bridge"},
                    ],
                },
                {
                    "label": "2. Primary Lower Compound",
                    "subtitle": "Strength base without frying running legs (2 RIR)",
                    "exercises": [
                        {"name": "Barbell Back Squat", "sets": sets_mod, "reps": 6, "duration_seconds": None, "rest_seconds": 150, "rpe": rpe_target, "notes": "Crisp bar speed, stop 2 reps shy of failure", "garmin_query": "Barbell Back Squat"},
                    ],
                },
                {
                    "label": "3. Posterior Chain Compound",
                    "subtitle": "Hamstring & glute durability for distance running",
                    "exercises": [
                        {"name": "Romanian Deadlift", "sets": 3, "reps": 8, "duration_seconds": None, "rest_seconds": 120, "rpe": "RPE 8", "notes": "Slow 3s eccentric, feel hamstring stretch", "garmin_query": "Romanian Deadlift"},
                    ],
                },
                {
                    "label": "4. Single-Leg & Runner Prehab",
                    "subtitle": "Unilateral balance & knee/ankle resilience",
                    "exercises": [
                        {"name": "Bulgarian Split Squat", "sets": 3, "reps": 10, "duration_seconds": None, "rest_seconds": 75, "rpe": "RPE 7.5", "notes": "10/leg, slight forward torso lean", "garmin_query": "Bulgarian Split Squat"},
                        {"name": "Standing Calf Raise", "sets": 3, "reps": 15, "duration_seconds": None, "rest_seconds": 45, "rpe": "RPE 8", "notes": "2s pause at top & bottom", "garmin_query": "Calf Raise"},
                    ],
                },
                {
                    "label": "5. Core Stability",
                    "subtitle": "Pelvic control under running fatigue",
                    "exercises": [
                        {"name": "Hanging Knee Raise", "sets": 3, "reps": 12, "duration_seconds": None, "rest_seconds": 60, "rpe": "RPE 8", "notes": "No swinging, posterior pelvic tilt", "garmin_query": "Hanging Knee Raise"},
                    ],
                },
            ]
        strength_workout = {
            "title": f"Hybrid Athlete: {target_focus}",
            "style": "hybrid_athlete",
            "style_label": STYLE_LABELS["hybrid_athlete"],
            "focus": target_focus,
            "duration_minutes": 48 if str_verdict in ("light", "rest") else 55,
            "rpe_target": rpe_target,
            "rationale": f"Rotates cleanly off your last strength focus ({last_focus}) and leaves 1–2 RIR so your legs stay sharp for your {goal_label} mileage.",
            "coach_tip": "Prioritize bar speed and crisp reps over grinding to failure — hybrid strength supports your running.",
            "blocks": blocks,
        }
    else:
        # Functional Strength A–E block progression (A / B / C1-C2 / D / optional E)
        if spare_legs:
            blocks = [
                {
                    "label": "A. Primer & Scapular Activation",
                    "subtitle": "6 min prep before heavy pressing",
                    "exercises": [
                        {"name": "Band Pull-Apart", "sets": 2, "reps": 15, "duration_seconds": None, "rest_seconds": 30, "rpe": "Primer", "notes": "Wake up upper back", "garmin_query": "Band Pull Apart"},
                        {"name": "Push-Up", "sets": 2, "reps": 8, "duration_seconds": None, "rest_seconds": 45, "rpe": "Primer", "notes": "Explosive concentric", "garmin_query": "Push Up"},
                    ],
                },
                {
                    "label": "B. Primary Strength Compound",
                    "subtitle": "Main strength lift · controlled progression",
                    "exercises": [
                        {"name": "Barbell Bench Press", "sets": sets_mod, "reps": 5, "duration_seconds": None, "rest_seconds": 150, "rpe": rpe_target, "notes": "2s controlled touch, drive explosively", "garmin_query": "Barbell Bench Press"},
                    ],
                },
                {
                    "label": "C. Secondary Superset (C1 / C2)",
                    "subtitle": "Vertical pull + overhead stability",
                    "exercises": [
                        {"name": "Pull-Up", "sets": 3, "reps": 8, "duration_seconds": None, "rest_seconds": 45, "rpe": "RPE 8", "notes": "C1 · Add belt weight if 8 feels easy", "garmin_query": "Pull Up"},
                        {"name": "Dumbbell Overhead Press", "sets": 3, "reps": 8, "duration_seconds": None, "rest_seconds": 90, "rpe": "RPE 8", "notes": "C2 · Strict press, braced trunk", "garmin_query": "Dumbbell Shoulder Press"},
                    ],
                },
                {
                    "label": "D. Functional Accessory Circuit",
                    "subtitle": "Postural back, arms & core durability",
                    "exercises": [
                        {"name": "Bent-Over Dumbbell Row", "sets": 3, "reps": 10, "duration_seconds": None, "rest_seconds": 45, "rpe": "RPE 8", "notes": "Strict pull to ribs", "garmin_query": "Dumbbell Row"},
                        {"name": "Dips", "sets": 3, "reps": 10, "duration_seconds": None, "rest_seconds": 45, "rpe": "RPE 8", "notes": "Controlled depth", "garmin_query": "Triceps Dip"},
                        {"name": "Farmer's Carry", "sets": 3, "reps": None, "duration_seconds": 40, "rest_seconds": 60, "rpe": "RPE 8", "notes": "Heavy grip & core brace", "garmin_query": "Farmers Carry"},
                    ],
                },
            ]
        else:
            blocks = [
                {
                    "label": "A. Primer & Athletic Prep",
                    "subtitle": "6 min hip mobility + CNS wake-up",
                    "exercises": [
                        {"name": "Goblet Squat", "sets": 2, "reps": 8, "duration_seconds": None, "rest_seconds": 45, "rpe": "Primer", "notes": "Open hips, pause 2s at bottom", "garmin_query": "Goblet Squat"},
                        {"name": "Box Jump", "sets": 2, "reps": 5, "duration_seconds": None, "rest_seconds": 60, "rpe": "Primer", "notes": "Snap hips, step down every rep", "garmin_query": "Box Jump"},
                    ],
                },
                {
                    "label": "B. Primary Strength Compound",
                    "subtitle": "Main lower strength lift · progressive overload",
                    "exercises": [
                        {"name": "Barbell Back Squat", "sets": sets_mod, "reps": 5, "duration_seconds": None, "rest_seconds": 150, "rpe": rpe_target, "notes": "Build to top working weight @ RPE 8", "garmin_query": "Barbell Back Squat"},
                    ],
                },
                {
                    "label": "C. Secondary Superset (C1 / C2)",
                    "subtitle": "Posterior chain + horizontal pull",
                    "exercises": [
                        {"name": "Romanian Deadlift", "sets": 3, "reps": 8, "duration_seconds": None, "rest_seconds": 45, "rpe": "RPE 8", "notes": "C1 · Hinge back, flat spine", "garmin_query": "Romanian Deadlift"},
                        {"name": "Chest-Supported Dumbbell Row", "sets": 3, "reps": 10, "duration_seconds": None, "rest_seconds": 90, "rpe": "RPE 8", "notes": "C2 · Squeeze lats cleanly", "garmin_query": "Dumbbell Row"},
                    ],
                },
                {
                    "label": "D. Unilateral & Runner Core",
                    "subtitle": "Single-leg force + anti-rotation core",
                    "exercises": [
                        {"name": "Bulgarian Split Squat", "sets": 3, "reps": 8, "duration_seconds": None, "rest_seconds": 60, "rpe": "RPE 7.5", "notes": "8/leg · knee tracks over toes", "garmin_query": "Bulgarian Split Squat"},
                        {"name": "Forearm Plank", "sets": 3, "reps": None, "duration_seconds": 45, "rest_seconds": 45, "rpe": "RPE 8", "notes": "Full-body tension", "garmin_query": "Plank"},
                    ],
                },
            ]
        # Optional E. Finisher only when readiness & ACWR are green
        if str_verdict == "go" and acwr_status not in ("HIGH", "VERY_HIGH"):
            blocks.append(
                {
                    "label": "E. Conditioning Finisher (Optional)",
                    "subtitle": "6 min EMOM · skip if prioritizing tomorrow's key run",
                    "exercises": [
                        {"name": "Kettlebell Swing", "sets": 3, "reps": 15, "duration_seconds": None, "rest_seconds": 45, "rpe": "RPE 8", "notes": "Crisp hip snap, explosive power", "garmin_query": "Kettlebell Swing"},
                    ],
                }
            )
        strength_workout = {
            "title": f"Functional Strength: {target_focus}",
            "style": "functional_blocks",
            "style_label": STYLE_LABELS["functional_blocks"],
            "focus": target_focus,
            "duration_minutes": 45 if str_verdict in ("light", "rest") else 52,
            "rpe_target": rpe_target,
            "rationale": f"Structured A–D strength progression calibrated to your readiness ({rdy or '--'}) and rotating cleanly off your last session ({last_focus}).",
            "coach_tip": "Rest full 2–2.5 min on Block B so bar speed stays sharp and quality stays high.",
            "blocks": blocks,
        }

    active_extras = history.get("active_extra_sports_30d") or []
    extra_sport_workout: Optional[Dict[str, Any]] = None
    if active_extras:
        # Prefer low-impact swim/bike on high-recovery days, else most recently logged active sport
        chosen_extra = None
        if run_verdict == "rest" or (recov_h is not None and recov_h >= 20):
            for pref in ("swim", "bike", "hike", "kitesurfing"):
                if pref in active_extras:
                    chosen_extra = pref
                    break
        if not chosen_extra:
            extra_map = history.get("recent_extra_sports_30d") or {}
            chosen_extra = max(
                active_extras,
                key=lambda s: (extra_map.get(s) or [{}])[0].get("date") or "",
            )
        extra_sport_workout = _build_fallback_extra_sport_workout(chosen_extra, dashboard, history, profile)

    overview = (
        f"Recommended today: {recommended_today.upper()} — tailored for {phase_label} "
        f"with readiness {rdy or '--'} and {int(round(recov_h or 0))}h recovery remaining."
    )
    return {
        "recommended_today": recommended_today,
        "coach_overview": overview,
        "run_workout": run_workout,
        "strength_workout": strength_workout,
        "extra_sport_workout": extra_sport_workout,
    }


def _sanitize_plan(
    raw: Dict[str, Any],
    fallback: Dict[str, Any],
    profile: Dict[str, Any],
    active_extra_sports: Optional[List[str]] = None,
) -> Dict[str, Any]:
    """Ensure AI output matches every field expected by the Android client & enforce strict 30-day extra-sport gate."""
    allowed_extras = [s for s in (active_extra_sports or []) if s in EXTRA_SPORT_LABELS]
    allowed_recs = ("run", "strength", "rest", *allowed_extras)
    rec = str(raw.get("recommended_today") or fallback["recommended_today"]).lower()
    if rec not in allowed_recs:
        rec = fallback["recommended_today"]
        if rec not in allowed_recs:
            rec = "run"

    overview = str(raw.get("coach_overview") or fallback["coach_overview"]).strip()

    # Validate run_workout
    rw = raw.get("run_workout")
    if not isinstance(rw, dict) or not isinstance(rw.get("steps"), list) or not rw.get("steps"):
        run_workout = fallback["run_workout"]
    else:
        steps = []
        for s in rw["steps"][:8]:
            if not isinstance(s, dict):
                continue
            st = str(s.get("type") or "interval").lower()
            if st not in ("warmup", "interval", "recovery", "cooldown"):
                st = "interval"
            steps.append(
                {
                    "type": st,
                    "label": str(s.get("label") or st.title())[:80],
                    "duration_minutes": float(s["duration_minutes"])
                    if isinstance(s.get("duration_minutes"), (int, float)) and s["duration_minutes"] > 0
                    else None,
                    "distance_meters": int(round(s["distance_meters"]))
                    if isinstance(s.get("distance_meters"), (int, float)) and s["distance_meters"] >= 100
                    else None,
                    "repeats": max(1, min(20, int(s.get("repeats") or 1))),
                    "rest_seconds": max(0, min(600, int(s.get("rest_seconds") or 0))),
                    "target_pace_min_per_km": str(s["target_pace_min_per_km"]).strip()[:16]
                    if s.get("target_pace_min_per_km")
                    else None,
                    "target_hr_zone": int(s["target_hr_zone"])
                    if isinstance(s.get("target_hr_zone"), (int, float)) and 1 <= int(s["target_hr_zone"]) <= 5
                    else None,
                    "notes": str(s.get("notes") or "")[:120],
                }
            )
        if not steps:
            run_workout = fallback["run_workout"]
        else:
            raw_nrd = str(rw.get("next_run_date") or "").strip()[:10]
            try:
                date.fromisoformat(raw_nrd)
                valid_nrd = raw_nrd
            except ValueError:
                valid_nrd = fallback["run_workout"]["next_run_date"]
            run_workout = {
                "title": str(rw.get("title") or fallback["run_workout"]["title"])[:80],
                "category": str(rw.get("category") or "easy_z2").lower()[:24],
                "phase_label": str(rw.get("phase_label") or profile["phase_label"])[:60],
                "next_run_time": str(rw.get("next_run_time") or fallback["run_workout"]["next_run_time"])[:64],
                "next_run_date": valid_nrd,
                "duration_minutes": max(10, min(240, int(rw.get("duration_minutes") or 40))),
                "estimated_distance_km": round(float(rw.get("estimated_distance_km") or 6.0), 1),
                "target_pace": str(rw.get("target_pace") or fallback["run_workout"]["target_pace"])[:32],
                "target_hr_zone": str(rw.get("target_hr_zone") or "Zone 2")[:32],
                "rationale": str(rw.get("rationale") or fallback["run_workout"]["rationale"])[:260],
                "coach_tip": str(rw.get("coach_tip") or fallback["run_workout"]["coach_tip"])[:180],
                "steps": steps,
            }

    # Validate strength_workout
    sw = raw.get("strength_workout")
    if not isinstance(sw, dict) or not isinstance(sw.get("blocks"), list) or not sw.get("blocks"):
        strength_workout = fallback["strength_workout"]
    else:
        blocks = []
        for b in sw["blocks"][:6]:
            if not isinstance(b, dict) or not isinstance(b.get("exercises"), list):
                continue
            exs = []
            for e in b["exercises"][:6]:
                if not isinstance(e, dict) or not e.get("name"):
                    continue
                reps = e.get("reps")
                dur_s = e.get("duration_seconds")
                exs.append(
                    {
                        "name": str(e["name"]).strip()[:64],
                        "sets": max(1, min(10, int(e.get("sets") or 3))),
                        "reps": int(reps) if isinstance(reps, (int, float)) and reps > 0 else None,
                        "duration_seconds": int(dur_s)
                        if isinstance(dur_s, (int, float)) and dur_s > 0
                        else None,
                        "rest_seconds": max(15, min(300, int(e.get("rest_seconds") or 60))),
                        "rpe": str(e.get("rpe") or "RPE 8")[:24],
                        "notes": str(e.get("notes") or "")[:120],
                        "garmin_query": str(e.get("garmin_query") or e["name"]).strip()[:64],
                    }
                )
            if exs:
                blocks.append(
                    {
                        "label": str(b.get("label") or "Strength Block")[:64],
                        "subtitle": str(b.get("subtitle") or "")[:100],
                        "exercises": exs,
                    }
                )
        if not blocks:
            strength_workout = fallback["strength_workout"]
        else:
            style_key = profile["strength_style"]
            strength_workout = {
                "title": str(sw.get("title") or fallback["strength_workout"]["title"])[:80],
                "style": style_key,
                "style_label": STYLE_LABELS[style_key],
                "focus": str(sw.get("focus") or fallback["strength_workout"]["focus"])[:60],
                "duration_minutes": max(20, min(120, int(sw.get("duration_minutes") or 50))),
                "rpe_target": str(sw.get("rpe_target") or "RPE 7.5–8.5")[:32],
                "rationale": str(sw.get("rationale") or fallback["strength_workout"]["rationale"])[:260],
                "coach_tip": str(sw.get("coach_tip") or fallback["strength_workout"]["coach_tip"])[:180],
                "blocks": blocks,
            }

    # Hard server-side 30-day gate for optional extra sports
    extra_sport_workout: Optional[Dict[str, Any]] = None
    if allowed_extras:
        ew = raw.get("extra_sport_workout")
        fb_ew = fallback.get("extra_sport_workout")
        if isinstance(ew, dict) and str(ew.get("sport") or "").lower() in allowed_extras:
            sp_key = str(ew["sport"]).lower()
            segs = [str(x).strip()[:140] for x in (ew.get("segments") or []) if str(x).strip()][:6]
            if not segs and isinstance(fb_ew, dict):
                segs = list(fb_ew.get("segments") or [])
            extra_sport_workout = {
                "sport": sp_key,
                "sport_label": EXTRA_SPORT_LABELS[sp_key],
                "title": str(ew.get("title") or (fb_ew or {}).get("title") or EXTRA_SPORT_LABELS[sp_key])[:80],
                "duration_minutes": max(15, min(300, int(ew.get("duration_minutes") or (fb_ew or {}).get("duration_minutes") or 45))),
                "intensity": str(ew.get("intensity") or (fb_ew or {}).get("intensity") or "Zone 2")[:48],
                "rationale": str(ew.get("rationale") or (fb_ew or {}).get("rationale") or "")[:260],
                "coach_tip": str(ew.get("coach_tip") or (fb_ew or {}).get("coach_tip") or "")[:180],
                "segments": segs,
            }
        elif isinstance(fb_ew, dict) and str(fb_ew.get("sport") or "").lower() in allowed_extras:
            extra_sport_workout = fb_ew

    return {
        "recommended_today": rec,
        "coach_overview": overview[:260],
        "run_workout": run_workout,
        "strength_workout": strength_workout,
        "extra_sport_workout": extra_sport_workout,
    }


def generate_coach_plan(
    dashboard: Dict[str, Any],
    profile_raw: Optional[Dict[str, Any]],
    client: Optional[Garmin],
    now_dt: datetime,
) -> Dict[str, Any]:
    today = now_dt.date()
    profile = normalize_training_profile(profile_raw, today=today)
    history = collect_recent_history(client, dashboard, today, enabled_sports=profile.get("enabled_sports"))
    active_extras = history.get("active_extra_sports_30d") or []
    fallback = _build_fallback_plan(dashboard, profile, history, now_dt)
    suggested_nrt = fallback["run_workout"]["next_run_time"]
    suggested_nrd = fallback["run_workout"]["next_run_date"]

    style_desc = (
        "Functional Strength (A–E block format): structured blocks labeled 'A. Primer & Mobility', "
        "'B. Primary Strength Compound' (4x4-6 @ RPE 7.5-8.5, 150s rest), 'C. Secondary Superset (C1/C2)' "
        "(3x8-10 paired lifts), 'D. Hybrid Accessories & Core' (3x10-12 unilateral/posterior/carry), and "
        "optional 'E. Conditioning Finisher' ONLY when readiness is good and ACWR is not high."
        if profile["strength_style"] == "functional_blocks"
        else "Hybrid Athlete Strength format: purposeful concurrent lifting built to coexist with distance running: "
        "'1. Warm-Up & Activation', '2. Primary Compound Lift' (4x6-8 leaving 1-2 RIR so legs survive running), "
        "'3. Secondary Compound' (3x8-10), '4. Hypertrophy Superset Block' (3x10-15), and '5. Runner Prehab & Core Carries'."
    )

    system_prompt = (
        "You are an elite hybrid athlete & running coach (combining structured marathon/half-marathon "
        "periodization with functional A–E strength progression and concurrent hybrid athlete lifting). "
        "You receive live Garmin biometrics, the athlete's last 10 days of running & strength sessions, "
        "and their race goal. Return ONLY valid JSON matching the exact requested schema — no markdown."
    )

    context_brief = {
        "today": today.isoformat(),
        "current_local_time": now_dt.strftime("%A %Y-%m-%d %H:%M"),
        "baseline_next_run_window": {"time": suggested_nrt, "date": suggested_nrd},
        "training_profile": profile,
        "readiness": {
            "score": (dashboard.get("readiness") or {}).get("score"),
            "level": (dashboard.get("readiness") or {}).get("level"),
            "recovery_hours": (dashboard.get("readiness") or {}).get("recovery_hours"),
        },
        "training_status": dashboard.get("training_status"),
        "load_focus": dashboard.get("load_focus"),
        "fitness": {
            "vo2_max": (dashboard.get("fitness") or {}).get("vo2_max"),
            "lt_pace": (dashboard.get("fitness") or {}).get("lt_pace_display"),
            "lt_hr_bpm": (dashboard.get("fitness") or {}).get("lt_hr_bpm"),
            "race_predictions": (dashboard.get("fitness") or {}).get("race_predictions"),
        },
        "sensors": {
            "body_battery": (dashboard.get("sensors") or {}).get("body_battery"),
            "resting_hr": (dashboard.get("sensors") or {}).get("resting_hr"),
            "stress_avg": (dashboard.get("sensors") or {}).get("stress_avg"),
        },
        "recovery_details": dashboard.get("recovery_details"),
        "weekly": dashboard.get("weekly"),
        "recent_history": history,
        "active_extra_sports_30d": active_extras,
        "recent_extra_sports_30d": history.get("recent_extra_sports_30d") or {},
    }

    extra_schema = (
        {
            "sport": "|".join(active_extras),
            "sport_label": "Cycling | Hiking | Swimming | Kitesurfing",
            "title": "short extra sport session title",
            "duration_minutes": 45,
            "intensity": "e.g. Zone 2 (easy)",
            "rationale": "1-2 sentences tying to recent 30d sessions & recovery.",
            "coach_tip": "1 crisp execution cue.",
            "segments": ["Warm-up step", "Main set step", "Cool-down step"],
        }
        if active_extras
        else None
    )

    rec_choices = " | ".join(["run", "strength", "rest", *active_extras])
    schema_hint = {
        "recommended_today": rec_choices,
        "coach_overview": "2 crisp sentences explaining what to do today based on stats, last week's sessions, and race goal.",
        "run_workout": {
            "title": "short workout name",
            "category": "easy_z2 | tempo | intervals | long_run | recovery",
            "phase_label": profile["phase_label"],
            "next_run_time": suggested_nrt,
            "next_run_date": suggested_nrd,
            "duration_minutes": 45,
            "estimated_distance_km": 8.0,
            "target_pace": "5:10–5:25 /km",
            "target_hr_zone": "Zone 2",
            "rationale": "1-2 sentences tying to race phase, weeks left, Load Focus, and recent runs.",
            "coach_tip": "1 short actionable execution cue.",
            "steps": [
                {
                    "type": "warmup | interval | recovery | cooldown",
                    "label": "step name",
                    "duration_minutes": 10,
                    "distance_meters": None,
                    "repeats": 1,
                    "rest_seconds": 0,
                    "target_pace_min_per_km": "5:20",
                    "target_hr_zone": 2,
                    "notes": "short cue",
                }
            ],
        },
        "strength_workout": {
            "title": "short strength workout title",
            "focus": "e.g. Upper Push/Pull Hybrid or Lower Power & Posterior Chain",
            "duration_minutes": 50,
            "rpe_target": "RPE 7.5–8.5",
            "rationale": "1-2 sentences tying to last strength session muscle groups, running legs, and readiness.",
            "coach_tip": "1 short cue.",
            "blocks": [
                {
                    "label": "Block title",
                    "subtitle": "short block intent",
                    "exercises": [
                        {
                            "name": "Standard gym exercise name",
                            "sets": 4,
                            "reps": 6,
                            "duration_seconds": None,
                            "rest_seconds": 120,
                            "rpe": "RPE 8",
                            "notes": "short form/tempo cue",
                            "garmin_query": "Standard Garmin exercise name e.g. Barbell Back Squat",
                        }
                    ],
                }
            ],
        },
        "extra_sport_workout": extra_schema,
    }

    extra_rule = (
        f"5. Extra sport rule (STRICT 30-DAY GATE): Only recommend an extra sport (bike, hike, swim, kitesurfing) if it appears in active_extra_sports_30d ({active_extras}). "
        + (
            f"Since active_extra_sports_30d is non-empty, include an 'extra_sport_workout' choosing one sport from {active_extras}.\n"
            if active_extras
            else "Since active_extra_sports_30d is EMPTY, set 'extra_sport_workout' to null and NEVER recommend bike, hike, swim, or kitesurfing.\n"
        )
    )

    user_prompt = (
        f"Generate BOTH today's best Running workout and today's best Strength workout for this athlete.\n"
        f"Strength format required: {style_desc}\n"
        f"Rules:\n"
        f"1. Calibrate running pace directly from the athlete's Garmin LT pace & HR, race goal ({profile['goal_label']}, "
        f"{profile['weeks_to_race']} weeks out, target time '{profile['target_time'] or 'auto'}'), and Load Focus gaps. "
        f"Also suggest the ideal next_run_time (human-readable day + time window, e.g. '{suggested_nrt}') and matching next_run_date ('YYYY-MM-DD') based on current local time ({now_dt.strftime('%A %H:%M')}), recovery_hours, and last run.\n"
        f"2. Rotate strength muscle focus away from their last strength session ({history['last_strength_focus']}), "
        f"and reduce volume/RPE or favor Upper Body if recovery_hours >= 24 or they ran hard recently.\n"
        f"3. Every run step must specify either duration_minutes OR distance_meters (never both null), and if it is a repeated interval set repeats > 1 with rest_seconds.\n"
        f"4. Every strength exercise must specify sets AND either reps OR duration_seconds (for planks/carries), plus standard exercise names for Garmin watch sync.\n"
        f"{extra_rule}"
        f"6. Return ONLY JSON matching this structure:\n{json.dumps(schema_hint)}\n\n"
        f"Athlete Data:\n{json.dumps(context_brief)}"
    )

    ai_raw, source = _call_gemini_json(system_prompt, user_prompt)
    if ai_raw:
        plan_core = _sanitize_plan(ai_raw, fallback, profile, active_extra_sports=active_extras)
    else:
        plan_core = fallback
        source = "coach_engine"

    return {
        "generated_at": now_dt.isoformat(timespec="seconds"),
        "date": today.isoformat(),
        "source": source,
        "training_profile": profile,
        "enabled_sports_status": history.get("enabled_sports_status") or [],
        "recent_sessions_count": {
            "runs_10d": len(history["recent_runs"]),
            "strength_10d": len(history["recent_strengths"]),
            "extra_30d": sum(len(v) for v in (history.get("recent_extra_sports_30d") or {}).values()),
        },
        **plan_core,
    }


def _apply_fallback_refinement(
    current_plan: Dict[str, Any],
    feedback: str,
    target: str,
    now_dt: datetime,
) -> Dict[str, Any]:
    """Deterministic fallback adjustments when LLM is unavailable."""
    import copy

    updated = copy.deepcopy(current_plan)
    fb_low = feedback.lower()
    run_w = updated.get("run_workout") or {}
    str_w = updated.get("strength_workout") or {}

    # Detect explicit target duration like "30 min" or "35m"
    m_dur = re.search(r"\b(\d{2,3})\s*(?:min|mins|minutes|m)\b", fb_low)
    req_min = int(m_dur.group(1)) if m_dur else None

    if target in ("run", "both") or any(k in fb_low for k in ("run", "pace", "km", "tempo", "interval", "morning", "evening", "tomorrow")):
        if req_min and 15 <= req_min <= 180:
            old_dur = max(15, int(run_w.get("duration_minutes") or 40))
            ratio = req_min / float(old_dur)
            run_w["duration_minutes"] = req_min
            if run_w.get("estimated_distance_km"):
                run_w["estimated_distance_km"] = round(max(2.0, float(run_w["estimated_distance_km"]) * ratio), 1)
            for s in run_w.get("steps") or []:
                if s.get("duration_minutes") and s.get("type") == "interval":
                    s["duration_minutes"] = max(5, int(round(float(s["duration_minutes"]) * ratio)))
        elif "shorter" in fb_low or "short" in fb_low or "less" in fb_low:
            old_dur = max(20, int(run_w.get("duration_minutes") or 40))
            new_dur = max(20, int(round(old_dur * 0.72)))
            run_w["duration_minutes"] = new_dur
            if run_w.get("estimated_distance_km"):
                run_w["estimated_distance_km"] = round(max(3.0, float(run_w["estimated_distance_km"]) * 0.72), 1)
        elif "longer" in fb_low or "more" in fb_low:
            old_dur = int(run_w.get("duration_minutes") or 40)
            run_w["duration_minutes"] = min(150, int(round(old_dur * 1.25)))
            if run_w.get("estimated_distance_km"):
                run_w["estimated_distance_km"] = round(float(run_w["estimated_distance_km"]) * 1.25, 1)

        if any(k in fb_low for k in ("easier", "easy", "recovery", "z2", "zone 2", "tired", "sore")):
            run_w["category"] = "easy_z2"
            run_w["target_hr_zone"] = "Zone 2"
            run_w["title"] = f"Easy Adjusted Run ({run_w.get('duration_minutes', 35)} min)"

        today = now_dt.date()
        if "tomorrow" in fb_low:
            tdate = today + timedelta(days=1)
            slot = "Evening (17:30–19:30)" if "evening" in fb_low else ("Afternoon (16:00–18:00)" if "afternoon" in fb_low else "Morning (07:00–09:00)")
            run_w["next_run_date"] = tdate.isoformat()
            run_w["next_run_time"] = f"Tomorrow ({tdate.strftime('%a')}) · {slot}"
        elif "evening" in fb_low:
            run_w["next_run_time"] = re.sub(r"·.*$", "· Evening (17:30–19:30)", str(run_w.get("next_run_time") or "Today · Evening (17:30–19:30)"))
        elif "morning" in fb_low:
            run_w["next_run_time"] = re.sub(r"·.*$", "· Morning (07:00–09:00)", str(run_w.get("next_run_time") or "Tomorrow · Morning (07:00–09:00)"))
        run_w["rationale"] = f"Adjusted per your note (\"{feedback[:90]}\"). " + str(run_w.get("rationale") or "")

    if target in ("strength", "both") or any(k in fb_low for k in ("strength", "lift", "upper", "lower", "leg", "dumbbell", "bench", "squat", "bodyweight", "gym")):
        if req_min and 20 <= req_min <= 90:
            str_w["duration_minutes"] = req_min
        if "shorter" in fb_low or "short" in fb_low or (req_min and req_min <= 35):
            str_w["duration_minutes"] = req_min or 30
            if isinstance(str_w.get("blocks"), list) and len(str_w["blocks"]) > 3:
                str_w["blocks"] = str_w["blocks"][:3]
            for b in str_w.get("blocks") or []:
                for e in b.get("exercises") or []:
                    e["sets"] = max(2, int(e.get("sets") or 3) - 1)
        if any(k in fb_low for k in ("easier", "light", "tired", "sore", "recovery")):
            str_w["rpe_target"] = "RPE 6.5–7 (Lighter)"
            for b in str_w.get("blocks") or []:
                for e in b.get("exercises") or []:
                    if e.get("rpe") and "warm" not in e["rpe"].lower() and "primer" not in e["rpe"].lower():
                        e["rpe"] = "RPE 6.5–7"
        if "dumbbell" in fb_low or "db " in fb_low:
            for b in str_w.get("blocks") or []:
                for e in b.get("exercises") or []:
                    if "barbell" in (e.get("name") or "").lower():
                        e["name"] = re.sub(r"(?i)barbell", "Dumbbell", e["name"])
                        e["garmin_query"] = e["name"]
        str_w["rationale"] = f"Adjusted per your note (\"{feedback[:90]}\"). " + str(str_w.get("rationale") or "")

    updated["run_workout"] = run_w
    updated["strength_workout"] = str_w
    updated["coach_overview"] = f"Updated plan for \"{feedback[:100]}\". " + str(updated.get("coach_overview") or "")[:140]
    return updated


def refine_coach_plan(
    current_plan: Dict[str, Any],
    feedback: str,
    target: str,
    dashboard: Dict[str, Any],
    profile_raw: Optional[Dict[str, Any]],
    now_dt: datetime,
) -> Dict[str, Any]:
    """Refine an existing Coach plan based on a user's natural-language correction prompt."""
    today = now_dt.date()
    profile = normalize_training_profile(profile_raw or current_plan.get("training_profile"), today=today)
    clean_feedback = feedback.strip()[:400]
    clean_target = target.strip().lower() if target else "both"
    if clean_target not in ("run", "strength", "extra", "both"):
        clean_target = "both"

    existing_status = current_plan.get("enabled_sports_status") or []
    active_extras = [
        str(item.get("sport")).lower()
        for item in existing_status
        if isinstance(item, dict) and item.get("active_for_ai") and item.get("sport") in EXTRA_SPORT_LABELS
    ]
    if not active_extras and isinstance(current_plan.get("extra_sport_workout"), dict):
        ew_sp = str(current_plan["extra_sport_workout"].get("sport") or "").lower()
        if ew_sp in EXTRA_SPORT_LABELS and ew_sp in (profile.get("enabled_sports") or []):
            active_extras = [ew_sp]

    fallback_refined = _apply_fallback_refinement(current_plan, clean_feedback, clean_target, now_dt)

    system_prompt = (
        "You are an elite hybrid athlete & running coach refining today's already-generated workout plan "
        "based on the athlete's specific correction request. Keep everything they already liked, and "
        "precisely apply their requested changes while preserving Garmin watch compatibility (valid exercise "
        "names, durations/distances, sets/reps, rest_seconds, next_run_time, next_run_date). "
        "Return ONLY valid JSON matching the exact schema of the current plan — no markdown."
    )

    plan_payload: Dict[str, Any] = {
        "recommended_today": current_plan.get("recommended_today"),
        "coach_overview": current_plan.get("coach_overview"),
        "run_workout": current_plan.get("run_workout"),
        "strength_workout": current_plan.get("strength_workout"),
    }
    if active_extras:
        plan_payload["extra_sport_workout"] = current_plan.get("extra_sport_workout")

    user_prompt = (
        f"Current local time: {now_dt.strftime('%A %Y-%m-%d %H:%M')}\n"
        f"Focused tab / workout being viewed: {clean_target}\n"
        f"Athlete correction prompt: \"{clean_feedback}\"\n\n"
        f"Rules:\n"
        f"1. Modify the plan to directly satisfy the athlete's correction while keeping the rest of the plan coherent.\n"
        f"2. If focused tab is '{clean_target}' and the correction doesn't mention the other modality, keep the other workouts unchanged.\n"
        f"3. Respect the strength format ({profile['strength_style_label']}) and race goal ({profile['phase_label']}).\n"
        f"4. Keep next_run_time (human readable) and next_run_date ('YYYY-MM-DD') accurate if timing changed.\n"
        f"5. Extra sport 30-day rule: active_extra_sports_30d={active_extras}. Never recommend an extra sport outside that list.\n"
        f"6. Update coach_overview briefly to acknowledge the tweak.\n\n"
        f"Current Plan JSON:\n{json.dumps(plan_payload)}\n\n"
        f"Key Live Stats:\n{json.dumps({'readiness': dashboard.get('readiness'), 'training_status': dashboard.get('training_status'), 'lt_pace': (dashboard.get('fitness') or {}).get('lt_pace_display')})}"
    )

    ai_raw, source = _call_gemini_json(system_prompt, user_prompt)
    if ai_raw:
        plan_core = _sanitize_plan(ai_raw, fallback_refined, profile, active_extra_sports=active_extras)
    else:
        plan_core = {
            "recommended_today": fallback_refined.get("recommended_today", "run"),
            "coach_overview": fallback_refined.get("coach_overview", ""),
            "run_workout": fallback_refined.get("run_workout"),
            "strength_workout": fallback_refined.get("strength_workout"),
            "extra_sport_workout": fallback_refined.get("extra_sport_workout") if active_extras else None,
        }
        source = "coach_engine"

    return {
        "generated_at": now_dt.isoformat(timespec="seconds"),
        "date": today.isoformat(),
        "source": source,
        "training_profile": profile,
        "enabled_sports_status": existing_status,
        "last_refinement": clean_feedback,
        "recent_sessions_count": current_plan.get("recent_sessions_count") or {},
        **plan_core,
    }


# ---------------------------------------------------------------------------
# Garmin Connect Workout Upload & Calendar Scheduling
# ---------------------------------------------------------------------------

_EXERCISE_ALIASES: Dict[str, Tuple[str, str]] = {
    "back squat": ("SQUAT", "BARBELL_BACK_SQUAT"),
    "barbell back squat": ("SQUAT", "BARBELL_BACK_SQUAT"),
    "squat": ("SQUAT", "BARBELL_BACK_SQUAT"),
    "front squat": ("SQUAT", "BARBELL_FRONT_SQUAT"),
    "goblet squat": ("SQUAT", "GOBLET_SQUAT"),
    "bodyweight squat": ("SQUAT", "SQUAT"),
    "bulgarian split squat": ("LUNGE", "DUMBBELL_BULGARIAN_SPLIT_SQUAT"),
    "split squat": ("LUNGE", "DUMBBELL_BULGARIAN_SPLIT_SQUAT"),
    "lunge": ("LUNGE", "DUMBBELL_LUNGE"),
    "walking lunge": ("LUNGE", "WALKING_LUNGE"),
    "deadlift": ("DEADLIFT", "BARBELL_DEADLIFT"),
    "barbell deadlift": ("DEADLIFT", "BARBELL_DEADLIFT"),
    "romanian deadlift": ("DEADLIFT", "BARBELL_STRAIGHT_LEG_DEADLIFT"),
    "rdl": ("DEADLIFT", "BARBELL_STRAIGHT_LEG_DEADLIFT"),
    "dumbbell rdl": ("DEADLIFT", "DUMBBELL_STRAIGHT_LEG_DEADLIFT"),
    "hip thrust": ("HIP_RAISE", "BARBELL_HIP_THRUST_ON_FLOOR"),
    "glute bridge": ("HIP_RAISE", "HIP_RAISE"),
    "bench press": ("BENCH_PRESS", "BARBELL_BENCH_PRESS"),
    "barbell bench press": ("BENCH_PRESS", "BARBELL_BENCH_PRESS"),
    "dumbbell bench press": ("BENCH_PRESS", "DUMBBELL_BENCH_PRESS"),
    "incline dumbbell bench press": ("BENCH_PRESS", "INCLINE_DUMBBELL_BENCH_PRESS"),
    "incline bench press": ("BENCH_PRESS", "INCLINE_BARBELL_BENCH_PRESS"),
    "push-up": ("PUSH_UP", "PUSH_UP"),
    "push up": ("PUSH_UP", "PUSH_UP"),
    "pull-up": ("PULL_UP", "PULL_UP"),
    "pull up": ("PULL_UP", "PULL_UP"),
    "weighted pull-up": ("PULL_UP", "WEIGHTED_PULL_UP"),
    "chin-up": ("PULL_UP", "CHIN_UP"),
    "lat pulldown": ("PULL_UP", "LAT_PULLDOWN"),
    "dumbbell row": ("ROW", "ONE_ARM_BENT_OVER_ROW"),
    "single-arm dumbbell row": ("ROW", "ONE_ARM_BENT_OVER_ROW"),
    "bent-over dumbbell row": ("ROW", "DUMBBELL_ROW"),
    "barbell row": ("ROW", "REVERSE_GRIP_BARBELL_ROW"),
    "chest-supported dumbbell row": ("ROW", "DUMBBELL_ROW"),
    "overhead press": ("SHOULDER_PRESS", "BARBELL_SHOULDER_PRESS"),
    "strict press": ("SHOULDER_PRESS", "BARBELL_SHOULDER_PRESS"),
    "shoulder press": ("SHOULDER_PRESS", "DUMBBELL_SHOULDER_PRESS"),
    "dumbbell shoulder press": ("SHOULDER_PRESS", "DUMBBELL_SHOULDER_PRESS"),
    "seated dumbbell shoulder press": ("SHOULDER_PRESS", "SEATED_DUMBBELL_SHOULDER_PRESS"),
    "dumbbell overhead press": ("SHOULDER_PRESS", "DUMBBELL_SHOULDER_PRESS"),
    "lateral raise": ("LATERAL_RAISE", "DUMBBELL_LATERAL_RAISE"),
    "dumbbell lateral raise": ("LATERAL_RAISE", "DUMBBELL_LATERAL_RAISE"),
    "face pull": ("ROW", "FACE_PULL"),
    "band pull-apart": ("LATERAL_RAISE", "BAND_PULL_APART"),
    "dips": ("TRICEPS_EXTENSION", "TRICEPS_DIP"),
    "tricep dip": ("TRICEPS_EXTENSION", "TRICEPS_DIP"),
    "bicep curl": ("CURL", "DUMBBELL_BICEPS_CURL"),
    "hammer curl": ("CURL", "ALTERNATING_DUMBBELL_BICEPS_CURL"),
    "calf raise": ("CALF_RAISE", "STANDING_CALF_RAISE"),
    "standing calf raise": ("CALF_RAISE", "STANDING_CALF_RAISE"),
    "plank": ("PLANK", "PLANK"),
    "forearm plank": ("PLANK", "PLANK"),
    "side plank": ("PLANK", "SIDE_PLANK"),
    "farmer's carry": ("CARRY", "FARMERS_CARRY"),
    "farmers carry": ("CARRY", "FARMERS_CARRY"),
    "kettlebell swing": ("HIP_SWING", "SINGLE_ARM_KETTLEBELL_SWING"),
    "box jump": ("PLYO", "BOX_JUMP"),
    "hanging knee raise": ("LEG_RAISE", "HANGING_KNEE_RAISE"),
    "hanging leg raise": ("LEG_RAISE", "HANGING_LEG_RAISE"),
    "dead bug": ("CORE", "DEAD_BUG"),
    "russian twist": ("CRUNCH", "RUSSIAN_TWIST"),
}


def _resolve_garmin_exercise(name: str, query: Optional[str] = None) -> Tuple[str, str]:
    """Map an arbitrary exercise name to a Garmin-Connect-verified (category, exerciseName)."""
    candidates = [c.strip() for c in (query, name) if c and c.strip()]
    for c in candidates:
        low = re.sub(r"\s+", " ", c.lower().replace("-", " ")).strip()
        if low in _EXERCISE_ALIASES:
            cat, ex = _EXERCISE_ALIASES[low]
            # Verify against garminconnect catalog so Garmin never rejects with 400
            if cat in garmin_exercises.CATEGORIES:
                matches = [
                    e for e in garmin_exercises.EXERCISES
                    if e["category"] == cat and e["exercise"] == ex
                ]
                if matches:
                    return cat, ex
                return cat, ""

        exact = garmin_exercises.resolve(c)
        if exact:
            return exact["category"], exact["exercise"]

        found = garmin_exercises.find(c)
        if found:
            return found[0]["category"], found[0]["exercise"]

    # Token overlap search across Garmin's 1,830 verified exercises
    tokens = [t for t in re.split(r"[^a-z0-9]+", (candidates[0] if candidates else "").lower()) if len(t) >= 3]
    best_score = 0
    best_entry = None
    if tokens:
        for entry in garmin_exercises.EXERCISES:
            hay = entry["display_name"].lower()
            score = sum(1 for t in tokens if t in hay)
            if score > best_score:
                best_score = score
                best_entry = entry
    if best_entry and best_score >= max(1, len(tokens) - 1):
        return best_entry["category"], best_entry["exercise"]

    return "TOTAL_BODY", ""


def _queue_workout_to_watch(
    client: Garmin,
    workout_id: int,
    workout_name: str,
    cached_device: Optional[Tuple[Optional[int], Optional[str]]] = None,
) -> Tuple[bool, Optional[int], Optional[str]]:
    """Queue a priority-1 FIT workout directly to the watch without redundant round-trips."""
    dev_id: Optional[int] = None
    dev_name: Optional[str] = None
    if cached_device is not None:
        raw_id, raw_name = cached_device
        if raw_id is not None:
            try:
                dev_id = int(raw_id)
            except (TypeError, ValueError):
                dev_id = None
        dev_name = raw_name

    if dev_id is None:
        try:
            last_dev = client.get_device_last_used() or {}
            raw_id = last_dev.get("userDeviceId")
            if raw_id is not None:
                dev_id = int(raw_id)
            dev_name = last_dev.get("lastUsedDeviceName") or dev_name
        except Exception as exc:
            logger.info("get_device_last_used failed while queueing workout %s: %s", workout_id, exc)

    if dev_id is not None:
        try:
            payload = [
                {
                    "deviceId": int(dev_id),
                    "messageUrl": f"workout-service/workout/FIT/{int(workout_id)}",
                    "messageType": "workouts",
                    "groupName": None,
                    "messageName": workout_name[:75],
                    "priority": 1,
                    "fileType": "FIT",
                    "metaDataId": int(workout_id),
                }
            ]
            client.client.post("connectapi", client.garmin_connect_devicemessage_url, json=payload, api=True)
            return True, dev_id, dev_name
        except Exception as exc:
            logger.warning("Direct watch queue failed for workout %s on device %s: %s", workout_id, dev_id, exc)

    try:
        client.send_scheduled_workouts_to_devices()
        return True, dev_id, dev_name
    except Exception as exc:
        logger.warning("Fallback send_scheduled_workouts_to_devices failed for workout %s: %s", workout_id, exc)
        return False, dev_id, dev_name


def push_run_workout_to_garmin(
    client: Garmin,
    run_workout: Dict[str, Any],
    schedule_date: str,
    cached_device: Optional[Tuple[Optional[int], Optional[str]]] = None,
) -> Dict[str, Any]:
    """Convert a suggested running workout to Garmin RunningWorkout, upload & schedule it."""
    steps_raw = run_workout.get("steps") or []
    workout_steps = []
    order = 1
    total_est_secs = 0

    for s in steps_raw:
        stype = (s.get("type") or "interval").lower()
        repeats = max(1, int(s.get("repeats") or 1))
        rest_s = max(0, int(s.get("rest_seconds") or 0))
        dur_min = s.get("duration_minutes")
        dist_m = s.get("distance_meters")
        dur_s = float(dur_min * 60.0) if isinstance(dur_min, (int, float)) and dur_min > 0 else None
        dist_val = float(dist_m) if isinstance(dist_m, (int, float)) and dist_m >= 100 else None

        # Determine Garmin target (prefer PaceTarget if parseable, else HeartRateZoneTarget)
        target = None
        pace_sec = _parse_pace_str_to_sec(s.get("target_pace_min_per_km"))
        hr_zone = s.get("target_hr_zone")
        if pace_sec and stype == "interval":
            slower_mps = 1000.0 / (pace_sec + 10)
            faster_mps = 1000.0 / max(150, pace_sec - 10)
            target = PaceTarget(lower_limit=round(slower_mps, 3), upper_limit=round(faster_mps, 3))
        elif isinstance(hr_zone, int) and 1 <= hr_zone <= 5:
            target = HeartRateZoneTarget(zone_number=hr_zone)

        if stype == "warmup":
            step_dur = dur_s or 480.0
            step = create_warmup_step(step_dur, step_order=order)
            step.description = (s.get("notes") or s.get("label") or "")[:120] or None
            workout_steps.append(step)
            order += 1
            total_est_secs += int(step_dur)
        elif stype == "cooldown":
            step_dur = dur_s or 360.0
            step = create_cooldown_step(step_dur, step_order=order)
            step.description = (s.get("notes") or s.get("label") or "")[:120] or None
            workout_steps.append(step)
            order += 1
            total_est_secs += int(step_dur)
        elif stype == "recovery":
            step_dur = dur_s or 120.0
            step = create_recovery_step(step_dur, step_order=order)
            step.description = (s.get("notes") or s.get("label") or "")[:120] or None
            workout_steps.append(step)
            order += 1
            total_est_secs += int(step_dur)
        elif repeats > 1:
            inner_work = (
                create_targeted_distance_interval_step(dist_val, step_order=order + 1, target=target)
                if dist_val
                else create_targeted_interval_step(dur_s or 300.0, step_order=order + 1, target=target)
            )
            inner_work.description = (s.get("notes") or s.get("label") or "")[:120] or None
            inner_steps = [inner_work]
            if rest_s > 0:
                inner_steps.append(create_recovery_step(float(rest_s), step_order=order + 2))
            group = create_repeat_group(repeats, inner_steps, step_order=order, skip_last_rest_step=True)
            workout_steps.append(group)
            order += 3
            est_work = int(dur_s or ((dist_val or 800.0) / 3.2))
            total_est_secs += repeats * (est_work + rest_s)
        else:
            step = (
                create_targeted_distance_interval_step(dist_val, step_order=order, target=target)
                if dist_val
                else create_targeted_interval_step(dur_s or 1200.0, step_order=order, target=target)
            )
            step.description = (s.get("notes") or s.get("label") or "")[:120] or None
            workout_steps.append(step)
            order += 1
            total_est_secs += int(dur_s or ((dist_val or 3000.0) / 3.0))

    if not workout_steps:
        workout_steps.append(create_interval_step(1800.0, step_order=1))
        total_est_secs = 1800

    title = f"AI Coach: {run_workout.get('title') or 'Run Session'}"[:75]
    workout = RunningWorkout(
        workoutName=title,
        description=(run_workout.get("rationale") or "")[:240],
        estimatedDurationInSecs=max(600, total_est_secs),
        workoutSegments=[
            WorkoutSegment(
                segmentOrder=1,
                sportType={"sportTypeId": SportType.RUNNING, "sportTypeKey": "running", "displayOrder": 1},
                workoutSteps=workout_steps,
            )
        ],
    )
    uploaded = client.upload_running_workout(workout)
    workout_id = uploaded.get("workoutId")
    scheduled = False
    queued_to_watch = False
    dev_id: Optional[int] = None
    dev_name: Optional[str] = None
    if workout_id:
        with concurrent.futures.ThreadPoolExecutor(max_workers=2) as pool:
            f_sched = (
                pool.submit(client.schedule_workout, workout_id, schedule_date)
                if schedule_date
                else None
            )
            f_queue = pool.submit(_queue_workout_to_watch, client, int(workout_id), title, cached_device)
            if f_sched is not None:
                try:
                    f_sched.result()
                    scheduled = True
                except Exception as exc:
                    logger.warning("Uploaded run workout %s but schedule_workout failed: %s", workout_id, exc)
            try:
                queued_to_watch, dev_id, dev_name = f_queue.result()
            except Exception as exc:
                logger.warning("Uploaded run workout %s but watch queue failed: %s", workout_id, exc)

    return {
        "status": "ok",
        "workout_type": "run",
        "workout_id": workout_id,
        "workout_name": title,
        "scheduled": scheduled,
        "scheduled_date": schedule_date if scheduled else None,
        "queued_to_watch": queued_to_watch,
        "device_id": dev_id,
        "device_name": dev_name,
        "garmin_url": f"https://connect.garmin.com/modern/workout/{workout_id}" if workout_id else None,
    }


def push_strength_workout_to_garmin(
    client: Garmin,
    strength_workout: Dict[str, Any],
    schedule_date: str,
    cached_device: Optional[Tuple[Optional[int], Optional[str]]] = None,
) -> Dict[str, Any]:
    """Convert a suggested hybrid strength workout to Garmin StrengthWorkout, upload & schedule it."""
    blocks = strength_workout.get("blocks") or []
    workout_steps = []
    order = 1
    total_est_secs = 0

    for block in blocks:
        block_label = (block.get("label") or "").strip()
        for ex in block.get("exercises") or []:
            name = (ex.get("name") or "").strip()
            if not name:
                continue
            cat, ex_key = _resolve_garmin_exercise(name, ex.get("garmin_query"))
            sets = max(1, min(10, int(ex.get("sets") or 3)))
            reps = ex.get("reps")
            dur_s = ex.get("duration_seconds")
            rest_s = max(15, min(240, int(ex.get("rest_seconds") or 60)))
            cue_bits = [b for b in (block_label, ex.get("rpe"), ex.get("notes")) if b]
            desc = " · ".join(cue_bits)[:140] or None

            if isinstance(dur_s, (int, float)) and dur_s > 0 and not reps:
                workout_steps.append(
                    create_strength_timed_set(
                        category=cat,
                        step_order=order,
                        sets=sets,
                        duration_seconds=float(dur_s),
                        rest_seconds=float(rest_s),
                        exercise_name=ex_key,
                        description=desc,
                    )
                )
                total_est_secs += sets * (int(dur_s) + rest_s)
            else:
                rep_count = max(1, int(reps or 8))
                workout_steps.append(
                    create_strength_set(
                        category=cat,
                        step_order=order,
                        sets=sets,
                        reps=rep_count,
                        rest_seconds=float(rest_s),
                        exercise_name=ex_key,
                        description=desc,
                    )
                )
                total_est_secs += sets * (rep_count * 4 + rest_s)
            order += 3

    if not workout_steps:
        workout_steps.append(
            create_strength_set("SQUAT", step_order=1, sets=3, reps=8, rest_seconds=90.0, exercise_name="BARBELL_BACK_SQUAT")
        )
        total_est_secs = 900

    title = f"AI Coach: {strength_workout.get('title') or 'Strength Session'}"[:75]
    workout = StrengthWorkout(
        workoutName=title,
        description=(strength_workout.get("rationale") or "")[:240],
        estimatedDurationInSecs=max(900, total_est_secs),
        workoutSegments=[
            WorkoutSegment(
                segmentOrder=1,
                sportType={
                    "sportTypeId": SportType.STRENGTH_TRAINING,
                    "sportTypeKey": "strength_training",
                    "displayOrder": 5,
                },
                workoutSteps=workout_steps,
            )
        ],
    )
    uploaded = client.upload_strength_workout(workout)
    workout_id = uploaded.get("workoutId")
    scheduled = False
    queued_to_watch = False
    dev_id: Optional[int] = None
    dev_name: Optional[str] = None
    if workout_id:
        with concurrent.futures.ThreadPoolExecutor(max_workers=2) as pool:
            f_sched = (
                pool.submit(client.schedule_workout, workout_id, schedule_date)
                if schedule_date
                else None
            )
            f_queue = pool.submit(_queue_workout_to_watch, client, int(workout_id), title, cached_device)
            if f_sched is not None:
                try:
                    f_sched.result()
                    scheduled = True
                except Exception as exc:
                    logger.warning("Uploaded strength workout %s but schedule_workout failed: %s", workout_id, exc)
            try:
                queued_to_watch, dev_id, dev_name = f_queue.result()
            except Exception as exc:
                logger.warning("Uploaded strength workout %s but watch queue failed: %s", workout_id, exc)

    return {
        "status": "ok",
        "workout_type": "strength",
        "workout_id": workout_id,
        "workout_name": title,
        "scheduled": scheduled,
        "scheduled_date": schedule_date if scheduled else None,
        "queued_to_watch": queued_to_watch,
        "device_id": dev_id,
        "device_name": dev_name,
        "garmin_url": f"https://connect.garmin.com/modern/workout/{workout_id}" if workout_id else None,
    }
