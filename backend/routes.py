import concurrent.futures
import heapq
import logging
import math
import tempfile
import threading
import time
import xml.etree.ElementTree as ET
from collections import defaultdict
from pathlib import Path
from typing import Any, Dict, List, Optional, Set, Tuple
from xml.sax.saxutils import escape as xml_escape

import requests
from garminconnect import Garmin

logger = logging.getLogger("garmin-dashboard.routes")

OVERPASS_MIRRORS = (
    "https://overpass-api.de/api/interpreter",
    "https://overpass.kumi.systems/api/interpreter",
    "https://lz4.overpass-api.de/api/interpreter",
)
NOMINATIM_URL = "https://nominatim.openstreetmap.org/search"
PHOTON_URL = "https://photon.komoot.io/api/"
USER_AGENT = "GarminLiveDashboard/2.4 (hybrid-athlete-route-planner)"

CAR_FREE_HIGHWAYS = {"footway", "path", "cycleway", "pedestrian", "track", "steps", "bridleway"}
QUIET_HIGHWAYS = {"living_street", "residential", "unclassified", "service"}
MAJOR_HIGHWAYS = {"tertiary", "tertiary_link", "secondary", "secondary_link", "primary", "primary_link"}
ALL_RUNNABLE_HIGHWAYS = CAR_FREE_HIGHWAYS | QUIET_HIGHWAYS | MAJOR_HIGHWAYS

# Cached OSM graphs keyed by (lat_bucket, lon_bucket, radius_bucket) -> (ts, graph_dict)
_graph_cache_lock = threading.Lock()
_graph_cache: Dict[Tuple[int, int, int], Tuple[float, Dict[str, Any]]] = {}
_GRAPH_CACHE_TTL = 21600  # 6 hours


def haversine_m(lat1: float, lon1: float, lat2: float, lon2: float) -> float:
    r = 6371000.0
    p1 = math.radians(lat1)
    p2 = math.radians(lat2)
    dp = math.radians(lat2 - lat1)
    dl = math.radians(lon2 - lon1)
    a = math.sin(dp / 2.0) ** 2 + math.cos(p1) * math.cos(p2) * math.sin(dl / 2.0) ** 2
    return 2.0 * r * math.atan2(math.sqrt(a), math.sqrt(max(0.0, 1.0 - a)))


def bearing_deg(lat1: float, lon1: float, lat2: float, lon2: float) -> float:
    p1, p2 = math.radians(lat1), math.radians(lat2)
    dl = math.radians(lon2 - lon1)
    y = math.sin(dl) * math.cos(p2)
    x = math.cos(p1) * math.sin(p2) - math.sin(p1) * math.cos(p2) * math.cos(dl)
    return (math.degrees(math.atan2(y, x)) + 360.0) % 360.0


def _search_photon(q: str, limit: int, lat: Optional[float], lon: Optional[float]) -> List[Dict[str, Any]]:
    params: Dict[str, Any] = {"q": q, "limit": min(10, max(3, limit + 2))}
    if lat is not None and lon is not None:
        params["lat"] = round(lat, 5)
        params["lon"] = round(lon, 5)
    try:
        resp = requests.get(
            PHOTON_URL,
            params=params,
            headers={"User-Agent": USER_AGENT},
            timeout=7,
        )
        if resp.status_code != 200:
            logger.warning("Photon returned %s", resp.status_code)
            return []
        features = (resp.json() or {}).get("features") or []
        out: List[Dict[str, Any]] = []
        for feat in features:
            coords = (feat.get("geometry") or {}).get("coordinates") or []
            props = feat.get("properties") or {}
            if len(coords) < 2:
                continue
            try:
                flon, flat = float(coords[0]), float(coords[1])
            except (TypeError, ValueError):
                continue
            name_val = str(props.get("name") or "").strip()
            street = str(props.get("street") or "").strip()
            house = str(props.get("housenumber") or "").strip()
            city = str(props.get("city") or props.get("town") or props.get("village") or props.get("county") or "").strip()
            country = str(props.get("country") or "").strip()

            street_part = f"{street} {house}".strip() if street else ""
            primary = name_val or street_part or city
            short_parts = [p for p in (primary, street_part if street_part != primary else "", city if city != primary else "") if p]
            full_parts = [p for p in (*short_parts, country) if p]
            if not short_parts:
                continue
            out.append(
                {
                    "name": ", ".join(short_parts[:2]),
                    "full_name": ", ".join(full_parts),
                    "lat": round(flat, 6),
                    "lon": round(flon, 6),
                }
            )
        return out
    except Exception as exc:
        logger.warning("Photon search failed: %s", exc)
        return []


def _search_nominatim(q: str, limit: int) -> List[Dict[str, Any]]:
    try:
        resp = requests.get(
            NOMINATIM_URL,
            params={"q": q, "format": "json", "limit": min(8, max(2, limit)), "addressdetails": 1},
            headers={"User-Agent": USER_AGENT, "Accept-Language": "en,he"},
            timeout=7,
        )
        if resp.status_code != 200:
            logger.warning("Nominatim returned %s", resp.status_code)
            return []
        out: List[Dict[str, Any]] = []
        for item in resp.json() or []:
            try:
                flat = float(item["lat"])
                flon = float(item["lon"])
            except (KeyError, TypeError, ValueError):
                continue
            display = str(item.get("display_name") or "").strip()
            short = ", ".join(p.strip() for p in display.split(",")[:3])
            out.append(
                {
                    "name": short or display,
                    "full_name": display,
                    "lat": round(flat, 6),
                    "lon": round(flon, 6),
                }
            )
        return out
    except Exception as exc:
        logger.warning("Nominatim search failed: %s", exc)
        return []


def search_places(
    query: str,
    limit: int = 6,
    lat: Optional[float] = None,
    lon: Optional[float] = None,
) -> List[Dict[str, Any]]:
    """Fuzzy geocode a start/via/stop point via Photon + Nominatim (free, no key) with local proximity ranking."""
    q = (query or "").strip()
    if len(q) < 2:
        return []

    with concurrent.futures.ThreadPoolExecutor(max_workers=2) as pool:
        f_photon = pool.submit(_search_photon, q, limit, lat, lon)
        f_nom = pool.submit(_search_nominatim, q, limit)
        photon_res = f_photon.result()
        nom_res = f_nom.result()

    # Merge & deduplicate results within ~85m of each other
    merged: List[Dict[str, Any]] = []
    for item in photon_res + nom_res:
        is_dup = any(
            haversine_m(item["lat"], item["lon"], existing["lat"], existing["lon"]) < 85.0
            for existing in merged
        )
        if not is_dup:
            merged.append(item)

    if lat is not None and lon is not None and merged:
        def _rank_key(pair: Tuple[int, Dict[str, Any]]) -> Tuple[int, float, int]:
            idx, it = pair
            dkm = haversine_m(lat, lon, it["lat"], it["lon"]) / 1000.0
            # Strongly prefer local matches within 80km, then regional within 300km, then global order
            if dkm <= 80.0:
                return (0, round(dkm, 1), idx)
            if dkm <= 300.0:
                return (1, round(dkm, 1), idx)
            return (2, 0.0, idx)

        merged = [it for _, it in sorted(enumerate(merged), key=_rank_key)]

    return merged[: max(1, min(8, limit))]


def _query_overpass(query: str) -> Dict[str, Any]:
    last_err: Optional[Exception] = None
    for mirror in OVERPASS_MIRRORS:
        try:
            resp = requests.post(
                mirror,
                data={"data": query},
                headers={"User-Agent": USER_AGENT},
                timeout=35,
            )
            if resp.status_code == 200:
                data = resp.json()
                if isinstance(data, dict) and "elements" in data:
                    return data
            logger.warning("Overpass %s returned %s", mirror, resp.status_code)
        except Exception as exc:
            last_err = exc
            logger.warning("Overpass %s failed: %s", mirror, exc)
    raise RuntimeError(f"Could not fetch OpenStreetMap running network: {last_err or 'all mirrors busy'}")


def _grid_cell(lat: float, lon: float, step: float = 0.0025) -> Tuple[int, int]:
    """~270m spatial grid bucket."""
    return (int(math.floor(lat / step)), int(math.floor(lon / step)))


def _near_grid(lat: float, lon: float, grid: Set[Tuple[int, int]], step: float = 0.0025) -> bool:
    cx, cy = _grid_cell(lat, lon, step)
    for dx in (-1, 0, 1):
        for dy in (-1, 0, 1):
            if (cx + dx, cy + dy) in grid:
                return True
    return False


def _fetch_osm_running_graph(center_lat: float, center_lon: float, radius_m: int) -> Dict[str, Any]:
    """Download & build a weighted runner graph around (center_lat, center_lon) from OSM."""
    radius_m = max(1200, min(12500, int(radius_m)))
    rad_bucket = int(math.ceil(radius_m / 1500.0) * 1500)
    cache_key = (int(round(center_lat * 50)), int(round(center_lon * 50)), rad_bucket)

    now = time.time()
    with _graph_cache_lock:
        cached = _graph_cache.get(cache_key)
        if cached and (now - cached[0]) < _GRAPH_CACHE_TTL:
            return cached[1]

    # Single compact Overpass query for runnable paths, crossings/signals, beaches/coastlines, rivers, and parks
    ql = f"""
    [out:json][timeout:30];
    (
      way["highway"~"^(footway|path|cycleway|pedestrian|track|living_street|residential|unclassified|tertiary|secondary|primary)$"]["foot"!="no"]["access"!~"^(private|no)$"](around:{rad_bucket},{center_lat},{center_lon});
      node["highway"~"^(crossing|traffic_signals)$"](around:{rad_bucket},{center_lat},{center_lon});
      way["natural"~"^(coastline|beach)$"](around:{rad_bucket + 600},{center_lat},{center_lon});
      way["waterway"~"^(river|canal)$"](around:{rad_bucket + 400},{center_lat},{center_lon});
      way["leisure"~"^(park|nature_reserve|garden)$"](around:{rad_bucket + 300},{center_lat},{center_lon});
    );
    (._;>;);
    out body;
    """
    raw = _query_overpass(ql)
    elements = raw.get("elements") or []

    nodes: Dict[int, Tuple[float, float]] = {}
    explicit_signals: Set[int] = set()
    explicit_crossings: Set[int] = set()
    runnable_ways: List[Dict[str, Any]] = []
    beach_grid: Set[Tuple[int, int]] = set()
    scenic_grid: Set[Tuple[int, int]] = set()

    for el in elements:
        etype = el.get("type")
        if etype == "node":
            nid = el["id"]
            nodes[nid] = (float(el["lat"]), float(el["lon"]))
            tags = el.get("tags") or {}
            hw = tags.get("highway")
            if hw == "traffic_signals":
                explicit_signals.add(nid)
            elif hw == "crossing":
                explicit_crossings.add(nid)
        elif etype == "way":
            tags = el.get("tags") or {}
            nds = el.get("nodes") or []
            if len(nds) < 2:
                continue
            hw = tags.get("highway")
            if hw in ALL_RUNNABLE_HIGHWAYS:
                runnable_ways.append(el)
            nat = tags.get("natural")
            if nat in ("coastline", "beach"):
                el["_is_beach_feature"] = True
                runnable_ways.append(el) if False else None
            elif tags.get("waterway") in ("river", "canal") or tags.get("leisure") in ("park", "nature_reserve", "garden"):
                el["_is_scenic_feature"] = True

    # Populate beach & scenic spatial grids (~270m resolution)
    for el in elements:
        if el.get("type") != "way":
            continue
        tags = el.get("tags") or {}
        nat = tags.get("natural")
        is_beach_feat = nat in ("coastline", "beach")
        is_scenic_feat = (
            tags.get("waterway") in ("river", "canal")
            or tags.get("leisure") in ("park", "nature_reserve", "garden")
        )
        if not (is_beach_feat or is_scenic_feat):
            continue
        for nid in el.get("nodes") or []:
            coord = nodes.get(nid)
            if not coord:
                continue
            cell = _grid_cell(coord[0], coord[1], 0.0025)
            if is_beach_feat:
                beach_grid.add(cell)
            else:
                scenic_grid.add(cell)

    # Track road classes touching each node to detect road crossings accurately
    node_road_classes: Dict[int, Set[str]] = defaultdict(set)
    for way in runnable_ways:
        hw = (way.get("tags") or {}).get("highway", "")
        if hw in CAR_FREE_HIGHWAYS:
            rcls = "car_free"
        elif hw in MAJOR_HIGHWAYS:
            rcls = "major"
        else:
            rcls = "quiet"
        for nid in way.get("nodes") or []:
            node_road_classes[nid].add(rcls)

    major_crossing_nodes: Set[int] = set(explicit_signals)
    minor_crossing_nodes: Set[int] = set(explicit_crossings) - major_crossing_nodes

    for nid, classes in node_road_classes.items():
        if "major" in classes and ("car_free" in classes or "quiet" in classes):
            major_crossing_nodes.add(nid)
            minor_crossing_nodes.discard(nid)
        elif "car_free" in classes and "quiet" in classes:
            if nid not in major_crossing_nodes:
                minor_crossing_nodes.add(nid)

    # Build adjacency list: adj[u] = [(v, dist_m, flags_int), ...]
    # flags bitmask: 1=beach, 2=scenic/park, 4=car_free, 8=major_road, 16=quiet_road
    adj: Dict[int, List[Tuple[int, float, int]]] = defaultdict(list)
    active_nodes: Dict[int, Tuple[float, float]] = {}

    for way in runnable_ways:
        tags = way.get("tags") or {}
        hw = tags.get("highway", "")
        name_low = (tags.get("name") or tags.get("name:en") or "").lower()
        is_promenade_name = any(
            kw in name_low for kw in ("beach", "promenade", "tayelet", "boardwalk", "coast", "marina", "sea", "טיילת", "חוף")
        )
        base_flags = 0
        if hw in CAR_FREE_HIGHWAYS:
            base_flags |= 4
        elif hw in MAJOR_HIGHWAYS:
            base_flags |= 8
        else:
            base_flags |= 16

        nds = way.get("nodes") or []
        for i in range(len(nds) - 1):
            u, v = nds[i], nds[i + 1]
            cu, cv = nodes.get(u), nodes.get(v)
            if not cu or not cv or u == v:
                continue
            d_m = haversine_m(cu[0], cu[1], cv[0], cv[1])
            if d_m < 0.5 or d_m > 1200:
                continue
            mid_lat = (cu[0] + cv[0]) * 0.5
            mid_lon = (cu[1] + cv[1]) * 0.5
            flags = base_flags
            if is_promenade_name or _near_grid(mid_lat, mid_lon, beach_grid, 0.0025):
                flags |= 1
            if _near_grid(mid_lat, mid_lon, scenic_grid, 0.0025):
                flags |= 2

            adj[u].append((v, d_m, flags))
            adj[v].append((u, d_m, flags))
            active_nodes[u] = cu
            active_nodes[v] = cv

    graph = {
        "nodes": active_nodes,
        "adj": dict(adj),
        "major_crossings": major_crossing_nodes,
        "minor_crossings": minor_crossing_nodes,
        "has_beach": bool(beach_grid),
    }

    with _graph_cache_lock:
        if len(_graph_cache) > 12:
            oldest = min(_graph_cache.items(), key=lambda kv: kv[1][0])[0]
            _graph_cache.pop(oldest, None)
        _graph_cache[cache_key] = (now, graph)

    logger.info(
        "Built OSM running graph: %d nodes, beach=%s, major_crossings=%d",
        len(active_nodes),
        bool(beach_grid),
        len(major_crossing_nodes),
    )
    return graph


def _snap_nearest_node(graph: Dict[str, Any], lat: float, lon: float) -> Optional[int]:
    best_id = None
    best_d = 1e12
    for nid, (nlat, nlon) in graph["nodes"].items():
        if abs(nlat - lat) > 0.02 or abs(nlon - lon) > 0.02:
            continue
        d = haversine_m(lat, lon, nlat, nlon)
        if d < best_d:
            best_d = d
            best_id = nid
    return best_id


def _edge_weight(
    dist_m: float,
    flags: int,
    dest_node: int,
    major_crossings: Set[int],
    minor_crossings: Set[int],
    prefer_beach: bool,
    avoid_crossings: bool,
    penalized_edges: Optional[Set[Tuple[int, int]]] = None,
    edge_pair: Optional[Tuple[int, int]] = None,
    in_penalized_corridor: bool = False,
) -> float:
    is_beach = bool(flags & 1)
    is_scenic = bool(flags & 2)
    is_car_free = bool(flags & 4)
    is_major = bool(flags & 8)

    mult = 1.0
    if prefer_beach and is_beach:
        mult = 0.36 if is_car_free else 0.55
    elif is_scenic and is_car_free:
        mult = 0.58
    elif is_car_free:
        mult = 0.72
    elif is_major:
        mult = 2.6 if avoid_crossings else 1.5
    else:
        mult = 1.15

    # Strongly discourage retracing already-run edges or hugging the same corridor so round trips stay circular
    if penalized_edges and edge_pair and edge_pair in penalized_edges:
        mult *= 8.0
    elif in_penalized_corridor:
        mult *= 2.8

    crossing_pen = 0.0
    if avoid_crossings:
        if dest_node in major_crossings:
            crossing_pen = 220.0
        elif dest_node in minor_crossings:
            crossing_pen = 75.0

    return dist_m * mult + crossing_pen


def _corridor_cells(
    graph: Dict[str, Any],
    node_path: List[int],
    exclude_endpoints_m: float = 180.0,
    step: float = 0.0012,
) -> Set[Tuple[int, int]]:
    """Build ~130m spatial grid cells along the middle of a path to push return legs into a wide circular loop."""
    if len(node_path) < 4:
        return set()
    nodes = graph["nodes"]
    c_start = nodes[node_path[0]]
    c_end = nodes[node_path[-1]]
    cells: Set[Tuple[int, int]] = set()
    for nid in node_path[1:-1]:
        lat, lon = nodes[nid]
        if (
            haversine_m(lat, lon, c_start[0], c_start[1]) < exclude_endpoints_m
            or haversine_m(lat, lon, c_end[0], c_end[1]) < exclude_endpoints_m
        ):
            continue
        cells.add(_grid_cell(lat, lon, step))
    return cells


def _dijkstra_tree(
    graph: Dict[str, Any],
    start_node: int,
    max_actual_dist_m: float,
    prefer_beach: bool,
    avoid_crossings: bool,
    target_node: Optional[int] = None,
    penalized_edges: Optional[Set[Tuple[int, int]]] = None,
    penalized_cells: Optional[Set[Tuple[int, int]]] = None,
) -> Tuple[Dict[int, float], Dict[int, float], Dict[int, int]]:
    """Run runner-weighted Dijkstra, returning (cost_map, actual_dist_map, parent_map)."""
    adj = graph["adj"]
    nodes = graph["nodes"]
    maj = graph["major_crossings"]
    minc = graph["minor_crossings"]

    best_cost: Dict[int, float] = {start_node: 0.0}
    actual_dist: Dict[int, float] = {start_node: 0.0}
    parent: Dict[int, int] = {}
    pq: List[Tuple[float, float, int]] = [(0.0, 0.0, start_node)]

    while pq:
        cost, adist, u = heapq.heappop(pq)
        if cost > best_cost.get(u, 1e18):
            continue
        if target_node is not None and u == target_node:
            break
        if adist > max_actual_dist_m:
            continue
        for v, d_m, flags in adj.get(u, ()):
            new_adist = adist + d_m
            if new_adist > max_actual_dist_m * 1.15:
                continue
            pair = (u, v) if u < v else (v, u)
            in_corr = False
            if penalized_cells:
                cv = nodes.get(v)
                if cv is not None and _grid_cell(cv[0], cv[1], 0.0012) in penalized_cells:
                    in_corr = True
            w = _edge_weight(
                d_m, flags, v, maj, minc, prefer_beach, avoid_crossings, penalized_edges, pair, in_corr
            )
            nc = cost + w
            if nc < best_cost.get(v, 1e18):
                best_cost[v] = nc
                actual_dist[v] = new_adist
                parent[v] = u
                heapq.heappush(pq, (nc, new_adist, v))

    return best_cost, actual_dist, parent


def _reconstruct_path(parent: Dict[int, int], start_node: int, end_node: int) -> List[int]:
    if end_node != start_node and end_node not in parent:
        return []
    path = [end_node]
    cur = end_node
    guard = 0
    while cur != start_node and guard < 20000:
        cur = parent.get(cur)
        if cur is None:
            return []
        path.append(cur)
        guard += 1
    path.reverse()
    return path


def _evaluate_route(
    graph: Dict[str, Any],
    node_path: List[int],
    target_m: float,
    prefer_beach: bool,
    avoid_crossings: bool,
    route_kind: str,
) -> Dict[str, Any]:
    """Compute exact distance, beach %, car-free %, road crossings, score, and map coordinates."""
    adj = graph["adj"]
    nodes = graph["nodes"]
    maj = graph["major_crossings"]
    minc = graph["minor_crossings"]

    # Fast lookup for edge (u, v) -> (dist, flags)
    total_m = 0.0
    beach_m = 0.0
    scenic_m = 0.0
    car_free_m = 0.0
    retrace_m = 0.0
    seen_edges: Set[Tuple[int, int]] = set()
    major_x = 0
    minor_x = 0
    crossing_coords: List[List[float]] = []

    # Avoid counting consecutive crossing nodes within 30m of each other as multiple separate intersections
    last_crossing_coord: Optional[Tuple[float, float]] = None

    for i in range(len(node_path) - 1):
        u, v = node_path[i], node_path[i + 1]
        d_m = 0.0
        flags = 0
        for nb, ed, ef in adj.get(u, ()):
            if nb == v:
                d_m = ed
                flags = ef
                break
        if d_m <= 0:
            cu, cv = nodes[u], nodes[v]
            d_m = haversine_m(cu[0], cu[1], cv[0], cv[1])
        total_m += d_m
        epair = (u, v) if u < v else (v, u)
        if epair in seen_edges:
            retrace_m += d_m
        else:
            seen_edges.add(epair)
        if flags & 1:
            beach_m += d_m
        if flags & 2:
            scenic_m += d_m
        if flags & 4:
            car_free_m += d_m

        if i > 0 and (v in maj or v in minc):
            cv = nodes[v]
            if last_crossing_coord is None or haversine_m(last_crossing_coord[0], last_crossing_coord[1], cv[0], cv[1]) > 35.0:
                if v in maj:
                    major_x += 1
                else:
                    minor_x += 1
                crossing_coords.append([round(cv[0], 6), round(cv[1], 6)])
                last_crossing_coord = cv

    dist_km = round(total_m / 1000.0, 2)
    beach_pct = int(round(100.0 * beach_m / max(1.0, total_m)))
    scenic_pct = int(round(100.0 * max(beach_m, scenic_m) / max(1.0, total_m)))
    car_free_pct = int(round(100.0 * car_free_m / max(1.0, total_m)))
    retrace_pct = int(round(100.0 * retrace_m / max(1.0, total_m)))
    total_crossings = major_x + minor_x
    crossings_per_km = total_crossings / max(0.5, dist_km)
    dist_err_frac = abs(total_m - target_m) / max(500.0, target_m)

    # 0-100 runner quality score (strongly favors circularity over back-and-forth retracing)
    score = 54.0
    if prefer_beach:
        score += beach_pct * 0.36
    score += car_free_pct * 0.22
    score += (scenic_pct - beach_pct) * 0.08 if scenic_pct > beach_pct else 0.0
    if avoid_crossings:
        score -= (major_x * 4.5 + minor_x * 1.8) / max(1.0, dist_km / 5.0)
    else:
        score -= crossings_per_km * 1.5
    score -= dist_err_frac * 45.0
    score -= retrace_pct * 1.15
    score_int = int(max(15, min(99, round(score))))

    # Simplify coordinate list cleanly (keep every ~15-20m or sharp turn so JSON stays fast & crisp)
    coords: List[List[float]] = []
    for idx, nid in enumerate(node_path):
        lat, lon = nodes[nid]
        if idx == 0 or idx == len(node_path) - 1:
            coords.append([round(lat, 6), round(lon, 6)])
        else:
            prev = coords[-1]
            if haversine_m(prev[0], prev[1], lat, lon) >= 18.0:
                coords.append([round(lat, 6), round(lon, 6)])

    # Build Google Maps deep link with up to 9 sampled waypoints so Google Maps mirrors our route
    gmaps_url = _build_google_maps_url(coords)

    # Build crisp descriptive badge
    highlights = []
    if beach_pct >= 20:
        highlights.append(f"{beach_pct}% Beach")
    elif car_free_pct >= 45:
        highlights.append(f"{car_free_pct}% Car-Free")
    highlights.append(f"{total_crossings} crossing" + ("" if total_crossings == 1 else "s"))
    summary = " · ".join(highlights)

    return {
        "kind": route_kind,
        "distance_km": dist_km,
        "estimated_duration_min": int(round(dist_km * 5.4)),
        "road_crossings": total_crossings,
        "major_crossings": major_x,
        "minor_crossings": minor_x,
        "beach_percent": beach_pct,
        "car_free_percent": car_free_pct,
        "retrace_percent": retrace_pct,
        "score": score_int,
        "summary": summary,
        "points": coords,
        "crossing_points": crossing_coords[:40],
        "google_maps_url": gmaps_url,
    }


def _build_google_maps_url(coords: List[List[float]]) -> str:
    if len(coords) < 2:
        return "https://www.google.com/maps"
    orig = f"{coords[0][0]},{coords[0][1]}"
    dest = f"{coords[-1][0]},{coords[-1][1]}"
    # Sample up to 7 intermediate waypoints evenly
    mid_pts = coords[1:-1]
    waypoints = []
    if mid_pts:
        count = min(7, len(mid_pts))
        step = len(mid_pts) / float(count + 1)
        for i in range(1, count + 1):
            pt = mid_pts[min(len(mid_pts) - 1, int(round(i * step)))]
            waypoints.append(f"{pt[0]},{pt[1]}")
    url = f"https://www.google.com/maps/dir/?api=1&origin={orig}&destination={dest}&travelmode=walking"
    if waypoints:
        url += "&waypoints=" + "|".join(waypoints)
    return url


def _path_edges(node_path: List[int]) -> Set[Tuple[int, int]]:
    return {
        (node_path[i], node_path[i + 1]) if node_path[i] < node_path[i + 1] else (node_path[i + 1], node_path[i])
        for i in range(len(node_path) - 1)
    }


def plan_running_routes(
    start_lat: float,
    start_lon: float,
    distance_km: float,
    mode: str = "round_trip",
    prefer_beach: bool = True,
    avoid_crossings: bool = True,
    end_lat: Optional[float] = None,
    end_lon: Optional[float] = None,
    via_lat: Optional[float] = None,
    via_lon: Optional[float] = None,
) -> Dict[str, Any]:
    """Optimize up to 3 running routes minimizing road crossings and prioritizing beachfront/parks."""
    distance_km = max(1.5, min(30.0, float(distance_km)))
    target_m = distance_km * 1000.0
    has_explicit_end = end_lat is not None and end_lon is not None
    has_via = via_lat is not None and via_lon is not None
    # Setting an explicit stop point naturally implies One-Way (Start -> [Mid] -> Stop)
    clean_mode = "one_way" if (str(mode).lower() == "one_way" or has_explicit_end) else "round_trip"

    anchor_pts: List[Tuple[float, float]] = [(start_lat, start_lon)]
    if has_via:
        anchor_pts.append((float(via_lat), float(via_lon)))
    if has_explicit_end:
        anchor_pts.append((float(end_lat), float(end_lon)))

    if len(anchor_pts) > 1:
        min_lat = min(p[0] for p in anchor_pts)
        max_lat = max(p[0] for p in anchor_pts)
        min_lon = min(p[1] for p in anchor_pts)
        max_lon = max(p[1] for p in anchor_pts)
        center_lat = (min_lat + max_lat) * 0.5
        center_lon = (min_lon + max_lon) * 0.5
        span_r = max(haversine_m(center_lat, center_lon, p[0], p[1]) for p in anchor_pts)
        extra = 1600.0 if has_explicit_end else max(1600.0, target_m * 0.35)
        radius_m = int(max(1800, min(12500, span_r + extra)))
        graph = _fetch_osm_running_graph(center_lat, center_lon, radius_m)
    else:
        factor = 0.58 if clean_mode == "round_trip" else 0.95
        radius_m = int(max(1800, min(11500, target_m * factor + 800)))
        graph = _fetch_osm_running_graph(start_lat, start_lon, radius_m)

    start_node = _snap_nearest_node(graph, start_lat, start_lon)
    if start_node is None:
        raise ValueError("No runnable paths found near that starting point. Try dropping the pin closer to a road or promenade.")

    via_node: Optional[int] = None
    if has_via:
        via_node = _snap_nearest_node(graph, float(via_lat), float(via_lon))
        if via_node is None:
            raise ValueError("No runnable paths found near your middle waypoint. Try pinning closer to a path or street.")

    end_node: Optional[int] = None
    if has_explicit_end:
        end_node = _snap_nearest_node(graph, float(end_lat), float(end_lon))
        if end_node is None:
            raise ValueError("No runnable paths found near your stop point. Try pinning closer to a path or street.")

    start_coord = graph["nodes"][start_node]
    candidates: List[Dict[str, Any]] = []

    if has_explicit_end and end_node is not None and has_via and via_node is not None:
        # CASE 1: Start -> Middle Waypoint -> Stop Point
        max_leg = max(target_m * 2.2, 28000.0)
        _, dist1_map, p1 = _dijkstra_tree(graph, start_node, max_leg, prefer_beach, avoid_crossings, target_node=via_node)
        leg1 = _reconstruct_path(p1, start_node, via_node)
        if leg1:
            _, dist2_map, p2 = _dijkstra_tree(
                graph, via_node, max_leg, prefer_beach, avoid_crossings, target_node=end_node
            )
            leg2 = _reconstruct_path(p2, via_node, end_node)
            if leg2:
                full1 = leg1 + leg2[1:]
                actual_len = dist1_map.get(via_node, 0.0) + dist2_map.get(end_node, 0.0)
                r1 = _evaluate_route(graph, full1, max(actual_len, 1000.0), prefer_beach, avoid_crossings, "Point-to-Point via Midpoint")
                r1["name"] = "Best Scenic via Midpoint"
                candidates.append(r1)

                # Alternate: Direct low-crossing or alternate streets
                used = _path_edges(full1)
                _, d1b, p1b = _dijkstra_tree(
                    graph, start_node, max_leg, False, avoid_crossings, target_node=via_node, penalized_edges=used
                )
                l1b = _reconstruct_path(p1b, start_node, via_node)
                _, d2b, p2b = _dijkstra_tree(
                    graph, via_node, max_leg, False, avoid_crossings, target_node=end_node, penalized_edges=used
                )
                l2b = _reconstruct_path(p2b, via_node, end_node)
                if l1b and l2b:
                    full2 = l1b + l2b[1:]
                    if full2 != full1:
                        actual2 = d1b.get(via_node, 0.0) + d2b.get(end_node, 0.0)
                        r2 = _evaluate_route(graph, full2, max(actual2, 1000.0), prefer_beach, avoid_crossings, "Alternate via Midpoint")
                        r2["name"] = "Alternate Low-Crossing"
                        candidates.append(r2)

    elif has_explicit_end and end_node is not None:
        # CASE 2: Start -> Stop Point (no Middle Point)
        max_leg = max(target_m * 2.2, 28000.0)
        _, d1_map, parent1 = _dijkstra_tree(
            graph, start_node, max_leg, prefer_beach, avoid_crossings, target_node=end_node
        )
        path1 = _reconstruct_path(parent1, start_node, end_node)
        if path1:
            actual_len = d1_map.get(end_node, target_m)
            r1 = _evaluate_route(graph, path1, max(actual_len, 1000.0), prefer_beach, avoid_crossings, "One-Way Optimized")
            r1["name"] = "Best Scenic Low-Crossing"
            candidates.append(r1)
        _, d2_map, parent2 = _dijkstra_tree(
            graph, start_node, max_leg, False, avoid_crossings, target_node=end_node
        )
        path2 = _reconstruct_path(parent2, start_node, end_node)
        if path2 and path2 != path1:
            actual_len2 = d2_map.get(end_node, target_m)
            r2 = _evaluate_route(graph, path2, max(actual_len2, 1000.0), prefer_beach, avoid_crossings, "One-Way Direct")
            r2["name"] = "Direct Low-Crossing"
            candidates.append(r2)

    elif clean_mode == "one_way" and has_via and via_node is not None:
        # CASE 3: One-Way Start -> Middle Waypoint -> Auto Scenic Finish to hit target_m
        _, dist1_map, p1 = _dijkstra_tree(
            graph, start_node, max(target_m * 1.35, 18000.0), prefer_beach, avoid_crossings, target_node=via_node
        )
        leg1 = _reconstruct_path(p1, start_node, via_node)
        if leg1:
            d1 = dist1_map.get(via_node, 0.0)
            rem = target_m - d1
            if rem < 450.0:
                ev = _evaluate_route(graph, leg1, max(d1, 1000.0), prefer_beach, avoid_crossings, "One-Way to Midpoint")
                ev["name"] = "Scenic to Midpoint"
                candidates.append(ev)
            else:
                leg1_edges = _path_edges(leg1)
                cost2, dist2, parent2 = _dijkstra_tree(
                    graph, via_node, rem * 1.18, prefer_beach, avoid_crossings, penalized_edges=leg1_edges
                )
                via_coord = graph["nodes"][via_node]
                sector_best: Dict[int, Tuple[float, int]] = {}
                for nid, d_m in dist2.items():
                    if d_m < rem * 0.85 or d_m > rem * 1.12:
                        continue
                    lat, lon = graph["nodes"][nid]
                    sector = int(bearing_deg(via_coord[0], via_coord[1], lat, lon) // 45)
                    ratio = cost2[nid] / max(1.0, d_m)
                    if sector not in sector_best or ratio < sector_best[sector][0]:
                        sector_best[sector] = (ratio, nid)
                sector_names = ["North", "NE", "East", "SE", "South", "SW", "West", "NW"]
                for sector, (_, end_nid) in sorted(sector_best.items(), key=lambda kv: kv[1][0])[:4]:
                    leg2 = _reconstruct_path(parent2, via_node, end_nid)
                    if len(leg2) < 3:
                        continue
                    ev = _evaluate_route(graph, leg1 + leg2[1:], target_m, prefer_beach, avoid_crossings, "One-Way via Midpoint")
                    ev["name"] = f"{sector_names[sector]} via Midpoint"
                    candidates.append(ev)
                if not candidates:
                    ev = _evaluate_route(graph, leg1, max(d1, 1000.0), prefer_beach, avoid_crossings, "One-Way to Midpoint")
                    ev["name"] = "Scenic to Midpoint"
                    candidates.append(ev)

    elif clean_mode == "round_trip" and has_via and via_node is not None:
        # CASE 4: Circular Round Trip Start -> Middle Waypoint -> (Side Swing) -> Start
        _, dist1_map, p1 = _dijkstra_tree(
            graph, start_node, max(target_m * 0.9, 16000.0), prefer_beach, avoid_crossings, target_node=via_node
        )
        leg1 = _reconstruct_path(p1, start_node, via_node)
        if leg1:
            d1 = dist1_map.get(via_node, 0.0)
            leg1_edges = _path_edges(leg1)
            leg1_cells = _corridor_cells(graph, leg1)

            # Option A: Direct Circular Loop (start -> via -> start, strongly avoiding outbound corridor)
            _, _, ret_parent = _dijkstra_tree(
                graph,
                via_node,
                max(target_m * 1.15, d1 * 1.8 + 2000.0),
                prefer_beach,
                avoid_crossings,
                target_node=start_node,
                penalized_edges=leg1_edges,
                penalized_cells=leg1_cells,
            )
            inbound = _reconstruct_path(ret_parent, via_node, start_node)
            direct_loop_m = 0.0
            if len(inbound) >= 3:
                loop_nodes = leg1 + inbound[1:]
                ev_loop = _evaluate_route(graph, loop_nodes, target_m, prefer_beach, avoid_crossings, "Circular Loop via Mid")
                direct_loop_m = ev_loop["distance_km"] * 1000.0
                ev_loop["name"] = (
                    "Beach Circular via Mid" if ev_loop["beach_percent"] >= 25 else "Circular Loop via Mid"
                )
                candidates.append(ev_loop)

            # Option B: Wide 3-point Circular Loop (Start -> Via -> Side Anchor -> Start) to hit target distance cleanly
            if direct_loop_m < target_m * 0.94 and target_m - d1 > 1000.0:
                extra_budget = max(900.0, (target_m - d1) * 0.62)
                ext_cost, ext_dist, ext_parent = _dijkstra_tree(
                    graph,
                    via_node,
                    extra_budget * 1.18,
                    prefer_beach,
                    avoid_crossings,
                    penalized_edges=leg1_edges,
                    penalized_cells=leg1_cells,
                )
                via_coord = graph["nodes"][via_node]
                home_bearing = bearing_deg(via_coord[0], via_coord[1], start_coord[0], start_coord[1])
                sector_ext: Dict[int, Tuple[float, int]] = {}
                for nid, d_ext in ext_dist.items():
                    if d_ext < 400.0:
                        continue
                    nlat, nlon = graph["nodes"][nid]
                    # Prefer side swings (at least 30 deg off the direct Via->Start line) so loop stays wide & circular
                    b_ext = bearing_deg(via_coord[0], via_coord[1], nlat, nlon)
                    ang_diff = abs(((b_ext - home_bearing + 180.0) % 360.0) - 180.0)
                    if ang_diff < 28.0:
                        continue
                    est_total = d1 + d_ext + haversine_m(nlat, nlon, start_coord[0], start_coord[1]) * 1.18
                    if abs(est_total - target_m) > max(1300.0, target_m * 0.24):
                        continue
                    sector = int(b_ext // 60)
                    ratio = ext_cost[nid] / max(1.0, d_ext)
                    if sector not in sector_ext or ratio < sector_ext[sector][0]:
                        sector_ext[sector] = (ratio, nid)

                ext_sector_names = ["North", "NE", "SE", "South", "SW", "NW"]
                for sec_idx, (_, ext_nid) in sorted(sector_ext.items(), key=lambda kv: kv[1][0])[:4]:
                    mid_ext = _reconstruct_path(ext_parent, via_node, ext_nid)
                    if len(mid_ext) < 3:
                        continue
                    out_full = leg1 + mid_ext[1:]
                    out_edges = _path_edges(out_full)
                    out_cells = _corridor_cells(graph, out_full)
                    _, _, ret2_parent = _dijkstra_tree(
                        graph,
                        ext_nid,
                        target_m * 0.85,
                        prefer_beach,
                        avoid_crossings,
                        target_node=start_node,
                        penalized_edges=out_edges,
                        penalized_cells=out_cells,
                    )
                    ret2 = _reconstruct_path(ret2_parent, ext_nid, start_node)
                    if len(ret2) >= 3:
                        ev_ext = _evaluate_route(
                            graph, out_full + ret2[1:], target_m, prefer_beach, avoid_crossings, "Circular Loop via Mid"
                        )
                        if ev_ext["retrace_percent"] <= 28 and abs(ev_ext["distance_km"] - distance_km) <= max(1.5, distance_km * 0.24):
                            dir_lbl = ext_sector_names[sec_idx % len(ext_sector_names)]
                            ev_ext["name"] = (
                                f"{dir_lbl} Beach Circle via Mid" if ev_ext["beach_percent"] >= 25 else f"{dir_lbl} Circle via Mid"
                            )
                            candidates.append(ev_ext)

            # Fallback ONLY if no circular loop could be constructed (e.g. dead-end peninsula)
            if not candidates:
                ob_nodes = leg1 + list(reversed(leg1[:-1]))
                ev_ob = _evaluate_route(graph, ob_nodes, target_m, prefer_beach, avoid_crossings, "Out & Back via Midpoint")
                ev_ob["name"] = "Beach Out & Back" if ev_ob["beach_percent"] >= 25 else "Out & Back via Midpoint"
                candidates.append(ev_ob)

    elif clean_mode == "one_way":
        # Auto-pick best destinations across distinct compass sectors at ~target_m
        cost_map, dist_map, parent_map = _dijkstra_tree(
            graph, start_node, target_m * 1.12, prefer_beach, avoid_crossings
        )
        sector_best: Dict[int, Tuple[float, int]] = {}
        for nid, d_m in dist_map.items():
            if d_m < target_m * 0.93 or d_m > target_m * 1.06:
                continue
            lat, lon = graph["nodes"][nid]
            sector = int(bearing_deg(start_coord[0], start_coord[1], lat, lon) // 45)
            # Lower cost-per-meter = more beach & fewer road crossings!
            ratio = cost_map[nid] / max(1.0, d_m)
            if sector not in sector_best or ratio < sector_best[sector][0]:
                sector_best[sector] = (ratio, nid)

        sector_names = ["North", "NE", "East", "SE", "South", "SW", "West", "NW"]
        for sector, (_, end_nid) in sorted(sector_best.items(), key=lambda kv: kv[1][0])[:5]:
            path = _reconstruct_path(parent_map, start_node, end_nid)
            if len(path) < 4:
                continue
            ev = _evaluate_route(graph, path, target_m, prefer_beach, avoid_crossings, "One-Way")
            ev["name"] = f"{sector_names[sector]} Coastal" if ev["beach_percent"] >= 25 else f"{sector_names[sector]} Scenic"
            candidates.append(ev)

    else:
        # ROUND TRIP: Build genuine circular loops (3-point triangles Start -> A -> B -> Start)
        # avoiding back-and-forth retracing!
        cost_map, dist_map, parent_map = _dijkstra_tree(
            graph, start_node, target_m * 0.56, prefer_beach, avoid_crossings
        )

        # 1) Gather best circle-corner anchors in each of 8 compass sectors at ~24%..38% of target_m
        tri_anchors: Dict[int, Tuple[float, int, float]] = {}
        far_anchors: Dict[int, Tuple[float, int]] = {}
        for nid, d_m in dist_map.items():
            lat, lon = graph["nodes"][nid]
            sector = int(bearing_deg(start_coord[0], start_coord[1], lat, lon) // 45)
            ratio = cost_map[nid] / max(1.0, d_m)
            if target_m * 0.24 <= d_m <= target_m * 0.38:
                if sector not in tri_anchors or ratio < tri_anchors[sector][0]:
                    tri_anchors[sector] = (ratio, nid, d_m)
            if target_m * 0.40 <= d_m <= target_m * 0.50:
                if sector not in far_anchors or ratio < far_anchors[sector][0]:
                    far_anchors[sector] = (ratio, nid)

        sector_names = ["North", "NE", "East", "SE", "South", "SW", "West", "NW"]

        # Primary: 3-point Circular Triangle Loops (Start -> Anchor A -> Anchor B -> Start)
        tried_pairs: Set[Tuple[int, int]] = set()
        sorted_tri = sorted(tri_anchors.items(), key=lambda kv: kv[1][0])
        for sec_a, (_, nid_a, da) in sorted_tri[:5]:
            leg1 = _reconstruct_path(parent_map, start_node, nid_a)
            if len(leg1) < 4:
                continue
            coord_a = graph["nodes"][nid_a]
            leg1_edges = _path_edges(leg1)
            leg1_cells = _corridor_cells(graph, leg1)

            # Pick companion corners 45°..135° away (clockwise & counterclockwise) for a wide circle
            for delta in (1, 2, -1, -2):
                sec_b = (sec_a + delta) % 8
                if sec_b not in tri_anchors:
                    continue
                pair_key = (min(sec_a, sec_b), max(sec_a, sec_b))
                if pair_key in tried_pairs:
                    continue
                _, nid_b, db = tri_anchors[sec_b]
                coord_b = graph["nodes"][nid_b]
                crow_ab = haversine_m(coord_a[0], coord_a[1], coord_b[0], coord_b[1])
                if crow_ab < target_m * 0.14 or crow_ab > target_m * 0.46:
                    continue
                tried_pairs.add(pair_key)

                # Leg 2: A -> B (penalizing Leg 1 edges & corridor)
                _, d2_map, p2 = _dijkstra_tree(
                    graph,
                    nid_a,
                    target_m * 0.52,
                    prefer_beach,
                    avoid_crossings,
                    target_node=nid_b,
                    penalized_edges=leg1_edges,
                    penalized_cells=leg1_cells,
                )
                leg2 = _reconstruct_path(p2, nid_a, nid_b)
                if len(leg2) < 3:
                    continue
                out12 = leg1 + leg2[1:]
                used12_edges = _path_edges(out12)
                used12_cells = _corridor_cells(graph, out12)

                # Leg 3: B -> Start (penalizing Leg 1 + Leg 2 edges & corridor)
                _, _, p3 = _dijkstra_tree(
                    graph,
                    nid_b,
                    target_m * 0.54,
                    prefer_beach,
                    avoid_crossings,
                    target_node=start_node,
                    penalized_edges=used12_edges,
                    penalized_cells=used12_cells,
                )
                leg3 = _reconstruct_path(p3, nid_b, start_node)
                if len(leg3) < 3:
                    continue

                circle_nodes = out12 + leg3[1:]
                ev_circle = _evaluate_route(graph, circle_nodes, target_m, prefer_beach, avoid_crossings, "Circular Loop")
                if ev_circle["retrace_percent"] <= 22 and abs(ev_circle["distance_km"] - distance_km) <= max(1.3, distance_km * 0.22):
                    ev_circle["name"] = (
                        f"{sector_names[sec_a]} Beach Circle"
                        if ev_circle["beach_percent"] >= 25
                        else f"{sector_names[sec_a]}–{sector_names[sec_b]} Circle"
                    )
                    candidates.append(ev_circle)

        # Secondary: Wide 2-anchor circular loops with heavy corridor separation (only if low retrace!)
        for sector, (_, anchor_nid) in sorted(far_anchors.items(), key=lambda kv: kv[1][0])[:4]:
            outbound = _reconstruct_path(parent_map, start_node, anchor_nid)
            if len(outbound) < 4:
                continue
            out_edges = _path_edges(outbound)
            out_cells = _corridor_cells(graph, outbound)
            _, _, ret_parent = _dijkstra_tree(
                graph,
                anchor_nid,
                target_m * 0.72,
                prefer_beach,
                avoid_crossings,
                target_node=start_node,
                penalized_edges=out_edges,
                penalized_cells=out_cells,
            )
            inbound = _reconstruct_path(ret_parent, anchor_nid, start_node)
            if len(inbound) >= 4:
                loop_nodes = outbound + inbound[1:]
                ev_loop = _evaluate_route(graph, loop_nodes, target_m, prefer_beach, avoid_crossings, "Circular Loop")
                if ev_loop["retrace_percent"] <= 22 and abs(ev_loop["distance_km"] - distance_km) <= max(1.2, distance_km * 0.22):
                    ev_loop["name"] = (
                        f"{sector_names[sector]} Beach Loop"
                        if ev_loop["beach_percent"] >= 25
                        else f"{sector_names[sector]} Park/Path Loop"
                    )
                    candidates.append(ev_loop)

        # Last-resort fallback ONLY if zero circular loops could be formed (e.g. narrow dead-end pier)
        if not candidates:
            for sector, (_, anchor_nid) in sorted(far_anchors.items(), key=lambda kv: kv[1][0])[:3]:
                outbound = _reconstruct_path(parent_map, start_node, anchor_nid)
                if len(outbound) < 4:
                    continue
                out_back_nodes = outbound + list(reversed(outbound[:-1]))
                ev_ob = _evaluate_route(graph, out_back_nodes, target_m, prefer_beach, avoid_crossings, "Out & Back")
                if abs(ev_ob["distance_km"] - distance_km) <= max(1.0, distance_km * 0.18):
                    ev_ob["name"] = (
                        f"{sector_names[sector]} Beach Out & Back"
                        if ev_ob["beach_percent"] >= 25
                        else f"{sector_names[sector]} Out & Back"
                    )
                    candidates.append(ev_ob)

    if not candidates:
        raise ValueError(
            "Could not build a route of that exact distance here. Try adjusting distance or moving the start pin slightly."
        )

    # Sort by runner quality score descending and deduplicate near-identical routes
    candidates.sort(key=lambda c: (c["score"], -abs(c["distance_km"] - distance_km)), reverse=True)
    selected: List[Dict[str, Any]] = []
    for cand in candidates:
        if len(selected) >= 3:
            break
        # Ensure variety between alternatives
        is_dup = any(
            abs(cand["distance_km"] - s["distance_km"]) < 0.25
            and cand["kind"] == s["kind"]
            and cand["road_crossings"] == s["road_crossings"]
            and cand["beach_percent"] == s["beach_percent"]
            for s in selected
        )
        if not is_dup:
            cand["id"] = f"route_{len(selected) + 1}"
            selected.append(cand)

    return {
        "mode": clean_mode,
        "target_distance_km": distance_km,
        "start": {"lat": round(start_coord[0], 6), "lon": round(start_coord[1], 6)},
        "has_beach_nearby": graph["has_beach"],
        "routes": selected,
    }


def build_gpx_string(name: str, points: List[List[float]]) -> str:
    safe_name = xml_escape((name or "Garmin Live Run Route")[:64])
    trkpts = "\n".join(
        f'      <trkpt lat="{pt[0]:.6f}" lon="{pt[1]:.6f}"></trkpt>'
        for pt in points
        if isinstance(pt, (list, tuple)) and len(pt) >= 2
    )
    return (
        '<?xml version="1.0" encoding="UTF-8"?>\n'
        '<gpx version="1.1" creator="Garmin Live Dashboard" xmlns="http://www.topografix.com/GPX/1/1">\n'
        "  <trk>\n"
        f"    <name>{safe_name}</name>\n"
        "    <type>running</type>\n"
        "    <trkseg>\n"
        f"{trkpts}\n"
        "    </trkseg>\n"
        "  </trk>\n"
        "</gpx>\n"
    )


def _simplify_gps_points(
    raw_points: List[Tuple[float, float]],
    min_step_m: float = 25.0,
    max_points: int = 280,
) -> List[List[float]]:
    """Downsample GPS track points for compact storage, crisp map display, and GPX export."""
    cleaned: List[Tuple[float, float]] = []
    for lat, lon in raw_points:
        if not (-90.0 <= lat <= 90.0 and -180.0 <= lon <= 180.0):
            continue
        if abs(lat) < 0.0001 and abs(lon) < 0.0001:
            continue
        cleaned.append((lat, lon))
    if len(cleaned) < 2:
        return []

    out: List[List[float]] = [[round(cleaned[0][0], 6), round(cleaned[0][1], 6)]]
    for lat, lon in cleaned[1:-1]:
        prev = out[-1]
        if haversine_m(prev[0], prev[1], lat, lon) >= min_step_m:
            out.append([round(lat, 6), round(lon, 6)])
    end_lat, end_lon = round(cleaned[-1][0], 6), round(cleaned[-1][1], 6)
    if out[-1] != [end_lat, end_lon]:
        out.append([end_lat, end_lon])

    if len(out) > max_points:
        step = (len(out) - 1) / float(max_points - 1)
        sampled = [out[int(round(i * step))] for i in range(max_points - 1)]
        sampled.append(out[-1])
        out = sampled
    return out


def _extract_points_from_details(details: Any) -> List[Tuple[float, float]]:
    if not isinstance(details, dict):
        return []
    geo = details.get("geoPolylineDTO")
    if not isinstance(geo, dict):
        return []
    poly = geo.get("polyline")
    if not isinstance(poly, list):
        return []
    pts: List[Tuple[float, float]] = []
    for item in poly:
        if isinstance(item, dict):
            lat = item.get("lat") if item.get("lat") is not None else item.get("latitude")
            lon = item.get("lon") if item.get("lon") is not None else item.get("longitude")
            if lat is not None and lon is not None:
                try:
                    pts.append((float(lat), float(lon)))
                except (TypeError, ValueError):
                    continue
        elif isinstance(item, (list, tuple)) and len(item) >= 2:
            try:
                pts.append((float(item[0]), float(item[1])))
            except (TypeError, ValueError):
                continue
    return pts


def _extract_points_from_gpx_bytes(gpx_bytes: bytes) -> List[Tuple[float, float]]:
    if not gpx_bytes:
        return []
    pts: List[Tuple[float, float]] = []
    try:
        root = ET.fromstring(gpx_bytes)
        for el in root.iter():
            tag = el.tag.rsplit("}", 1)[-1].lower()
            if tag == "trkpt":
                lat_s = el.attrib.get("lat")
                lon_s = el.attrib.get("lon")
                if lat_s is not None and lon_s is not None:
                    pts.append((float(lat_s), float(lon_s)))
    except Exception as exc:
        logger.warning("Failed parsing activity GPX track: %s", exc)
    return pts


def _format_run_pace(dist_m: float, dur_s: float) -> Optional[str]:
    if dist_m <= 100.0 or dur_s <= 10.0:
        return None
    sec_per_km = dur_s / (dist_m / 1000.0)
    if sec_per_km < 120 or sec_per_km > 1500:
        return None
    mins = int(sec_per_km // 60)
    secs = int(round(sec_per_km % 60))
    if secs == 60:
        mins += 1
        secs = 0
    return f"{mins}:{secs:02d} /km"


def _is_outdoor_gps_run(act: Dict[str, Any]) -> bool:
    if not isinstance(act, dict):
        return False
    act_type = act.get("activityType") or act.get("activityTypeDTO") or {}
    type_key = str(act_type.get("typeKey") or "").lower()
    is_outdoor_run = (
        ("running" in type_key or type_key in ("trail_running", "street_running", "track_running"))
        and "treadmill" not in type_key
        and "indoor" not in type_key
    )
    if not is_outdoor_run:
        return False
    if act.get("hasPolyline") is False:
        return False
    summary = act.get("summaryDTO") if isinstance(act.get("summaryDTO"), dict) else {}
    dist_m = float(act.get("distance") or summary.get("distance") or 0.0)
    return dist_m >= 400.0


def _activity_summary_fields(act: Dict[str, Any]) -> Dict[str, Any]:
    summary = act.get("summaryDTO") if isinstance(act.get("summaryDTO"), dict) else {}
    dist_m = float(act.get("distance") or summary.get("distance") or 0.0)
    dur_s = float(act.get("duration") or summary.get("duration") or 0.0)
    elev_m = int(round(float(act.get("elevationGain") or summary.get("elevationGain") or 0.0)))
    raw_hr = act.get("averageHR") if act.get("averageHR") is not None else summary.get("averageHR")
    avg_hr = int(round(float(raw_hr))) if raw_hr else None
    start_local = str(act.get("startTimeLocal") or summary.get("startTimeLocal") or "")
    date_iso = start_local[:10] if len(start_local) >= 10 else ""
    name = str(act.get("activityName") or "").strip() or f"Run {date_iso}".strip()
    location_name = str(act.get("locationName") or "").strip()
    return {
        "name": name,
        "date": date_iso,
        "distance_km": round(dist_m / 1000.0, 2),
        "duration_min": int(round(dur_s / 60.0)),
        "avg_pace_display": _format_run_pace(dist_m, dur_s),
        "elevation_gain_m": elev_m,
        "avg_hr": avg_hr,
        "location_name": location_name,
    }


def fetch_route_for_activity(
    client: Garmin,
    activity_id: int,
    act_meta: Optional[Dict[str, Any]] = None,
    pinned: bool = False,
    custom_name: Optional[str] = None,
) -> Optional[Dict[str, Any]]:
    """Fetch GPS track and route summary for a single Garmin running activity."""
    act_id = int(activity_id)
    meta = act_meta
    if not isinstance(meta, dict):
        try:
            meta = client.get_activity(str(act_id)) or {}
        except Exception as exc:
            logger.warning("get_activity(%s) failed: %s", act_id, exc)
            meta = {}

    raw_pts: List[Tuple[float, float]] = []
    try:
        details = client.get_activity_details(str(act_id), maxchart=10, maxpoly=800)
        raw_pts = _extract_points_from_details(details)
    except Exception as exc:
        logger.warning("get_activity_details failed for %s: %s", act_id, exc)

    if len(raw_pts) < 2:
        try:
            gpx_raw = client.download_activity(str(act_id), dl_fmt=client.ActivityDownloadFormat.GPX)
            if isinstance(gpx_raw, (bytes, bytearray)):
                raw_pts = _extract_points_from_gpx_bytes(bytes(gpx_raw))
        except Exception as exc:
            logger.warning("GPX fallback failed for %s: %s", act_id, exc)

    points = _simplify_gps_points(raw_pts, min_step_m=25.0, max_points=280)
    if len(points) < 2:
        return None

    fields = _activity_summary_fields(meta)
    final_name = (custom_name or "").strip()[:64] or fields["name"]
    return {
        "activity_id": act_id,
        "name": final_name,
        "date": fields["date"],
        "distance_km": fields["distance_km"],
        "duration_min": fields["duration_min"],
        "avg_pace_display": fields["avg_pace_display"],
        "elevation_gain_m": fields["elevation_gain_m"],
        "avg_hr": fields["avg_hr"],
        "location_name": fields["location_name"],
        "pinned": bool(pinned),
        "points": points,
        "google_maps_url": _build_google_maps_url(points),
        "garmin_activity_url": f"https://connect.garmin.com/modern/activity/{act_id}",
    }


def list_garmin_run_history(
    client: Garmin,
    offset: int = 0,
    page_size: int = 40,
    saved_ids: Optional[Set[int]] = None,
    query: str = "",
) -> Dict[str, Any]:
    """Browse older outdoor GPS running activities in Garmin Connect (fast, no polyline download yet)."""
    off = max(0, int(offset))
    lim = max(10, min(60, int(page_size)))
    q_low = (query or "").strip().lower()
    saved_set = saved_ids or set()

    activities = client.get_activities(off, lim) or []
    runs: List[Dict[str, Any]] = []
    for act in activities:
        if not _is_outdoor_gps_run(act):
            continue
        try:
            act_id = int(act["activityId"])
        except (KeyError, TypeError, ValueError):
            continue
        fields = _activity_summary_fields(act)
        if q_low:
            haystack = f"{fields['name']} {fields['location_name']} {fields['date']}".lower()
            if q_low not in haystack:
                continue
        runs.append(
            {
                "activity_id": act_id,
                **fields,
                "already_saved": act_id in saved_set,
            }
        )

    return {
        "runs": runs,
        "offset": off,
        "next_offset": off + len(activities),
        "has_more": len(activities) >= lim,
    }


def fetch_past_run_routes(
    client: Garmin,
    limit: int = 5,
    existing_routes: Optional[List[Dict[str, Any]]] = None,
    max_total: int = 25,
) -> List[Dict[str, Any]]:
    """Fetch up to `limit` most recent outdoor GPS runs AND preserve all manually pinned older routes."""
    max_recent = max(1, min(10, int(limit)))
    cached_by_id: Dict[int, Dict[str, Any]] = {}
    pinned_existing: List[Dict[str, Any]] = []
    for item in existing_routes or []:
        if isinstance(item, dict) and item.get("activity_id") and isinstance(item.get("points"), list) and len(item["points"]) >= 2:
            try:
                aid = int(item["activity_id"])
                cached_by_id[aid] = item
                if item.get("pinned"):
                    pinned_existing.append(item)
            except (TypeError, ValueError):
                continue

    activities = client.get_activities(0, 40) or []
    recent: List[Dict[str, Any]] = []
    seen_ids: Set[int] = set()

    for act in activities:
        if len(recent) >= max_recent:
            break
        if not _is_outdoor_gps_run(act):
            continue
        try:
            act_id = int(act["activityId"])
        except (KeyError, TypeError, ValueError):
            continue

        if act_id in cached_by_id:
            recent.append(cached_by_id[act_id])
            seen_ids.add(act_id)
            continue

        built = fetch_route_for_activity(client, act_id, act_meta=act, pinned=False)
        if built:
            recent.append(built)
            seen_ids.add(act_id)

    # Append manually pinned older routes that are not already in the top recent list
    merged = list(recent)
    for p_item in pinned_existing:
        try:
            aid = int(p_item["activity_id"])
        except (TypeError, ValueError):
            continue
        if aid not in seen_ids:
            merged.append(p_item)
            seen_ids.add(aid)

    return merged[:max_total]


def _extract_json_payload(resp_or_dict: Any) -> Dict[str, Any]:
    if isinstance(resp_or_dict, dict):
        return resp_or_dict
    if hasattr(resp_or_dict, "json"):
        try:
            data = resp_or_dict.json()
            if isinstance(data, dict):
                return data
        except Exception:
            pass
    return {}


def push_route_course_to_garmin(
    client: Garmin,
    route_name: str,
    points: List[List[float]],
    activity_id: Optional[int] = None,
    cached_device: Optional[Tuple[Optional[int], Optional[str]]] = None,
) -> Dict[str, Any]:
    """Export route coordinates to GPX, upload as a Garmin Connect Course, and queue to watch."""
    if len(points) < 2:
        raise ValueError("Route needs at least 2 GPS points to upload to Garmin.")

    upload_points = points
    if len(points) > 220:
        simplified = _simplify_gps_points(
            [(float(p[0]), float(p[1])) for p in points if len(p) >= 2],
            min_step_m=20.0,
            max_points=220,
        )
        if len(simplified) >= 2:
            upload_points = simplified

    uploaded_data: Dict[str, Any] = {}
    safe_title = (route_name or "Garmin Live Run")[:64]

    # Try GPX import first (works for both planned and past saved routes)
    try:
        gpx_xml = build_gpx_string(safe_title, upload_points)
        with tempfile.TemporaryDirectory(prefix="garmin_gpx_") as tmp_dir:
            gpx_path = Path(tmp_dir) / "running_route.gpx"
            gpx_path.write_text(gpx_xml, encoding="utf-8")
            uploaded = client.import_course(str(gpx_path))
            uploaded_data = _extract_json_payload(uploaded)
    except Exception as gpx_exc:
        if activity_id:
            logger.warning("GPX import_course failed (%s); falling back to convert_activity_to_course(%s)", gpx_exc, activity_id)
            course_draft = client.convert_activity_to_course(int(activity_id))
            if isinstance(course_draft, dict):
                course_draft["courseName"] = safe_title
                created = client.create_course(course_draft)
                uploaded_data = _extract_json_payload(created)
            else:
                raise gpx_exc
        else:
            raise

    course_id = uploaded_data.get("courseId") or uploaded_data.get("id")
    if course_id is not None:
        try:
            course_id = int(course_id)
        except (TypeError, ValueError):
            course_id = None

    # Best-effort: queue the newly created course directly to the user's primary/last-used Garmin watch
    queued_to_watch = False
    dev_id: Optional[int] = None
    device_name: Optional[str] = None
    if course_id:
        try:
            if cached_device is not None:
                raw_id, raw_name = cached_device
                if raw_id is not None:
                    try:
                        dev_id = int(raw_id)
                    except (TypeError, ValueError):
                        dev_id = None
                device_name = raw_name
            if dev_id is None:
                last_dev = client.get_device_last_used() or {}
                raw_id = last_dev.get("userDeviceId")
                if raw_id is not None:
                    try:
                        dev_id = int(raw_id)
                    except (TypeError, ValueError):
                        dev_id = None
                device_name = last_dev.get("lastUsedDeviceName") or device_name
            if dev_id is not None:
                msg_payload = [
                    {
                        "deviceId": int(dev_id),
                        "messageUrl": f"course-service/course/fit/{course_id}/0?elevation=true",
                        "messageType": "courses",
                        "groupName": None,
                        "messageName": safe_title,
                        "priority": 1,
                        "fileType": "FIT",
                        "metaDataId": int(course_id),
                    }
                ]
                client.client.post(
                    "connectapi",
                    client.garmin_connect_devicemessage_url,
                    json=msg_payload,
                    api=True,
                )
                queued_to_watch = True
        except Exception as exc:
            logger.info("Course %s saved to Garmin Connect (watch auto-queue skipped: %s)", course_id, exc)

    return {
        "status": "ok",
        "course_id": course_id,
        "course_name": safe_title,
        "queued_to_watch": queued_to_watch,
        "device_id": dev_id,
        "device_name": device_name,
        "garmin_url": (
            f"https://connect.garmin.com/modern/course/{course_id}"
            if course_id
            else "https://connect.garmin.com/modern/courses"
        ),
    }
