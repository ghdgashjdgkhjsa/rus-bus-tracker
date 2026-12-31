use std::collections::{HashMap, HashSet};
use std::fs;
use std::path::PathBuf;
use std::time::{SystemTime, UNIX_EPOCH};

use crate::alerts::AlertEvaluator;
use crate::eta::{compute_stop_arrivals, compute_vehicle_next_stops};
use crate::models::{
    AlertLiveEta, AlertRule, AlertTriggerEvent, BackgroundPollResponse, CityConfig, EngineStatus,
    GeoPoint, GpsRefreshResponse, RouteDirectionGeometry, RouteSummary, RouteVariant, SearchResult,
    Stop, StopArrival, StopArrivalsResponse, TransportType, Vehicle, VehicleDetailsResponse,
};
use crate::parser::{compare_route_nums, normalize_route_num, parse_gps, parse_routes, parse_stops};

pub const CACHE_TTL_SECS: u64 = 24 * 60 * 60;

fn now_epoch_sec() -> u64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .unwrap_or_default()
        .as_secs()
}

pub struct TransitEngine {
    pub config: CityConfig,
    cache_dir: Option<PathBuf>,
    stops: HashMap<String, Stop>,
    stops_sorted: Vec<String>,
    variants: Vec<RouteVariant>,
    variants_by_route: HashMap<(TransportType, String), Vec<usize>>,
    vehicles: Vec<Vehicle>,
    gps_updated_epoch: u64,
    alert_evaluator: AlertEvaluator,
}

impl TransitEngine {
    pub fn new(config: CityConfig) -> Self {
        Self {
            config,
            cache_dir: None,
            stops: HashMap::new(),
            stops_sorted: Vec::new(),
            variants: Vec::new(),
            variants_by_route: HashMap::new(),
            vehicles: Vec::new(),
            gps_updated_epoch: 0,
            alert_evaluator: AlertEvaluator::new(),
        }
    }

    /// Loads cached stops and routes if present and within `max_age_secs`.
    /// Passing `max_age_secs = 0` accepts stale cache as an offline fallback.
    pub fn init_from_cache(&mut self, cache_dir: &str, max_age_secs: u64) -> EngineStatus {
        let dir = PathBuf::from(cache_dir);
        let _ = fs::create_dir_all(&dir);
        self.cache_dir = Some(dir.clone());

        let stops_cache = dir.join(format!("{}_stops.txt", self.config.id));
        let routes_cache = dir.join(format!("{}_routes.txt", self.config.id));

        if !stops_cache.exists() || !routes_cache.exists() {
            return EngineStatus {
                ok: false,
                stops_count: 0,
                routes_count: 0,
                variants_count: 0,
                vehicles_count: self.vehicles.len(),
                from_cache: false,
                updated_epoch_sec: now_epoch_sec(),
                error: Some("Кэш справочников не найден".to_string()),
            };
        }

        if max_age_secs > 0 {
            let stops_fresh =
                Self::file_age_secs(&stops_cache).map_or(false, |age| age < max_age_secs);
            let routes_fresh =
                Self::file_age_secs(&routes_cache).map_or(false, |age| age < max_age_secs);
            if !stops_fresh || !routes_fresh {
                return EngineStatus {
                    ok: false,
                    stops_count: 0,
                    routes_count: 0,
                    variants_count: 0,
                    vehicles_count: self.vehicles.len(),
                    from_cache: false,
                    updated_epoch_sec: now_epoch_sec(),
                    error: Some("Кэш справочников устарел".to_string()),
                };
            }
        }

        match (
            fs::read_to_string(&stops_cache),
            fs::read_to_string(&routes_cache),
        ) {
            (Ok(s), Ok(r)) if !s.is_empty() && !r.is_empty() => {
                self.load_static_data(&s, &r);
                EngineStatus {
                    ok: !self.stops.is_empty() && !self.variants.is_empty(),
                    stops_count: self.stops.len(),
                    routes_count: self.variants_by_route.len(),
                    variants_count: self.variants.len(),
                    vehicles_count: self.vehicles.len(),
                    from_cache: true,
                    updated_epoch_sec: self.gps_updated_epoch.max(now_epoch_sec()),
                    error: None,
                }
            }
            _ => EngineStatus {
                ok: false,
                stops_count: 0,
                routes_count: 0,
                variants_count: 0,
                vehicles_count: self.vehicles.len(),
                from_cache: false,
                updated_epoch_sec: now_epoch_sec(),
                error: Some("Не удалось прочитать кэш справочников".to_string()),
            },
        }
    }

    /// Saves downloaded `stops.txt` and `routes.txt` into cache and loads them into memory.
    pub fn load_and_cache_static_data(
        &mut self,
        cache_dir: &str,
        stops_text: &str,
        routes_text: &str,
    ) -> EngineStatus {
        let dir = PathBuf::from(cache_dir);
        let _ = fs::create_dir_all(&dir);
        self.cache_dir = Some(dir.clone());

        self.load_static_data(stops_text, routes_text);

        if !self.stops.is_empty() && !self.variants.is_empty() {
            let stops_cache = dir.join(format!("{}_stops.txt", self.config.id));
            let routes_cache = dir.join(format!("{}_routes.txt", self.config.id));
            let _ = fs::write(&stops_cache, stops_text);
            let _ = fs::write(&routes_cache, routes_text);
        }

        let ok = !self.stops.is_empty() && !self.variants.is_empty();
        EngineStatus {
            ok,
            stops_count: self.stops.len(),
            routes_count: self.variants_by_route.len(),
            variants_count: self.variants.len(),
            vehicles_count: self.vehicles.len(),
            from_cache: false,
            updated_epoch_sec: now_epoch_sec(),
            error: if ok {
                None
            } else {
                Some("Получены пустые или некорректные справочники остановок/маршрутов".to_string())
            },
        }
    }

    pub fn load_static_data(&mut self, stops_text: &str, routes_text: &str) {
        let variants = parse_routes(routes_text);
        let mut allowed_stop_ids: HashSet<String> = HashSet::new();
        let mut variants_by_route: HashMap<(TransportType, String), Vec<usize>> = HashMap::new();

        for (idx, rv) in variants.iter().enumerate() {
            for sid in &rv.stop_ids {
                allowed_stop_ids.insert(sid.clone());
            }
            variants_by_route
                .entry((rv.transport, rv.normalized_num.clone()))
                .or_default()
                .push(idx);
        }

        let stops = parse_stops(stops_text, &allowed_stop_ids, &variants);
        let mut stops_sorted: Vec<String> = stops.keys().cloned().collect();
        stops_sorted.sort_by(|a, b| {
            let sa = &stops[a];
            let sb = &stops[b];
            sa.name
                .to_lowercase()
                .cmp(&sb.name.to_lowercase())
                .then_with(|| a.cmp(b))
        });

        self.variants = variants;
        self.variants_by_route = variants_by_route;
        self.stops = stops;
        self.stops_sorted = stops_sorted;
    }

    pub fn load_gps_text(&mut self, gps_text: &str) {
        let parsed = parse_gps(gps_text);
        if !parsed.is_empty() || self.vehicles.is_empty() {
            self.vehicles = parsed;
            self.gps_updated_epoch = now_epoch_sec();
        }
    }

    pub fn ingest_gps(&mut self, gps_text: &str) -> GpsRefreshResponse {
        let parsed = parse_gps(gps_text);
        let err = if parsed.is_empty() && !gps_text.trim().is_empty() {
            Some("Не удалось разобрать GPS-данные".to_string())
        } else {
            if !parsed.is_empty() || self.vehicles.is_empty() {
                self.vehicles = parsed;
                self.gps_updated_epoch = now_epoch_sec();
            }
            None
        };

        GpsRefreshResponse {
            vehicles: self.vehicles.clone(),
            updated_epoch_sec: self.gps_updated_epoch,
            error: err,
        }
    }

    fn file_age_secs(path: &PathBuf) -> Option<u64> {
        let meta = fs::metadata(path).ok()?;
        let modified = meta.modified().ok()?;
        let elapsed = SystemTime::now().duration_since(modified).ok()?;
        Some(elapsed.as_secs())
    }

    pub fn get_stops(&self) -> Vec<Stop> {
        self.stops_sorted
            .iter()
            .filter_map(|id| self.stops.get(id).cloned())
            .collect()
    }

    pub fn get_routes(&self) -> Vec<RouteSummary> {
        let mut counts: HashMap<(TransportType, String), usize> = HashMap::new();
        for v in &self.vehicles {
            *counts
                .entry((v.transport, v.normalized_num.clone()))
                .or_insert(0) += 1;
        }

        let mut list: Vec<RouteSummary> = self
            .variants_by_route
            .iter()
            .filter_map(|((transport, norm), idxs)| {
                let first = self.variants.get(*idxs.first()?)?;
                let directions: Vec<String> = idxs
                    .iter()
                    .filter_map(|&i| self.variants.get(i))
                    .map(|v| v.route_name.clone())
                    .filter(|s| !s.is_empty())
                    .collect();
                let title = directions.first().cloned().unwrap_or_default();
                let live_count = counts
                    .get(&(*transport, norm.clone()))
                    .copied()
                    .unwrap_or(0);
                Some(RouteSummary {
                    transport: *transport,
                    route_num: first.route_num.clone(),
                    normalized_num: norm.clone(),
                    title,
                    directions,
                    live_count,
                })
            })
            .collect();

        list.sort_by(|a, b| {
            let ord = |t: TransportType| match t {
                TransportType::Bus => 0,
                TransportType::Trol => 1,
                TransportType::Tram => 2,
                TransportType::Minibus => 3,
            };
            ord(a.transport)
                .cmp(&ord(b.transport))
                .then_with(|| compare_route_nums(&a.route_num, &b.route_num))
        });

        list
    }

    pub fn get_route_geometry(
        &self,
        transport_str: &str,
        route_num: &str,
    ) -> Vec<RouteDirectionGeometry> {
        let Some(transport) = TransportType::from_routes_str(transport_str) else {
            return Vec::new();
        };
        let norm = normalize_route_num(route_num);
        let Some(idxs) = self.variants_by_route.get(&(transport, norm)) else {
            return Vec::new();
        };

        idxs.iter()
            .filter_map(|&idx| self.variants.get(idx))
            .map(|rv| {
                let points: Vec<GeoPoint> = rv
                    .stop_ids
                    .iter()
                    .filter_map(|sid| {
                        self.stops.get(sid).map(|s| GeoPoint {
                            lat: s.lat,
                            lng: s.lng,
                            stop_id: Some(s.id.clone()),
                            stop_name: Some(s.name.clone()),
                        })
                    })
                    .collect();
                RouteDirectionGeometry {
                    route_type: rv.route_type.clone(),
                    route_name: rv.route_name.clone(),
                    points,
                }
            })
            .collect()
    }

    pub fn get_stop_arrivals(&self, stop_id: &str) -> StopArrivalsResponse {
        let stop = self.stops.get(stop_id).cloned();
        let arrivals = if stop.is_some() {
            compute_stop_arrivals(
                stop_id,
                &self.vehicles,
                &self.variants,
                &self.stops,
                &self.variants_by_route,
            )
        } else {
            Vec::new()
        };

        StopArrivalsResponse {
            stop,
            arrivals,
            updated_epoch_sec: self.gps_updated_epoch,
            error: None,
        }
    }

    pub fn get_vehicle_details(&self, vehicle_id: &str) -> VehicleDetailsResponse {
        let Some(vehicle) = self.vehicles.iter().find(|v| v.id == vehicle_id).cloned() else {
            return VehicleDetailsResponse {
                vehicle: None,
                direction_name: String::new(),
                route_type: String::new(),
                upcoming_stops: Vec::new(),
                error: Some("Транспорт не найден в текущем обновлении".to_string()),
            };
        };

        let key = (vehicle.transport, vehicle.normalized_num.clone());
        let matching_variants: Vec<RouteVariant> = self
            .variants_by_route
            .get(&key)
            .map(|idxs| {
                idxs.iter()
                    .filter_map(|&i| self.variants.get(i).cloned())
                    .collect()
            })
            .unwrap_or_default();

        let (direction_name, route_type, upcoming_stops) =
            compute_vehicle_next_stops(&vehicle, &matching_variants, &self.stops, 8);

        VehicleDetailsResponse {
            vehicle: Some(vehicle),
            direction_name,
            route_type,
            upcoming_stops,
            error: None,
        }
    }

    pub fn search(&self, query: &str) -> SearchResult {
        let q = query.trim().to_lowercase();
        if q.is_empty() {
            return SearchResult {
                routes: Vec::new(),
                stops: Vec::new(),
            };
        }
        let q_norm = normalize_route_num(&q).to_lowercase();

        let mut routes: Vec<RouteSummary> = self
            .get_routes()
            .into_iter()
            .filter(|r| {
                r.route_num.to_lowercase().contains(&q)
                    || r.normalized_num.to_lowercase().contains(&q_norm)
                    || r.title.to_lowercase().contains(&q)
            })
            .collect();

        routes.sort_by(|a, b| {
            let score = |r: &RouteSummary| {
                let rn = r.normalized_num.to_lowercase();
                if rn == q_norm {
                    0
                } else if rn.starts_with(&q_norm) {
                    1
                } else if r.route_num.to_lowercase().contains(&q) {
                    2
                } else {
                    3
                }
            };
            score(a)
                .cmp(&score(b))
                .then_with(|| compare_route_nums(&a.route_num, &b.route_num))
        });
        routes.truncate(20);

        let mut stops: Vec<Stop> = self
            .stops_sorted
            .iter()
            .filter_map(|id| self.stops.get(id))
            .filter(|s| s.name.to_lowercase().contains(&q) || s.street.to_lowercase().contains(&q))
            .cloned()
            .collect();

        stops.sort_by(|a, b| {
            let score = |s: &Stop| {
                let n = s.name.to_lowercase();
                if n == q {
                    0
                } else if n.starts_with(&q) {
                    1
                } else {
                    2
                }
            };
            score(a)
                .cmp(&score(b))
                .then_with(|| b.routes.len().cmp(&a.routes.len()))
        });
        stops.truncate(30);

        SearchResult { routes, stops }
    }

    pub fn evaluate_alerts(
        &mut self,
        rules: &[AlertRule],
    ) -> (Vec<AlertTriggerEvent>, Vec<AlertLiveEta>) {
        let unique_stop_ids: HashSet<String> = rules
            .iter()
            .filter(|r| r.enabled)
            .map(|r| r.stop_id.clone())
            .collect();

        let mut arrivals_map: HashMap<String, Vec<StopArrival>> = HashMap::new();
        for sid in unique_stop_ids {
            let arr = compute_stop_arrivals(
                &sid,
                &self.vehicles,
                &self.variants,
                &self.stops,
                &self.variants_by_route,
            );
            arrivals_map.insert(sid, arr);
        }

        let empty: &[StopArrival] = &[];
        self.alert_evaluator.evaluate(rules, |stop_id| {
            arrivals_map
                .get(stop_id)
                .map(|v| v.as_slice())
                .unwrap_or(empty)
        })
    }

    pub fn evaluate_alerts_status(&mut self, rules: &[AlertRule]) -> BackgroundPollResponse {
        let (events, alert_etas) = self.evaluate_alerts(rules);
        BackgroundPollResponse {
            vehicles_count: self.vehicles.len(),
            updated_epoch_sec: self.gps_updated_epoch,
            events,
            alert_etas,
            error: None,
        }
    }

    pub fn ingest_gps_and_evaluate_alerts(
        &mut self,
        gps_text: &str,
        rules: &[AlertRule],
    ) -> BackgroundPollResponse {
        let gps = self.ingest_gps(gps_text);
        let (events, alert_etas) = self.evaluate_alerts(rules);
        BackgroundPollResponse {
            vehicles_count: self.vehicles.len(),
            updated_epoch_sec: gps.updated_epoch_sec,
            events,
            alert_etas,
            error: gps.error,
        }
    }
}
