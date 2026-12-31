use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, Serialize, Deserialize)]
#[serde(rename_all = "lowercase")]
pub enum TransportType {
    Bus,
    Trol,
    Tram,
    Minibus,
}

impl TransportType {
    pub fn as_str(&self) -> &'static str {
        match self {
            TransportType::Bus => "bus",
            TransportType::Trol => "trol",
            TransportType::Tram => "tram",
            TransportType::Minibus => "minibus",
        }
    }

    pub fn from_routes_str(s: &str) -> Option<Self> {
        match s.trim().to_ascii_lowercase().as_str() {
            "bus" => Some(TransportType::Bus),
            "trol" | "trolley" | "trolleybus" => Some(TransportType::Trol),
            "tram" => Some(TransportType::Tram),
            "minibus" | "marshrutka" => Some(TransportType::Minibus),
            _ => None,
        }
    }

    pub fn from_gps_code(s: &str) -> Self {
        match s.trim() {
            "1" => TransportType::Trol,
            "2" => TransportType::Bus,
            "3" => TransportType::Tram,
            _ => TransportType::Minibus,
        }
    }

    pub fn display_ru(&self) -> &'static str {
        match self {
            TransportType::Bus => "Автобус",
            TransportType::Trol => "Троллейбус",
            TransportType::Tram => "Трамвай",
            TransportType::Minibus => "Маршрутка",
        }
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct CityConfig {
    pub id: String,
    pub name_ru: String,
    pub center_lat: f64,
    pub center_lng: f64,
    pub stops_url: String,
    pub routes_url: String,
    pub gps_url: String,
}

impl CityConfig {
    pub fn chelyabinsk() -> Self {
        Self {
            id: "chelyabinsk".to_string(),
            name_ru: "Челябинск".to_string(),
            center_lat: 55.1644,
            center_lng: 61.4368,
            stops_url: "https://gortrans74.ru/chelyabinsk/stops.txt".to_string(),
            routes_url: "https://gortrans74.ru/chelyabinsk/routes.txt".to_string(),
            gps_url: "https://gortrans74.ru/gps.txt".to_string(),
        }
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct Stop {
    pub id: String,
    pub name: String,
    pub lat: f64,
    pub lng: f64,
    pub street: String,
    pub routes: Vec<RouteBadge>,
}

#[derive(Debug, Clone, PartialEq, Eq, Hash, Serialize, Deserialize)]
pub struct RouteBadge {
    pub transport: TransportType,
    pub route_num: String,
    pub normalized_num: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct RouteVariant {
    pub transport: TransportType,
    pub route_num: String,
    pub normalized_num: String,
    pub route_type: String,
    pub route_name: String,
    pub stop_ids: Vec<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct RouteSummary {
    pub transport: TransportType,
    pub route_num: String,
    pub normalized_num: String,
    pub title: String,
    pub directions: Vec<String>,
    pub live_count: usize,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct GeoPoint {
    pub lat: f64,
    pub lng: f64,
    pub stop_id: Option<String>,
    pub stop_name: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct RouteDirectionGeometry {
    pub route_type: String,
    pub route_name: String,
    pub points: Vec<GeoPoint>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct Vehicle {
    pub id: String,
    pub transport: TransportType,
    pub route_num: String,
    pub normalized_num: String,
    pub lat: f64,
    pub lng: f64,
    pub speed_kmh: f64,
    pub bearing_deg: f64,
    pub low_floor: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct StopArrival {
    pub vehicle_id: String,
    pub transport: TransportType,
    pub route_num: String,
    pub normalized_num: String,
    pub direction_name: String,
    pub route_type: String,
    pub eta_seconds: i64,
    pub eta_minutes: i64,
    pub distance_meters: f64,
    pub stops_away: usize,
    pub arriving_now: bool,
    pub low_floor: bool,
    pub speed_kmh: f64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct StopArrivalsResponse {
    pub stop: Option<Stop>,
    pub arrivals: Vec<StopArrival>,
    pub updated_epoch_sec: u64,
    pub error: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct VehicleNextStop {
    pub stop_id: String,
    pub stop_name: String,
    pub lat: f64,
    pub lng: f64,
    pub eta_seconds: i64,
    pub eta_minutes: i64,
    pub distance_meters: f64,
    pub arriving_now: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct VehicleDetailsResponse {
    pub vehicle: Option<Vehicle>,
    pub direction_name: String,
    pub route_type: String,
    pub upcoming_stops: Vec<VehicleNextStop>,
    pub error: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct SearchResult {
    pub routes: Vec<RouteSummary>,
    pub stops: Vec<Stop>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct AlertRule {
    pub id: String,
    pub stop_id: String,
    pub stop_name: String,
    pub transport: Option<TransportType>,
    pub route_num: Option<String>,
    pub lead_minutes: i64,
    pub notify_arriving: bool,
    pub enabled: bool,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum AlertKind {
    LeadTime,
    ArrivingNow,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct AlertTriggerEvent {
    pub alert_id: String,
    pub vehicle_id: String,
    pub stop_id: String,
    pub stop_name: String,
    pub transport: TransportType,
    pub route_num: String,
    pub kind: AlertKind,
    pub eta_minutes: i64,
    pub distance_meters: f64,
    pub title: String,
    pub body: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct AlertLiveEta {
    pub alert_id: String,
    pub eta_minutes: Option<i64>,
    pub arriving_now: bool,
    pub approaching_route: Option<String>,
    pub distance_meters: Option<f64>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct EngineStatus {
    pub ok: bool,
    pub stops_count: usize,
    pub routes_count: usize,
    pub variants_count: usize,
    pub vehicles_count: usize,
    pub from_cache: bool,
    pub updated_epoch_sec: u64,
    pub error: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct GpsRefreshResponse {
    pub vehicles: Vec<Vehicle>,
    pub updated_epoch_sec: u64,
    pub error: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct BackgroundPollResponse {
    pub vehicles_count: usize,
    pub updated_epoch_sec: u64,
    pub events: Vec<AlertTriggerEvent>,
    pub alert_etas: Vec<AlertLiveEta>,
    pub error: Option<String>,
}
