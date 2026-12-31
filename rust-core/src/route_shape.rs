use serde_json::Value;

use crate::geo::haversine_m;
use crate::models::GeoPoint;

/// Decodes a Google Encoded Polyline (precision 1e5, as returned by OSRM `geometries=polyline`).
pub fn decode_polyline(encoded: &str) -> Vec<GeoPoint> {
    let bytes = encoded.as_bytes();
    let mut index = 0;
    let mut lat: i64 = 0;
    let mut lng: i64 = 0;
    let mut points = Vec::new();

    while index < bytes.len() {
        let Some(d_lat) = decode_next_value(bytes, &mut index) else {
            break;
        };
        lat += d_lat;
        let Some(d_lng) = decode_next_value(bytes, &mut index) else {
            break;
        };
        lng += d_lng;
        points.push(GeoPoint {
            lat: lat as f64 / 1e5,
            lng: lng as f64 / 1e5,
            stop_id: None,
            stop_name: None,
        });
    }

    points
}

fn decode_next_value(bytes: &[u8], index: &mut usize) -> Option<i64> {
    let mut result: i64 = 0;
    let mut shift: u32 = 0;
    loop {
        if *index >= bytes.len() {
            return None;
        }
        let b = (bytes[*index] as i64) - 63;
        *index += 1;
        if b < 0 {
            return None;
        }
        result |= (b & 0x1f) << shift;
        shift += 5;
        if b < 0x20 {
            break;
        }
        if shift >= 60 {
            return None;
        }
    }
    let delta = if (result & 1) != 0 {
        !(result >> 1)
    } else {
        result >> 1
    };
    Some(delta)
}

/// Parses an OSRM `/route/v1/driving/...` JSON response and returns decoded road GeoPoints.
pub fn parse_osrm_route_response(json_str: &str) -> Vec<GeoPoint> {
    let Ok(val) = serde_json::from_str::<Value>(json_str) else {
        return Vec::new();
    };
    if val.get("code").and_then(Value::as_str) != Some("Ok") {
        return Vec::new();
    }
    let Some(geom) = val
        .get("routes")
        .and_then(Value::as_array)
        .and_then(|arr| arr.first())
        .and_then(|r| r.get("geometry"))
        .and_then(Value::as_str)
    else {
        return Vec::new();
    };
    decode_polyline(geom)
}

fn points_close(a: &GeoPoint, b: &GeoPoint) -> bool {
    haversine_m(a.lat, a.lng, b.lat, b.lng) < 1.5
}

fn append_dedup(dst: &mut Vec<GeoPoint>, seg: &[GeoPoint]) {
    for pt in seg {
        if dst.last().map_or(true, |last| !points_close(last, pt)) {
            dst.push(pt.clone());
        }
    }
}

/// Chains consecutive Overpass way geometries end-to-end, flipping segments when needed.
fn chain_way_segments(ways: Vec<Vec<GeoPoint>>) -> Vec<GeoPoint> {
    if ways.is_empty() {
        return Vec::new();
    }
    if ways.len() == 1 {
        return ways.into_iter().next().unwrap_or_default();
    }

    let mut chained: Vec<GeoPoint> = Vec::new();

    for (idx, mut seg) in ways.into_iter().enumerate() {
        if seg.len() < 2 {
            append_dedup(&mut chained, &seg);
            continue;
        }
        if idx == 0 {
            append_dedup(&mut chained, &seg);
            continue;
        }

        if let Some(prev_end) = chained.last().cloned() {
            let d_first = haversine_m(prev_end.lat, prev_end.lng, seg[0].lat, seg[0].lng);
            let d_last = haversine_m(
                prev_end.lat,
                prev_end.lng,
                seg[seg.len() - 1].lat,
                seg[seg.len() - 1].lng,
            );

            // If this is the 2nd way, check whether flipping the 1st way joins them even better
            if idx == 1 {
                if let Some(prev_start) = chained.first().cloned() {
                    let s_first =
                        haversine_m(prev_start.lat, prev_start.lng, seg[0].lat, seg[0].lng);
                    let s_last = haversine_m(
                        prev_start.lat,
                        prev_start.lng,
                        seg[seg.len() - 1].lat,
                        seg[seg.len() - 1].lng,
                    );
                    let best_from_end = d_first.min(d_last);
                    let best_from_start = s_first.min(s_last);
                    if best_from_start + 5.0 < best_from_end {
                        chained.reverse();
                        let new_end = chained.last().unwrap().clone();
                        let nd_first =
                            haversine_m(new_end.lat, new_end.lng, seg[0].lat, seg[0].lng);
                        let nd_last = haversine_m(
                            new_end.lat,
                            new_end.lng,
                            seg[seg.len() - 1].lat,
                            seg[seg.len() - 1].lng,
                        );
                        if nd_last < nd_first {
                            seg.reverse();
                        }
                        append_dedup(&mut chained, &seg);
                        continue;
                    }
                }
            }

            if d_last < d_first {
                seg.reverse();
            }
        }

        append_dedup(&mut chained, &seg);
    }

    chained
}

/// Parses an Overpass `out geom;` JSON response for tram route relations and returns the
/// continuous polyline whose endpoints best match `(start_lat, start_lng) -> (end_lat, end_lng)`.
pub fn parse_overpass_tram_geometry(
    json_str: &str,
    start_lat: f64,
    start_lng: f64,
    end_lat: f64,
    end_lng: f64,
) -> Vec<GeoPoint> {
    let Ok(val) = serde_json::from_str::<Value>(json_str) else {
        return Vec::new();
    };
    let Some(elements) = val.get("elements").and_then(Value::as_array) else {
        return Vec::new();
    };

    let mut best_chain: Vec<GeoPoint> = Vec::new();
    let mut best_score = f64::INFINITY;

    for el in elements {
        if el.get("type").and_then(Value::as_str) != Some("relation") {
            continue;
        }
        let Some(members) = el.get("members").and_then(Value::as_array) else {
            continue;
        };

        let mut ways: Vec<Vec<GeoPoint>> = Vec::new();
        for m in members {
            if m.get("type").and_then(Value::as_str) != Some("way") {
                continue;
            }
            let Some(geom) = m.get("geometry").and_then(Value::as_array) else {
                continue;
            };
            let pts: Vec<GeoPoint> = geom
                .iter()
                .filter_map(|p| {
                    let lat = p.get("lat").and_then(Value::as_f64)?;
                    let lng = p.get("lon").and_then(Value::as_f64)?;
                    Some(GeoPoint {
                        lat,
                        lng,
                        stop_id: None,
                        stop_name: None,
                    })
                })
                .collect();
            if pts.len() >= 2 {
                ways.push(pts);
            }
        }

        if ways.is_empty() {
            continue;
        }

        let mut chain = chain_way_segments(ways);
        if chain.len() < 2 {
            continue;
        }

        let first = &chain[0];
        let last = &chain[chain.len() - 1];
        let fwd_score = haversine_m(first.lat, first.lng, start_lat, start_lng)
            + haversine_m(last.lat, last.lng, end_lat, end_lng);
        let rev_score = haversine_m(last.lat, last.lng, start_lat, start_lng)
            + haversine_m(first.lat, first.lng, end_lat, end_lng);

        let (score, should_rev) = if rev_score < fwd_score {
            (rev_score, true)
        } else {
            (fwd_score, false)
        };

        if score < best_score {
            if should_rev {
                chain.reverse();
            }
            best_score = score;
            best_chain = chain;
        }
    }

    best_chain
}
