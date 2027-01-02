import copy
import json
import logging
import math
from collections import defaultdict
from datetime import date, datetime, timedelta
from typing import Any, Dict, List, Optional, Tuple

from garminconnect import Garmin

from coach import _call_gemini_json, _resolve_garmin_exercise

logger = logging.getLogger("garmin-dashboard.analytics")

PR_TYPE_META = {
    1: ("1K", "time"),
    2: ("1 Mile", "time"),
    3: ("5K", "time"),
    4: ("10K", "time"),
    5: ("Half Marathon", "time"),
    6: ("Marathon", "time"),
    7: ("Longest Run", "distance"),
}


def _safe(name: str, fn, *args, **kwargs) -> Any:
    try:
        return fn(*args, **kwargs)
    except Exception as exc:
        logger.warning("Analytics Garmin call %s failed: %s", name, exc)
        return None


def _fmt_duration_hms(seconds: Optional[float]) -> Optional[str]:
    if not seconds or seconds <= 0:
        return None
    total = int(round(seconds))
    hrs, rem = divmod(total, 3600)
    mins, secs = divmod(rem, 60)
    if hrs > 0:
        return f"{hrs}:{mins:02d}:{secs:02d}"
    return f"{mins}:{secs:02d}"


def _fmt_pace(sec_per_km: Optional[float]) -> Optional[str]:
    if not sec_per_km or sec_per_km <= 0:
        return None
    total = int(round(sec_per_km))
    mins, secs = divmod(total, 60)
    return f"{mins}:{secs:02d} /km"


def _month_keys_last_12(today: date) -> List[Tuple[str, str]]:
    """Return 12 (YYYY-MM, Mon) pairs ending with today's month."""
    keys: List[Tuple[str, str]] = []
    y, m = today.year, today.month
    for _ in range(12):
        dt = date(y, m, 1)
        keys.append((dt.strftime("%Y-%m"), dt.strftime("%b")))
        m -= 1
        if m == 0:
            m = 12
            y -= 1
    keys.reverse()
    return keys


def _avg(vals: List[float]) -> Optional[float]:
    clean = [float(v) for v in vals if v is not None]
    if not clean:
        return None
    return round(sum(clean) / len(clean), 1)


def _fetch_chunked_daily_series(fn, start: date, end: date, chunk_days: int = 27) -> List[Dict[str, Any]]:
    out: List[Dict[str, Any]] = []
    cur = start
    while cur <= end:
        nxt = min(cur + timedelta(days=chunk_days), end)
        part = _safe(f"{fn.__name__}({cur}..{nxt})", fn, cur.isoformat(), nxt.isoformat())
        if isinstance(part, list):
            out.extend(part)
        cur = nxt + timedelta(days=1)
    return out


def _fetch_hrv_daily_map(client: Garmin, start: date, end: date) -> Dict[str, float]:
    """Return {YYYY-MM-DD: lastNightAvg} across start..end, chunking in 28d windows."""
    hrv_map: Dict[str, float] = {}
    cur = start
    while cur <= end:
        nxt = min(cur + timedelta(days=27), end)
        raw = _safe(f"get_hrv_data_range({cur}..{nxt})", client.get_hrv_data_range, cur.isoformat(), nxt.isoformat())
        if isinstance(raw, dict):
            summaries = raw.get("hrvSummaries") or []
            if not summaries and isinstance(raw.get("hrvSummary"), dict):
                summaries = [raw["hrvSummary"]]
            for item in summaries:
                if not isinstance(item, dict):
                    continue
                d = item.get("calendarDate")
                val = item.get("lastNightAvg") or item.get("weeklyAvg")
                if d and isinstance(val, (int, float)) and val > 0:
                    hrv_map[str(d)[:10]] = float(val)
        elif isinstance(raw, list):
            for item in raw:
                if not isinstance(item, dict):
                    continue
                d = item.get("calendarDate")
                val = item.get("lastNightAvg") or item.get("weeklyAvg")
                if d and isinstance(val, (int, float)) and val > 0:
                    hrv_map[str(d)[:10]] = float(val)
        cur = nxt + timedelta(days=1)
    return hrv_map


def _parse_sleep_scores_map(raw: Any) -> Dict[str, float]:
    out: Dict[str, float] = {}
    if not isinstance(raw, list):
        return out
    for item in raw:
        if not isinstance(item, dict):
            continue
        d = item.get("calendarDate")
        val = item.get("value")
        if val is None and isinstance(item.get("values"), dict):
            val = item["values"].get("sleepScore") or item["values"].get("overallScore")
        if d and isinstance(val, (int, float)) and val > 0:
            out[str(d)[:10]] = float(val)
    return out


def _parse_stress_map(raw: Any) -> Dict[str, float]:
    out: Dict[str, float] = {}
    if not isinstance(raw, list):
        return out
    for item in raw:
        if not isinstance(item, dict):
            continue
        d = item.get("calendarDate")
        val = item.get("value")
        if val is None and isinstance(item.get("values"), dict):
            val = item["values"].get("overallStressLevel") or item["values"].get("averageStressLevel")
        if d and isinstance(val, (int, float)) and val > 0:
            out[str(d)[:10]] = float(val)
    return out


def _parse_bb_map(raw: Any) -> Dict[str, float]:
    out: Dict[str, float] = {}
    if not isinstance(raw, list):
        return out
    for item in raw:
        if not isinstance(item, dict):
            continue
        d = item.get("calendarDate") or item.get("date")
        if not d:
            continue
        val = None
        vals_dict = item.get("values") if isinstance(item.get("values"), dict) else None
        if vals_dict:
            for k in (
                "high",
                "highest",
                "highestValue",
                "max",
                "maxValue",
                "bodyBatteryHighest",
                "bodyBatteryHighestValue",
                "bodyBatteryHigh",
                "charged",
            ):
                if isinstance(vals_dict.get(k), (int, float)) and vals_dict[k] > 0:
                    val = float(vals_dict[k])
                    break
            if val is None:
                # Fallback: pick the largest numeric metric in values (e.g. high vs low)
                nums = [float(v) for v in vals_dict.values() if isinstance(v, (int, float)) and 0 < v <= 100]
                if nums:
                    val = max(nums)
        if val is None:
            for k in ("high", "highest", "bodyBatteryHighestValue", "bodyBatteryHigh", "value"):
                if isinstance(item.get(k), (int, float)) and item[k] > 0:
                    val = float(item[k])
                    break
        if val is None and isinstance(item.get("bodyBatteryValuesArray"), list):
            levels = [
                float(pt[1])
                for pt in item["bodyBatteryValuesArray"]
                if isinstance(pt, list) and len(pt) >= 2 and isinstance(pt[1], (int, float)) and pt[1] > 0
            ]
            if levels:
                val = max(levels)
        if val is not None and val > 0:
            out[str(d)[:10]] = val
    return out


def _fetch_body_battery_map(client: Garmin, start: date, end: date) -> Dict[str, float]:
    """Fetch daily Body Battery highs across start..end using both stats and daily reports."""
    raw_stats = _fetch_chunked_daily_series(client.get_daily_body_battery_stats, start, end, chunk_days=27)
    bb_map = _parse_bb_map(raw_stats)
    if bb_map:
        return bb_map
    if raw_stats and isinstance(raw_stats[0], dict):
        logger.info("Body battery stats raw keys sample: %s", list(raw_stats[0].keys()))
    # Fallback to wellness daily body battery report (has bodyBatteryValuesArray)
    cur = start
    while cur <= end:
        nxt = min(cur + timedelta(days=27), end)
        rep = _safe(f"get_body_battery({cur}..{nxt})", client.get_body_battery, cur.isoformat(), nxt.isoformat())
        bb_map.update(_parse_bb_map(rep))
        cur = nxt + timedelta(days=1)
    return bb_map


def _parse_personal_records(raw: Any) -> List[Dict[str, Any]]:
    records: List[Dict[str, Any]] = []
    items = raw if isinstance(raw, list) else (raw.get("personalRecords") if isinstance(raw, dict) else [])
    if not isinstance(items, list):
        return records
    seen = set()
    for item in items:
        if not isinstance(item, dict):
            continue
        tid = item.get("typeId")
        if tid not in PR_TYPE_META or tid in seen:
            continue
        val = item.get("value")
        if not isinstance(val, (int, float)) or val <= 0:
            continue
        label, kind = PR_TYPE_META[tid]
        if kind == "time":
            display = _fmt_duration_hms(val)
        else:
            display = f"{round(val / 1000.0, 2)} km"
        if not display:
            continue
        seen.add(tid)
        dt_str = str(item.get("prStartTimeGmtFormatted") or item.get("actStartDateTimeInGMTFormatted") or "")[:10]
        records.append(
            {
                "type_id": tid,
                "label": label,
                "value_display": display,
                "date": dt_str or None,
                "activity_id": item.get("activityId"),
                "activity_name": item.get("activityName") or label,
            }
        )
    # Order logically: 1K, 1 Mile, 5K, 10K, HM, Marathon, Longest Run
    records.sort(key=lambda r: r["type_id"])
    return records


def _parse_running_tolerance(raw: Any) -> Optional[Dict[str, Any]]:
    if not isinstance(raw, list) or not raw:
        return None
    latest = raw[-1]
    if not isinstance(latest, dict):
        return None
    impact = latest.get("weeklyImpactLoad") or latest.get("impactLoad") or latest.get("totalImpactLoad")
    tol = latest.get("weeklyTolerance") or latest.get("tolerance") or latest.get("maxTolerance")
    if impact is None and tol is None:
        return None
    ratio = round(float(impact) / float(tol), 2) if impact and tol and float(tol) > 0 else None
    status = "optimal"
    if ratio is not None:
        if ratio > 1.1:
            status = "above"
        elif ratio < 0.65:
            status = "below"
    return {
        "weekly_impact_load": int(round(float(impact))) if impact is not None else None,
        "weekly_tolerance": int(round(float(tol))) if tol is not None else None,
        "ratio": ratio,
        "status": status,
    }


def _parse_acclimation(raw: Any) -> Optional[Dict[str, Any]]:
    if not isinstance(raw, dict):
        return None
    heat = raw.get("heatAcclimationPercentage")
    alt = raw.get("altitudeAcclimation") or raw.get("currentAltitude")
    trend = raw.get("heatTrend") or raw.get("acclimationStatus")
    if heat is None and alt is None:
        return None
    return {
        "heat_pct": int(round(float(heat))) if isinstance(heat, (int, float)) else None,
        "altitude_m": int(round(float(alt))) if isinstance(alt, (int, float)) else None,
        "trend": str(trend).replace("_", " ").title() if trend else None,
    }


def _build_deterministic_insights(
    range_key: str,
    kpis: Dict[str, Any],
    recovery_series: List[Dict[str, Any]],
    training_series: List[Dict[str, Any]],
) -> List[Dict[str, str]]:
    insights: List[Dict[str, str]] = []
    range_name = {"7d": "last 7 days", "30d": "last 30 days", "12m": "last 12 months"}.get(range_key, range_key)

    # 1. Peak volume / consistency insight
    if training_series:
        best_bucket = max(training_series, key=lambda b: b.get("run_km") or 0.0)
        if (best_bucket.get("run_km") or 0.0) > 0:
            lbl = str(best_bucket["label"])[:14]
            insights.append(
                {
                    "title": f"Peak Run · {best_bucket['run_km']} km ({lbl})"[:36],
                    "detail": f"Hit {best_bucket['run_km']} km in {lbl}; {kpis['total_run_km']} km across {kpis['total_runs']} runs."[:110],
                    "tag": "positive",
                }
            )

    # 2. Hybrid balance insight
    runs = kpis.get("total_runs") or 0
    lifts = kpis.get("total_strength_sessions") or 0
    if runs > 0 or lifts > 0:
        if runs > 0 and lifts > 0:
            ratio = round(lifts / float(runs), 1)
            insights.append(
                {
                    "title": f"Hybrid Split · {ratio}:1 Lift/Run"[:36],
                    "detail": f"{runs} runs and {lifts} lifts logged across {kpis.get('active_days', 0)} active days."[:110],
                    "tag": "positive" if 0.5 <= ratio <= 2.5 else "info",
                }
            )
        elif lifts > 0:
            insights.append(
                {
                    "title": f"Strength Heavy · {lifts} Lifts"[:36],
                    "detail": f"{lifts} strength sessions with 0 runs—add Zone 2 volume for aerobic balance."[:110],
                    "tag": "caution",
                }
            )

    # 3. Cross-metric Recovery vs Load correlation (Active Intelligence style!)
    hrv_pts = [p["hrv"] for p in recovery_series if p.get("hrv") is not None]
    sleep_pts = [p["sleep_score"] for p in recovery_series if p.get("sleep_score") is not None]
    stress_pts = [p["stress_avg"] for p in recovery_series if p.get("stress_avg") is not None]

    if len(hrv_pts) >= 4:
        mid = len(hrv_pts) // 2
        early_avg = sum(hrv_pts[:mid]) / mid
        late_avg = sum(hrv_pts[mid:]) / (len(hrv_pts) - mid)
        delta = round(late_avg - early_avg, 1)
        if abs(delta) >= 2.0:
            sign = "+" if delta > 0 else "-"
            trend_word = "Recovery Rising" if delta > 0 else "Fatigue Signal"
            insights.append(
                {
                    "title": f"HRV {sign}{abs(delta)} ms · {trend_word}"[:36],
                    "detail": (
                        f"HRV shifted {round(early_avg, 1)}→{round(late_avg, 1)} ms, signaling strong adaptation."
                        if delta > 0
                        else f"HRV dipped {round(early_avg, 1)}→{round(late_avg, 1)} ms—prioritize sleep and easy work."
                    )[:110],
                    "tag": "positive" if delta > 0 else "caution",
                }
            )
    elif len(stress_pts) >= 4:
        mid = len(stress_pts) // 2
        early_s = sum(stress_pts[:mid]) / mid
        late_s = sum(stress_pts[mid:]) / (len(stress_pts) - mid)
        delta_s = round(late_s - early_s, 1)
        sign_s = "+" if delta_s > 0 else ""
        insights.append(
            {
                "title": f"Stress {kpis.get('avg_stress')} avg ({sign_s}{delta_s})"[:36],
                "detail": f"Daily stress shifted {sign_s}{delta_s} over the {range_name}."[:110],
                "tag": "caution" if delta_s >= 4 else "info",
            }
        )

    if len(sleep_pts) >= 3:
        avg_slp = kpis.get("avg_sleep_score")
        slp_int = int(round(avg_slp)) if avg_slp else None
        insights.append(
            {
                "title": f"Sleep {slp_int}/100 · {'Solid' if (avg_slp or 0) >= 80 else 'Room to Grow'}"[:36] if slp_int else "Sleep Quality Trend",
                "detail": (
                    "Avg sleep above 80 is fueling heavy lift and run recovery."
                    if (avg_slp or 0) >= 80
                    else "Push avg sleep past 80 to boost overnight recharge and readiness."
                )[:110],
                "tag": "positive" if (avg_slp or 0) >= 80 else "caution",
            }
        )

    if not insights:
        insights.append(
            {
                "title": "Building Baseline Data",
                "detail": f"Keep syncing your watch to unlock {range_name} recovery insights."[:110],
                "tag": "info",
            }
        )
    return insights[:4]


def _try_ai_trend_insights(
    range_key: str,
    kpis: Dict[str, Any],
    recovery_series: List[Dict[str, Any]],
    training_series: List[Dict[str, Any]],
) -> Tuple[Optional[List[Dict[str, str]]], Optional[str]]:
    system_prompt = (
        "You are a concise sports data scientist generating punchy Garmin trend insights. "
        "Return ONLY valid JSON: "
        "{\"insights\": [{\"title\": \"punchy headline with key metric, max 36 chars (e.g. 'HRV +6 ms · Recovery Rising')\", "
        "\"detail\": \"1 crisp sentence, max 110 chars, citing exact numbers—no paragraphs\", "
        "\"tag\": \"positive|caution|info\"}]} "
        "with 3 to 4 insights. No markdown."
    )
    compact_payload = {
        "range": range_key,
        "kpis": kpis,
        "recovery_series": recovery_series[-14:],
        "training_series": training_series[-14:],
    }
    user_prompt = (
        f"Analyze these Garmin {range_key} trends and return 3-4 ultra-crisp insights "
        f"(title max 36 chars, detail 1 sentence max 110 chars correlating run volume, strength, load, HRV, sleep, and stress):\n"
        f"{json.dumps(compact_payload)}"
    )
    raw, source = _call_gemini_json(system_prompt, user_prompt)
    if isinstance(raw, dict) and isinstance(raw.get("insights"), list):
        clean: List[Dict[str, str]] = []
        for item in raw["insights"][:4]:
            if not isinstance(item, dict) or not item.get("title") or not item.get("detail"):
                continue
            tag = str(item.get("tag") or "info").lower()
            if tag not in ("positive", "caution", "info"):
                tag = "info"
            clean.append(
                {
                    "title": str(item["title"]).strip()[:40],
                    "detail": str(item["detail"]).strip()[:120],
                    "tag": tag,
                }
            )
        if clean:
            return clean, source
    return None, None


def fetch_trends_report(
    client: Garmin,
    range_key: str,
    now_dt: datetime,
) -> Dict[str, Any]:
    """Fetch 7d, 30d, or 12m multi-metric trends, PRs, tolerance, acclimation, and AI insights."""
    rk = (range_key or "7d").strip().lower()
    if rk not in ("7d", "30d", "12m"):
        rk = "7d"

    today = now_dt.date()
    if rk == "7d":
        start_date = today - timedelta(days=6)
    elif rk == "30d":
        start_date = today - timedelta(days=29)
    else:
        # 12 rolling months starting 1st of month 11 months ago
        month_keys = _month_keys_last_12(today)
        first_ym = month_keys[0][0]
        start_date = date.fromisoformat(f"{first_ym}-01")

    start_iso = start_date.isoformat()
    end_iso = today.isoformat()

    # 1. Activities across the full window (single call!)
    activities = _safe("get_activities_by_date", client.get_activities_by_date, start_iso, end_iso) or []

    # 2. Recovery / Biometric series tailored for speed across 7d / 30d / 12m
    sleep_map = _parse_sleep_scores_map(
        _safe("get_sleep_scores_daily", client.get_sleep_scores_daily, start_iso, end_iso)
    )

    if rk == "12m":
        # Fast 12-month queries: weekly stress (1 call) + quarterly HRV samples (last 90d or 12m chunked? 12m = 13 chunks, too slow! Sample last 6 months OR use 4x84d -> wait HRV accepts 28d? Let's fetch last 6 months in 6 calls or 12m monthly!)
        weekly_stress_raw = _safe("get_weekly_stress", client.get_weekly_stress, end_iso, 52) or []
        stress_map = _parse_stress_map(weekly_stress_raw)
        # Fetch last 6 months of HRV in 60-day chunks? Garmin HRV daily range actually allows up to 28-60d; let's try 90-day chunks first!
        hrv_map: Dict[str, float] = {}
        cur = start_date
        while cur <= today:
            nxt = min(cur + timedelta(days=89), today)
            raw_hrv = _safe(f"hrv_90d({cur})", client.get_hrv_data_range, cur.isoformat(), nxt.isoformat())
            if isinstance(raw_hrv, dict):
                for item in raw_hrv.get("hrvSummaries") or []:
                    d = item.get("calendarDate")
                    v = item.get("lastNightAvg") or item.get("weeklyAvg")
                    if d and isinstance(v, (int, float)) and v > 0:
                        hrv_map[str(d)[:10]] = float(v)
            cur = nxt + timedelta(days=1)
        bb_map = _fetch_body_battery_map(client, start_date, today)
    else:
        stress_raw = _fetch_chunked_daily_series(client.get_daily_stress_stats, start_date, today, chunk_days=27)
        stress_map = _parse_stress_map(stress_raw)
        bb_map = _fetch_body_battery_map(client, start_date, today)
        hrv_map = _fetch_hrv_daily_map(client, start_date, today)

    # 3. PRs, Running Tolerance, and Heat/Altitude Acclimation
    pr_raw = _safe("get_personal_record", client.get_personal_record)
    personal_records = _parse_personal_records(pr_raw)

    tol_start = (today - timedelta(days=28)).isoformat()
    tol_raw = _safe("get_running_tolerance", client.get_running_tolerance, tol_start, end_iso, "weekly")
    running_tolerance = _parse_running_tolerance(tol_raw)

    accl_raw = _safe("get_heat_altitude_acclimation", client.get_heat_altitude_acclimation, end_iso)
    acclimation = _parse_acclimation(accl_raw)

    # 4. Aggregate activities into buckets
    total_run_km = 0.0
    total_runs = 0
    total_strength = 0
    total_load = 0.0
    best_run_pace_sec: Optional[float] = None
    active_dates = set()

    act_by_day: Dict[str, Dict[str, float]] = defaultdict(lambda: {"run_km": 0.0, "runs": 0, "strength": 0, "load": 0.0})
    act_by_month: Dict[str, Dict[str, float]] = defaultdict(lambda: {"run_km": 0.0, "runs": 0, "strength": 0, "load": 0.0})

    for act in activities:
        if not isinstance(act, dict):
            continue
        start_str = str(act.get("startTimeLocal") or "")[:10]
        if len(start_str) != 10:
            continue
        active_dates.add(start_str)
        ym = start_str[:7]
        type_key = ((act.get("activityType") or {}).get("typeKey") or "").lower()
        dist_km = float(act.get("distance") or 0.0) / 1000.0
        dur_s = float(act.get("duration") or 0.0)
        load_v = float(act.get("activityTrainingLoad") or 0.0)

        act_by_day[start_str]["load"] += load_v
        act_by_month[ym]["load"] += load_v
        total_load += load_v

        if "running" in type_key or type_key == "treadmill_running":
            total_runs += 1
            total_run_km += dist_km
            act_by_day[start_str]["run_km"] += dist_km
            act_by_day[start_str]["runs"] += 1
            act_by_month[ym]["run_km"] += dist_km
            act_by_month[ym]["runs"] += 1
            if dist_km >= 1.5 and dur_s > 0:
                pace = dur_s / dist_km
                if best_run_pace_sec is None or pace < best_run_pace_sec:
                    best_run_pace_sec = pace
        elif type_key == "strength_training":
            total_strength += 1
            act_by_day[start_str]["strength"] += 1
            act_by_month[ym]["strength"] += 1

    # 5. Build recovery_series & training_series per range_key
    recovery_series: List[Dict[str, Any]] = []
    training_series: List[Dict[str, Any]] = []

    if rk == "7d":
        for i in range(7):
            d = start_date + timedelta(days=i)
            iso = d.isoformat()
            lbl = d.strftime("%a")
            recovery_series.append(
                {
                    "label": lbl,
                    "date": iso,
                    "hrv": round(hrv_map[iso], 1) if iso in hrv_map else None,
                    "sleep_score": int(round(sleep_map[iso])) if iso in sleep_map else None,
                    "body_battery_high": int(round(bb_map[iso])) if iso in bb_map else None,
                    "stress_avg": int(round(stress_map[iso])) if iso in stress_map else None,
                }
            )
            a = act_by_day[iso]
            training_series.append(
                {
                    "label": lbl,
                    "date": iso,
                    "run_km": round(a["run_km"], 2),
                    "run_count": int(a["runs"]),
                    "strength_count": int(a["strength"]),
                    "total_load": int(round(a["load"])),
                }
            )
    elif rk == "30d":
        # 30 daily points for smooth recovery lines, and 5 weekly-ish (6-day) buckets for clean bar readability?
        # Even better: 10 x 3-day buckets OR 30 daily points for recovery & 5 weekly buckets for training bars!
        for i in range(30):
            d = start_date + timedelta(days=i)
            iso = d.isoformat()
            lbl = d.strftime("%d") if i % 5 == 0 or i == 29 else ""
            recovery_series.append(
                {
                    "label": lbl or d.strftime("%m/%d"),
                    "date": iso,
                    "hrv": round(hrv_map[iso], 1) if iso in hrv_map else None,
                    "sleep_score": int(round(sleep_map[iso])) if iso in sleep_map else None,
                    "body_battery_high": int(round(bb_map[iso])) if iso in bb_map else None,
                    "stress_avg": int(round(stress_map[iso])) if iso in stress_map else None,
                }
            )
        # 5 buckets of 6 days each for crisp Training Volume & Load bars
        for b in range(5):
            b_start = start_date + timedelta(days=b * 6)
            b_end = min(b_start + timedelta(days=5), today)
            b_km = 0.0
            b_runs = 0
            b_str = 0
            b_load = 0.0
            cur = b_start
            while cur <= b_end:
                a = act_by_day[cur.isoformat()]
                b_km += a["run_km"]
                b_runs += int(a["runs"])
                b_str += int(a["strength"])
                b_load += a["load"]
                cur += timedelta(days=1)
            training_series.append(
                {
                    "label": b_start.strftime("%b %d"),
                    "date": b_start.isoformat(),
                    "run_km": round(b_km, 1),
                    "run_count": b_runs,
                    "strength_count": b_str,
                    "total_load": int(round(b_load)),
                }
            )
    else:
        # 12m: 12 monthly buckets
        hrv_m: Dict[str, List[float]] = defaultdict(list)
        slp_m: Dict[str, List[float]] = defaultdict(list)
        str_m: Dict[str, List[float]] = defaultdict(list)
        bb_m: Dict[str, List[float]] = defaultdict(list)
        for d, v in hrv_map.items():
            hrv_m[d[:7]].append(v)
        for d, v in sleep_map.items():
            slp_m[d[:7]].append(v)
        for d, v in stress_map.items():
            str_m[d[:7]].append(v)
        for d, v in bb_map.items():
            bb_m[d[:7]].append(v)

        for ym, mon_lbl in _month_keys_last_12(today):
            avg_slp = _avg(slp_m[ym])
            avg_str = _avg(str_m[ym])
            avg_bb = _avg(bb_m[ym])
            recovery_series.append(
                {
                    "label": mon_lbl,
                    "date": f"{ym}-01",
                    "hrv": _avg(hrv_m[ym]),
                    "sleep_score": int(round(avg_slp)) if avg_slp is not None else None,
                    "body_battery_high": int(round(avg_bb)) if avg_bb is not None else None,
                    "stress_avg": int(round(avg_str)) if avg_str is not None else None,
                }
            )
            a = act_by_month[ym]
            training_series.append(
                {
                    "label": mon_lbl,
                    "date": f"{ym}-01",
                    "run_km": round(a["run_km"], 1),
                    "run_count": int(a["runs"]),
                    "strength_count": int(a["strength"]),
                    "total_load": int(round(a["load"])),
                }
            )

    kpis = {
        "total_run_km": round(total_run_km, 1),
        "total_runs": total_runs,
        "total_strength_sessions": total_strength,
        "total_activity_load": int(round(total_load)),
        "active_days": len(active_dates),
        "best_run_pace": _fmt_pace(best_run_pace_sec),
        "avg_hrv": _avg([p["hrv"] for p in recovery_series if p.get("hrv") is not None]),
        "avg_sleep_score": _avg([p["sleep_score"] for p in recovery_series if p.get("sleep_score") is not None]),
        "avg_stress": _avg([p["stress_avg"] for p in recovery_series if p.get("stress_avg") is not None]),
        "avg_body_battery_high": _avg(
            [p["body_battery_high"] for p in recovery_series if p.get("body_battery_high") is not None]
        ),
    }

    ai_insights, ai_source = _try_ai_trend_insights(rk, kpis, recovery_series, training_series)
    insights = ai_insights or _build_deterministic_insights(rk, kpis, recovery_series, training_series)

    return {
        "generated_at": now_dt.isoformat(timespec="seconds"),
        "range": rk,
        "start_date": start_iso,
        "end_date": end_iso,
        "source": ai_source or "analytics_engine",
        "kpis": kpis,
        "recovery_series": recovery_series,
        "training_series": training_series,
        "running_tolerance": running_tolerance,
        "acclimation": acclimation,
        "personal_records": personal_records,
        "insights": insights,
    }


def _clean_ex_label(category: Optional[str], sub_category: Optional[str]) -> str:
    raw = sub_category or category or "UNKNOWN"
    if str(raw).upper() == "UNKNOWN":
        return "Unlabeled"
    return str(raw).replace("_", " ").title()


def _normalize_weight_kg(val: Optional[float]) -> float:
    if not isinstance(val, (int, float)) or val <= 0:
        return 0.0
    # Garmin fitnessstats returns grams (e.g., 70000 for 70kg) or occasionally kg
    return round(val / 1000.0, 1) if val > 400.0 else round(float(val), 1)


def fetch_strength_progression(
    client: Garmin,
    range_key: str,
    now_dt: datetime,
) -> Dict[str, Any]:
    """Return historical strength lift progression (max weight & volume over time) per exercise."""
    rk = "12m" if str(range_key).lower() == "12m" else "30d"
    today = now_dt.date()
    start = today - timedelta(days=364 if rk == "12m" else 59)  # 60d window for 30d so enough lift points appear
    agg = "monthly" if rk == "12m" else "daily"

    raw = _safe(
        "get_exercise_stats",
        client.get_exercise_stats,
        start.isoformat(),
        today.isoformat(),
        aggregation=agg,
        activity_type="strength_training",
    ) or []

    by_ex: Dict[str, Dict[str, Any]] = {}
    if isinstance(raw, list):
        for bucket in raw:
            if not isinstance(bucket, dict):
                continue
            dt_str = str(bucket.get("calendarDate") or "")[:10]
            if not dt_str:
                continue
            try:
                dt_obj = date.fromisoformat(dt_str)
                lbl = dt_obj.strftime("%b") if rk == "12m" else dt_obj.strftime("%b %d")
            except ValueError:
                lbl = dt_str[5:]

            for ex in bucket.get("exerciseSummaries") or []:
                if not isinstance(ex, dict):
                    continue
                cat = ex.get("category")
                sub = ex.get("subCategory") or ex.get("exerciseName")
                name = _clean_ex_label(cat, sub)
                if name == "Unlabeled":
                    continue
                max_w = _normalize_weight_kg(ex.get("maxWeight"))
                sets = int(ex.get("totalSets") or 0)
                reps = int(ex.get("totalReps") or 0)
                raw_vol = float(ex.get("totalVolume") or 0.0)
                vol_kg = int(round(raw_vol / 1000.0)) if raw_vol > 50000 else int(round(raw_vol))

                entry = by_ex.setdefault(
                    name,
                    {
                        "name": name,
                        "category": cat or "",
                        "total_sets": 0,
                        "total_reps": 0,
                        "total_volume_kg": 0,
                        "pr_weight_kg": 0.0,
                        "points": [],
                    },
                )
                entry["total_sets"] += sets
                entry["total_reps"] += reps
                entry["total_volume_kg"] += vol_kg
                if max_w > entry["pr_weight_kg"]:
                    entry["pr_weight_kg"] = max_w
                entry["points"].append(
                    {
                        "date": dt_str,
                        "label": lbl,
                        "max_weight_kg": max_w,
                        "volume_kg": vol_kg,
                        "sets": sets,
                        "reps": reps,
                    }
                )

    exercises_out: List[Dict[str, Any]] = []
    for entry in by_ex.values():
        pts = sorted(entry["points"], key=lambda p: p["date"])
        first_w = pts[0]["max_weight_kg"] if pts else 0.0
        last_w = pts[-1]["max_weight_kg"] if pts else 0.0
        exercises_out.append(
            {
                "name": entry["name"],
                "category": entry["category"],
                "total_sets": entry["total_sets"],
                "total_reps": entry["total_reps"],
                "total_volume_kg": entry["total_volume_kg"],
                "pr_weight_kg": round(entry["pr_weight_kg"], 1),
                "latest_weight_kg": round(last_w, 1),
                "weight_delta_kg": round(last_w - first_w, 1) if len(pts) >= 2 and first_w > 0 else 0.0,
                "sessions_count": len(pts),
                "points": pts[-16:],
            }
        )

    # Sort by weighted exercises & frequency
    exercises_out.sort(key=lambda e: (e["pr_weight_kg"] > 0, e["total_sets"], e["sessions_count"]), reverse=True)

    return {
        "generated_at": now_dt.isoformat(timespec="seconds"),
        "range": rk,
        "exercises": exercises_out[:12],
    }


def update_strength_activity_sets(
    client: Garmin,
    activity_id: int,
    edited_sets: List[Dict[str, Any]],
) -> Dict[str, Any]:
    """Update ACTIVE sets of a Garmin Connect strength activity (exercise name, reps, weight kg)."""
    existing = client.get_activity_exercise_sets(activity_id)
    if not isinstance(existing, dict) or not isinstance(existing.get("exerciseSets"), list):
        raise ValueError("Could not load existing exercise sets for this Garmin activity.")

    payload = copy.deepcopy(existing)
    by_num: Dict[int, Dict[str, Any]] = {}
    for idx, item in enumerate(edited_sets, start=1):
        num = int(item.get("set_number") or idx)
        by_num[num] = item

    active_idx = 0
    updated_count = 0
    for s in payload["exerciseSets"]:
        if s.get("setType") != "ACTIVE":
            continue
        active_idx += 1
        edit = by_num.get(active_idx)
        if not edit:
            continue

        reps = edit.get("reps")
        if isinstance(reps, (int, float)) and reps >= 0:
            s["repetitionCount"] = int(round(reps))

        weight_kg = edit.get("weight_kg")
        if isinstance(weight_kg, (int, float)):
            if weight_kg > 0:
                s["weight"] = round(float(weight_kg) * 1000.0, 1)
            else:
                s["weight"] = None

        ex_name_input = str(edit.get("exercise") or "").strip()
        if ex_name_input and ex_name_input.lower() != "unlabeled":
            cat, ex_key = _resolve_garmin_exercise(ex_name_input)
            s["exercises"] = [
                {
                    "category": cat,
                    "name": ex_key if ex_key else None,
                    "probability": 100.0,
                }
            ]
        updated_count += 1

    client.set_activity_exercise_sets(activity_id, payload)
    refreshed_sets = _safe("get_activity_exercise_sets", client.get_activity_exercise_sets, activity_id) or payload
    return {
        "status": "ok",
        "activity_id": activity_id,
        "updated_sets_count": updated_count,
        "raw_sets": refreshed_sets,
    }
