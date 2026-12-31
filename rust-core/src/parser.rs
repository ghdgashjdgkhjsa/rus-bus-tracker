use std::collections::{HashMap, HashSet};

use crate::models::{RouteBadge, RouteVariant, Stop, TransportType, Vehicle};

/// Normalizes route numbers for matching between static routes and live GPS feeds.
/// Trims, uppercases, and converts Latin homoglyphs to Cyrillic.
pub fn normalize_route_num(raw: &str) -> String {
    raw.trim()
        .chars()
        .flat_map(|c| c.to_uppercase())
        .map(|c| match c {
            'A' => 'А',
            'B' => 'В',
            'C' => 'С',
            'E' => 'Е',
            'H' => 'Н',
            'K' => 'К',
            'M' => 'М',
            'O' => 'О',
            'P' => 'Р',
            'T' => 'Т',
            'X' => 'Х',
            other => other,
        })
        .collect()
}

fn strip_bom(text: &str) -> &str {
    text.strip_prefix('\u{feff}').unwrap_or(text)
}

fn strip_parenthetical(s: &str) -> String {
    match s.find('(') {
        Some(idx) => s[..idx].trim().to_string(),
        None => s.trim().to_string(),
    }
}

/// Parses `chelyabinsk/routes.txt`.
/// Filters out schedule rows, inactive `не работает` routes, empty stop lists,
/// and parenthetical holiday overrides when a clean route exists for the same (transport, base_num).
pub fn parse_routes(text: &str) -> Vec<RouteVariant> {
    let text = strip_bom(text);
    let mut cur_route_num = String::new();
    let mut cur_transport: Option<TransportType> = None;

    struct RawRoute {
        transport: TransportType,
        raw_num: String,
        base_num: String,
        has_paren: bool,
        route_type: String,
        route_name: String,
        stop_ids: Vec<String>,
    }

    let mut raw_routes: Vec<RawRoute> = Vec::new();
    let mut clean_keys: HashSet<(TransportType, String)> = HashSet::new();

    for (line_idx, line) in text.lines().enumerate() {
        let line = line.trim_end_matches('\r');
        if line_idx == 0 && line.starts_with("RouteNum;") {
            continue;
        }
        if !line.contains(';') {
            continue;
        }
        let cols: Vec<&str> = line.split(';').collect();
        if cols.len() < 14 {
            continue;
        }

        let num_col = cols[0].trim();
        if !num_col.is_empty() {
            cur_route_num = num_col.to_string();
        }
        let transport_col = cols[3].trim();
        if !transport_col.is_empty() {
            cur_transport = TransportType::from_routes_str(transport_col);
        }

        let Some(transport) = cur_transport else {
            continue;
        };
        if cur_route_num.is_empty() {
            continue;
        }

        let lower_num = cur_route_num.to_lowercase();
        if lower_num.contains("не работает") {
            continue;
        }

        let stops_col = cols[13].trim();
        if stops_col.is_empty() {
            continue;
        }

        let stop_ids: Vec<String> = stops_col
            .split(',')
            .map(|s| s.trim())
            .filter(|s| !s.is_empty())
            .map(|s| s.to_string())
            .collect();

        if stop_ids.len() < 2 {
            continue;
        }

        let has_paren = cur_route_num.contains('(');
        let base_num = strip_parenthetical(&cur_route_num);
        if base_num.is_empty() {
            continue;
        }

        let norm_base = normalize_route_num(&base_num);
        if !has_paren {
            clean_keys.insert((transport, norm_base.clone()));
        }

        let route_type = cols[8].trim().to_string();
        let route_name = cols[10].trim().to_string();

        raw_routes.push(RawRoute {
            transport,
            raw_num: cur_route_num.clone(),
            base_num,
            has_paren,
            route_type,
            route_name,
            stop_ids,
        });
    }

    // Deduplicate: keep clean routes, or parenthetical fallback only if no clean route exists.
    let mut seen_fallback_variant: HashSet<(TransportType, String, String)> = HashSet::new();
    let mut result = Vec::new();

    for r in raw_routes {
        let norm = normalize_route_num(&r.base_num);
        if r.has_paren && clean_keys.contains(&(r.transport, norm.clone())) {
            continue;
        }
        let display_num = if r.has_paren { r.base_num } else { r.raw_num };
        let dedup_key = (r.transport, norm.clone(), r.route_type.clone());
        if !seen_fallback_variant.insert(dedup_key) {
            continue;
        }
        result.push(RouteVariant {
            transport: r.transport,
            route_num: display_num,
            normalized_num: norm,
            route_type: r.route_type,
            route_name: r.route_name,
            stop_ids: r.stop_ids,
        });
    }

    result
}

/// Parses `chelyabinsk/stops.txt`.
/// Tracks `last_name` across ALL rows BEFORE filtering to `allowed_stop_ids`.
/// Coordinates are `Lat;Lng` integer scaled by `100_000.0`.
pub fn parse_stops(
    text: &str,
    allowed_stop_ids: &HashSet<String>,
    routes: &[RouteVariant],
) -> HashMap<String, Stop> {
    let text = strip_bom(text);
    let mut last_name = String::new();
    let mut last_street = String::new();
    let mut stops: HashMap<String, Stop> = HashMap::new();

    for (line_idx, line) in text.lines().enumerate() {
        let line = line.trim_end_matches('\r');
        if line_idx == 0 && line.starts_with("ID;") {
            continue;
        }
        let cols: Vec<&str> = line.split(';').collect();
        if cols.len() < 4 {
            continue;
        }

        let name_col = cols.get(5).map(|s| s.trim()).unwrap_or("");
        if !name_col.is_empty() {
            last_name = name_col.to_string();
        }
        let street_col = cols.get(7).map(|s| s.trim()).unwrap_or("");
        if !street_col.is_empty() {
            last_street = street_col.to_string();
        }

        let id = cols[0].trim();
        if id.is_empty() {
            continue;
        }
        if !allowed_stop_ids.is_empty() && !allowed_stop_ids.contains(id) {
            continue;
        }

        let Ok(lat_raw) = cols[2].trim().parse::<f64>() else {
            continue;
        };
        let Ok(lng_raw) = cols[3].trim().parse::<f64>() else {
            continue;
        };
        let lat = lat_raw / 100_000.0;
        let lng = lng_raw / 100_000.0;

        if !lat.is_finite() || !lng.is_finite() || lat == 0.0 || lng == 0.0 {
            continue;
        }

        let name = if !name_col.is_empty() {
            name_col.to_string()
        } else {
            last_name.clone()
        };

        let street = if !street_col.is_empty() {
            street_col.to_string()
        } else {
            String::new()
        };
        let _ = &last_street;

        stops.insert(
            id.to_string(),
            Stop {
                id: id.to_string(),
                name,
                lat,
                lng,
                street,
                routes: Vec::new(),
            },
        );
    }

    // Attach unique route badges to each stop
    let mut stop_badges: HashMap<String, HashSet<(TransportType, String)>> = HashMap::new();
    for rv in routes {
        for sid in &rv.stop_ids {
            if let Some(stop) = stops.get_mut(sid) {
                let set = stop_badges.entry(sid.clone()).or_default();
                if set.insert((rv.transport, rv.normalized_num.clone())) {
                    stop.routes.push(RouteBadge {
                        transport: rv.transport,
                        route_num: rv.route_num.clone(),
                        normalized_num: rv.normalized_num.clone(),
                    });
                }
            }
        }
    }

    for stop in stops.values_mut() {
        stop.routes.sort_by(|a, b| compare_route_badges(a, b));
    }

    stops
}

pub fn compare_route_badges(a: &RouteBadge, b: &RouteBadge) -> std::cmp::Ordering {
    let type_ord = |t: TransportType| match t {
        TransportType::Bus => 0,
        TransportType::Trol => 1,
        TransportType::Tram => 2,
        TransportType::Minibus => 3,
    };
    type_ord(a.transport)
        .cmp(&type_ord(b.transport))
        .then_with(|| compare_route_nums(&a.route_num, &b.route_num))
}

pub fn compare_route_nums(a: &str, b: &str) -> std::cmp::Ordering {
    let leading_num = |s: &str| -> Option<u32> {
        let digits: String = s.chars().take_while(|c| c.is_ascii_digit()).collect();
        digits.parse::<u32>().ok()
    };
    match (leading_num(a), leading_num(b)) {
        (Some(na), Some(nb)) if na != nb => na.cmp(&nb),
        _ => a.cmp(b),
    }
}

/// Parses `https://gortrans74.ru/gps.txt`.
/// Format: `<type>,<route_num>,<lon_1e6>,<lat_1e6>,<speed_kmh>,<bearing_deg>,<vehicle_id>[ <flags>]`
/// CRITICAL: col 2 = Lng, col 3 = Lat, scaled by 1_000_000.0!
pub fn parse_gps(text: &str) -> Vec<Vehicle> {
    let text = strip_bom(text);
    let mut vehicles = Vec::new();
    let mut seen_ids: HashSet<String> = HashSet::new();

    for line in text.lines() {
        let line = line.trim();
        if line.is_empty() {
            continue;
        }
        let cols: Vec<&str> = line.split(',').collect();
        if cols.len() < 7 {
            continue;
        }

        let transport = TransportType::from_gps_code(cols[0]);
        let route_num = cols[1].trim();
        if route_num.is_empty() {
            continue;
        }
        let normalized_num = normalize_route_num(route_num);

        let Ok(lng_raw) = cols[2].trim().parse::<f64>() else {
            continue;
        };
        let Ok(lat_raw) = cols[3].trim().parse::<f64>() else {
            continue;
        };
        let lng = lng_raw / 1_000_000.0;
        let lat = lat_raw / 1_000_000.0;

        // Sanity bounds around Chelyabinsk oblast
        if !(53.0..=57.0).contains(&lat) || !(58.0..=64.0).contains(&lng) {
            continue;
        }

        let speed_kmh = cols[4].trim().parse::<f64>().unwrap_or(0.0).max(0.0);
        let bearing_deg = cols[5].trim().parse::<f64>().unwrap_or(0.0).rem_euclid(360.0);

        let mut id_parts = cols[6].split_whitespace();
        let Some(raw_id) = id_parts.next() else {
            continue;
        };
        let low_floor = id_parts.any(|f| f.eq_ignore_ascii_case("z"));

        let id = format!("{}_{}", transport.as_str(), raw_id);
        if !seen_ids.insert(id.clone()) {
            continue;
        }

        vehicles.push(Vehicle {
            id,
            transport,
            route_num: route_num.to_string(),
            normalized_num,
            lat,
            lng,
            speed_kmh,
            bearing_deg,
            low_floor,
        });
    }

    vehicles
}
