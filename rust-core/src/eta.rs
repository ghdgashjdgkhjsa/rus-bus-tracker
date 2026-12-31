use std::collections::HashMap;

use crate::geo::{angle_diff_deg, bearing_deg, haversine_m, project_onto_segment};
use crate::models::{RouteVariant, Stop, StopArrival, Vehicle, VehicleNextStop};

/// Thresholds for "Подъезжает" badge and arriving notification.
pub const ARRIVING_DISTANCE_M: f64 = 150.0;
pub const ARRIVING_ETA_SEC: i64 = 45;
/// Maximum perpendicular distance from a route segment to match a vehicle to that route direction.
const MAX_MATCH_DIST_M: f64 = 380.0;
/// Road winding factor (straight stop-to-stop segments slightly underestimate real road path).
const ROAD_FACTOR: f64 = 1.15;
/// Dwell time added per intermediate stop (seconds).
const STOP_DWELL_SEC: f64 = 18.0;
/// Blended urban speed fallback (m/s) ~ 22 km/h.
const DEFAULT_URBAN_SPEED_MPS: f64 = 6.1;

#[derive(Debug, Clone)]
pub struct MatchedVehiclePosition<'a> {
    pub variant: &'a RouteVariant,
    /// Index of the segment [seg_idx -> seg_idx + 1] where the vehicle is currently located.
    pub seg_idx: usize,
    /// Projection factor t in [0.0, 1.0] along the segment.
    pub t: f64,
    /// Distance in meters from vehicle to the matched segment.
    pub off_route_m: f64,
    /// Match score (lower is better; includes bearing penalty).
    pub score: f64,
}

fn effective_speed_mps(vehicle: &Vehicle) -> f64 {
    let raw_mps = (vehicle.speed_kmh / 3.6).clamp(0.0, 18.0);
    if raw_mps < 2.2 {
        // Vehicle is likely stopped at a stop or traffic light; use urban average.
        DEFAULT_URBAN_SPEED_MPS
    } else {
        // Blend live speed with typical Chelyabinsk urban speed to avoid wild ETA jumps.
        (0.55 * raw_mps + 0.45 * DEFAULT_URBAN_SPEED_MPS).clamp(4.0, 13.5)
    }
}

/// Finds the best matching RouteVariant and segment for a vehicle using distance + bearing penalty.
pub fn match_vehicle_to_variant<'a>(
    vehicle: &Vehicle,
    variants: &'a [RouteVariant],
    stops: &HashMap<String, Stop>,
) -> Option<MatchedVehiclePosition<'a>> {
    let mut best: Option<MatchedVehiclePosition<'a>> = None;

    for variant in variants {
        if variant.transport != vehicle.transport
            || variant.normalized_num != vehicle.normalized_num
        {
            continue;
        }
        if variant.stop_ids.len() < 2 {
            continue;
        }

        for i in 0..(variant.stop_ids.len() - 1) {
            let (Some(a), Some(b)) = (
                stops.get(&variant.stop_ids[i]),
                stops.get(&variant.stop_ids[i + 1]),
            ) else {
                continue;
            };

            let proj = project_onto_segment(vehicle.lat, vehicle.lng, a.lat, a.lng, b.lat, b.lng);
            if proj.dist_m > MAX_MATCH_DIST_M {
                continue;
            }

            // Bearing penalty distinguishes a-b from b-a on the same street!
            let seg_bearing = bearing_deg(a.lat, a.lng, b.lat, b.lng);
            let bearing_penalty = if vehicle.speed_kmh >= 5.0 {
                let diff = angle_diff_deg(vehicle.bearing_deg, seg_bearing);
                // Strongly penalize vehicles moving in the opposite direction
                if diff > 105.0 {
                    320.0 + (diff - 105.0) * 3.0
                } else {
                    diff * 1.4
                }
            } else {
                // Stationary vehicle: ignore bearing (GPS heading drifts when stopped)
                0.0
            };

            let score = proj.dist_m + bearing_penalty;
            if best.as_ref().map_or(true, |b| score < b.score) {
                best = Some(MatchedVehiclePosition {
                    variant,
                    seg_idx: i,
                    t: proj.t,
                    off_route_m: proj.dist_m,
                    score,
                });
            }
        }
    }

    best
}

/// Computes remaining polyline distance (meters) and intermediate stops count from matched position to stop_idx.
fn distance_and_stops_to(
    matched: &MatchedVehiclePosition<'_>,
    target_stop_idx: usize,
    stops: &HashMap<String, Stop>,
) -> Option<(f64, usize)> {
    let ids = &matched.variant.stop_ids;
    if target_stop_idx <= matched.seg_idx {
        // Vehicle has already passed target_stop_idx (unless right at seg_idx start with tiny t)
        if target_stop_idx == matched.seg_idx && matched.t < 0.08 {
            return Some((matched.off_route_m.min(60.0), 0));
        }
        return None;
    }

    let a = stops.get(&ids[matched.seg_idx])?;
    let b = stops.get(&ids[matched.seg_idx + 1])?;
    let first_seg_len = haversine_m(a.lat, a.lng, b.lat, b.lng);
    let mut total_m = first_seg_len * (1.0 - matched.t).max(0.0);

    for idx in (matched.seg_idx + 1)..target_stop_idx {
        let s1 = stops.get(&ids[idx])?;
        let s2 = stops.get(&ids[idx + 1])?;
        total_m += haversine_m(s1.lat, s1.lng, s2.lat, s2.lng);
    }

    let stops_away = target_stop_idx.saturating_sub(matched.seg_idx + 1);
    Some((total_m * ROAD_FACTOR, stops_away))
}

/// Computes sorted live arrivals for a given stop_id across all routes and vehicles.
pub fn compute_stop_arrivals(
    stop_id: &str,
    vehicles: &[Vehicle],
    variants: &[RouteVariant],
    stops: &HashMap<String, Stop>,
    variants_by_route: &HashMap<(crate::models::TransportType, String), Vec<usize>>,
) -> Vec<StopArrival> {
    let mut arrivals = Vec::new();
    let Some(target_stop) = stops.get(stop_id) else {
        return arrivals;
    };

    for vehicle in vehicles {
        let key = (vehicle.transport, vehicle.normalized_num.clone());
        let Some(indices) = variants_by_route.get(&key) else {
            continue;
        };

        // Check whether any variant of this route actually serves `stop_id`.
        let route_variants: Vec<&RouteVariant> = indices
            .iter()
            .filter_map(|&idx| variants.get(idx))
            .collect();
        if !route_variants
            .iter()
            .any(|v| v.stop_ids.iter().any(|sid| sid == stop_id))
        {
            continue;
        }

        // Owned slice isn't needed if we match over references directly; quick helper via indices:
        let matched = match_vehicle_to_variant_refs(vehicle, &route_variants, stops);
        let Some(matched) = matched else {
            continue;
        };

        // Find the next occurrence of stop_id strictly ahead of (or just at) the vehicle.
        let target_idx = matched
            .variant
            .stop_ids
            .iter()
            .enumerate()
            .find(|(idx, sid)| {
                sid.as_str() == stop_id
                    && (*idx > matched.seg_idx || (*idx == matched.seg_idx && matched.t < 0.08))
            })
            .map(|(idx, _)| idx);

        let Some(target_idx) = target_idx else {
            continue;
        };

        let Some((dist_m, stops_away)) = distance_and_stops_to(&matched, target_idx, stops) else {
            continue;
        };

        // Direct sanity check: if the vehicle is already very close to target stop (<110m), treat as arriving.
        let direct_dist_m = haversine_m(vehicle.lat, vehicle.lng, target_stop.lat, target_stop.lng);
        let final_dist_m = if stops_away == 0 && direct_dist_m < dist_m {
            direct_dist_m
        } else {
            dist_m
        };

        // Cap unrealistic distances (> 25 km)
        if final_dist_m > 25_000.0 {
            continue;
        }

        let speed_mps = effective_speed_mps(vehicle);
        let travel_sec = final_dist_m / speed_mps;
        let dwell_sec = (stops_away as f64) * STOP_DWELL_SEC;
        let eta_seconds = (travel_sec + dwell_sec).round() as i64;
        let arriving_now = final_dist_m <= ARRIVING_DISTANCE_M || eta_seconds <= ARRIVING_ETA_SEC;
        let eta_minutes = if arriving_now {
            0
        } else {
            ((eta_seconds as f64) / 60.0).ceil().max(1.0) as i64
        };

        arrivals.push(StopArrival {
            vehicle_id: vehicle.id.clone(),
            transport: vehicle.transport,
            route_num: vehicle.route_num.clone(),
            normalized_num: vehicle.normalized_num.clone(),
            direction_name: matched.variant.route_name.clone(),
            route_type: matched.variant.route_type.clone(),
            eta_seconds,
            eta_minutes,
            distance_meters: final_dist_m.round(),
            stops_away,
            arriving_now,
            low_floor: vehicle.low_floor,
            speed_kmh: vehicle.speed_kmh,
        });
    }

    arrivals.sort_by(|a, b| {
        a.eta_seconds
            .cmp(&b.eta_seconds)
            .then_with(|| a.distance_meters.total_cmp(&b.distance_meters))
    });

    arrivals
}

fn match_vehicle_to_variant_refs<'a>(
    vehicle: &Vehicle,
    variants: &[&'a RouteVariant],
    stops: &HashMap<String, Stop>,
) -> Option<MatchedVehiclePosition<'a>> {
    let mut best: Option<MatchedVehiclePosition<'a>> = None;

    for &variant in variants {
        if variant.stop_ids.len() < 2 {
            continue;
        }
        for i in 0..(variant.stop_ids.len() - 1) {
            let (Some(a), Some(b)) = (
                stops.get(&variant.stop_ids[i]),
                stops.get(&variant.stop_ids[i + 1]),
            ) else {
                continue;
            };
            let proj = project_onto_segment(vehicle.lat, vehicle.lng, a.lat, a.lng, b.lat, b.lng);
            if proj.dist_m > MAX_MATCH_DIST_M {
                continue;
            }
            let seg_bearing = bearing_deg(a.lat, a.lng, b.lat, b.lng);
            let bearing_penalty = if vehicle.speed_kmh >= 5.0 {
                let diff = angle_diff_deg(vehicle.bearing_deg, seg_bearing);
                if diff > 105.0 {
                    320.0 + (diff - 105.0) * 3.0
                } else {
                    diff * 1.4
                }
            } else {
                0.0
            };
            let score = proj.dist_m + bearing_penalty;
            if best.as_ref().map_or(true, |b| score < b.score) {
                best = Some(MatchedVehiclePosition {
                    variant,
                    seg_idx: i,
                    t: proj.t,
                    off_route_m: proj.dist_m,
                    score,
                });
            }
        }
    }
    best
}

/// Computes upcoming stops and ETAs along the matched direction for a single vehicle.
pub fn compute_vehicle_next_stops(
    vehicle: &Vehicle,
    variants: &[RouteVariant],
    stops: &HashMap<String, Stop>,
    max_stops: usize,
) -> (String, String, Vec<VehicleNextStop>) {
    let Some(matched) = match_vehicle_to_variant(vehicle, variants, stops) else {
        return (String::new(), String::new(), Vec::new());
    };

    let speed_mps = effective_speed_mps(vehicle);
    let mut upcoming = Vec::new();
    let start_idx = matched.seg_idx + 1;

    for target_idx in start_idx..matched.variant.stop_ids.len() {
        if upcoming.len() >= max_stops {
            break;
        }
        let sid = &matched.variant.stop_ids[target_idx];
        let Some(stop) = stops.get(sid) else {
            continue;
        };
        let Some((dist_m, stops_away)) = distance_and_stops_to(&matched, target_idx, stops) else {
            continue;
        };
        let travel_sec = dist_m / speed_mps;
        let dwell_sec = (stops_away as f64) * STOP_DWELL_SEC;
        let eta_seconds = (travel_sec + dwell_sec).round() as i64;
        let arriving_now = dist_m <= ARRIVING_DISTANCE_M || eta_seconds <= ARRIVING_ETA_SEC;
        let eta_minutes = if arriving_now {
            0
        } else {
            ((eta_seconds as f64) / 60.0).ceil().max(1.0) as i64
        };

        upcoming.push(VehicleNextStop {
            stop_id: stop.id.clone(),
            stop_name: stop.name.clone(),
            lat: stop.lat,
            lng: stop.lng,
            eta_seconds,
            eta_minutes,
            distance_meters: dist_m.round(),
            arriving_now,
        });
    }

    (
        matched.variant.route_name.clone(),
        matched.variant.route_type.clone(),
        upcoming,
    )
}
