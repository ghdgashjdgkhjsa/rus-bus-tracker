use std::f64::consts::PI;

const EARTH_RADIUS_M: f64 = 6_371_000.0;
const REF_LAT_RAD: f64 = 55.16 * PI / 180.0;

pub fn haversine_m(lat1: f64, lng1: f64, lat2: f64, lng2: f64) -> f64 {
    let d_lat = (lat2 - lat1).to_radians();
    let d_lng = (lng2 - lng1).to_radians();
    let lat1_r = lat1.to_radians();
    let lat2_r = lat2.to_radians();

    let sin_lat = (d_lat / 2.0).sin();
    let sin_lng = (d_lng / 2.0).sin();
    let a = sin_lat * sin_lat + lat1_r.cos() * lat2_r.cos() * sin_lng * sin_lng;
    let c = 2.0 * a.sqrt().min(1.0).asin();
    EARTH_RADIUS_M * c
}

/// Returns compass bearing in degrees [0, 360) from point 1 to point 2.
pub fn bearing_deg(lat1: f64, lng1: f64, lat2: f64, lng2: f64) -> f64 {
    let lat1_r = lat1.to_radians();
    let lat2_r = lat2.to_radians();
    let d_lng = (lng2 - lng1).to_radians();

    let y = d_lng.sin() * lat2_r.cos();
    let x = lat1_r.cos() * lat2_r.sin() - lat1_r.sin() * lat2_r.cos() * d_lng.cos();
    let b = y.atan2(x).to_degrees();
    (b + 360.0) % 360.0
}

/// Minimal angular difference in degrees [0, 180].
pub fn angle_diff_deg(a: f64, b: f64) -> f64 {
    let diff = ((a - b) % 360.0 + 360.0) % 360.0;
    if diff > 180.0 {
        360.0 - diff
    } else {
        diff
    }
}

/// Converts lat/lng delta relative to an origin into local flat-earth meters (x=East, y=North).
fn to_local_xy(lat: f64, lng: f64, origin_lat: f64, origin_lng: f64) -> (f64, f64) {
    let meters_per_deg_lat = (PI / 180.0) * EARTH_RADIUS_M;
    let meters_per_deg_lng = meters_per_deg_lat * REF_LAT_RAD.cos();
    let x = (lng - origin_lng) * meters_per_deg_lng;
    let y = (lat - origin_lat) * meters_per_deg_lat;
    (x, y)
}

#[derive(Debug, Clone, Copy)]
pub struct SegmentProjection {
    /// Distance in meters from point to closest point on segment [0..=1].
    pub dist_m: f64,
    /// Fraction t in [0.0, 1.0] along the segment from A to B.
    pub t: f64,
    /// Length of the segment in meters.
    pub seg_len_m: f64,
}

/// Projects point P onto segment AB using a local flat-earth approximation around Chelyabinsk (55.16°N).
pub fn project_onto_segment(
    p_lat: f64,
    p_lng: f64,
    a_lat: f64,
    a_lng: f64,
    b_lat: f64,
    b_lng: f64,
) -> SegmentProjection {
    let (ax, ay) = (0.0, 0.0);
    let (bx, by) = to_local_xy(b_lat, b_lng, a_lat, a_lng);
    let (px, py) = to_local_xy(p_lat, p_lng, a_lat, a_lng);

    let dx = bx - ax;
    let dy = by - ay;
    let len_sq = dx * dx + dy * dy;
    let seg_len_m = len_sq.sqrt();

    if len_sq < 1e-6 {
        let dist_m = ((px - ax).powi(2) + (py - ay).powi(2)).sqrt();
        return SegmentProjection {
            dist_m,
            t: 0.0,
            seg_len_m: 0.0,
        };
    }

    let t = (((px - ax) * dx + (py - ay) * dy) / len_sq).clamp(0.0, 1.0);
    let cx = ax + t * dx;
    let cy = ay + t * dy;
    let dist_m = ((px - cx).powi(2) + (py - cy).powi(2)).sqrt();
    SegmentProjection {
        dist_m,
        t,
        seg_len_m,
    }
}
