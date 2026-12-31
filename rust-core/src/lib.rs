pub mod alerts;
pub mod engine;
pub mod eta;
pub mod geo;
pub mod jni_bridge;
pub mod models;
pub mod parser;
pub mod route_shape;

use std::sync::{Mutex, OnceLock};

use engine::TransitEngine;
use models::CityConfig;

static ENGINE: OnceLock<Mutex<TransitEngine>> = OnceLock::new();

pub fn with_engine<R, F: FnOnce(&mut TransitEngine) -> R>(f: F) -> R {
    let mutex = ENGINE.get_or_init(|| Mutex::new(TransitEngine::new(CityConfig::chelyabinsk())));
    let mut guard = mutex.lock().unwrap_or_else(|poisoned| poisoned.into_inner());
    f(&mut guard)
}

#[cfg(test)]
mod tests {
    use std::collections::HashSet;

    use crate::alerts::AlertEvaluator;
    use crate::engine::TransitEngine;
    use crate::eta::compute_stop_arrivals;
    use crate::models::{AlertKind, AlertRule, CityConfig, StopArrival, TransportType};
    use crate::parser::{normalize_route_num, parse_gps, parse_routes, parse_stops};

    const SAMPLE_ROUTES: &str = "\u{feff}RouteNum;Authority;City;Transport;Operator;ValidityPeriods;SpecialDates;RouteTag;RouteType;Commercial;RouteName;Weekdays;Streets;RouteStops;RouteStopsPlatforms;Pikas2020.10.1\n\
14А;Челябинск;chelyabinsk;bus;СОД;;;;a-b;A;Ж.д. вокзал - Центр;1234567;;001,002,003;\n\
-1,,0,,0\n\
;;;;;;;;b-a;A;Центр - Ж.д. вокзал;1234567;;003,002,001;\n\
14А(01-02.01.27);;;;;;;;a-b;A;Праздничный;1234567;;001,003;\n\
11(01-02.01.2027 не работает);;;;;;;;a-b;A;Не работает;1234567;;001,002;\n\
25(01-02.01.27);;;trol;;;;;a-b;A;Резервный троллейбус;1234567;;001,002;\n";

    const SAMPLE_STOPS: &str = "\u{feff}ID;Direction;Lat;Lng;Stops;Name;Info;Street;Area;City\n\
9999;;5338605;5908425;;Магнитогорск тест;;ул. Чужая\n\
001;;5514000;6140000;;Ж.д. вокзал;;Привокзальная пл.\n\
002;;5515000;6140000;;\n\
003;;5516000;6140000;;Площадь Революции;;пр. Ленина\n\
004;;5517000;6140000;;Лишняя остановка\n";

    #[test]
    fn test_normalize_route_num() {
        assert_eq!(normalize_route_num("14A"), normalize_route_num("14А"));
        assert_eq!(normalize_route_num(" o "), normalize_route_num("О"));
        assert_eq!(normalize_route_num("12k"), "12К");
        assert_eq!(normalize_route_num("b3"), "В3");
    }

    #[test]
    fn test_parse_routes_inheritance_and_filtering() {
        let routes = parse_routes(SAMPLE_ROUTES);
        // Should contain 14А a-b, 14А b-a, and fallback 25 a-b (3 total)
        assert_eq!(routes.len(), 3);
        assert!(routes
            .iter()
            .any(|r| r.transport == TransportType::Bus && r.route_num == "14А" && r.route_type == "a-b"));
        assert!(routes
            .iter()
            .any(|r| r.transport == TransportType::Bus && r.route_num == "14А" && r.route_type == "b-a"));
        assert!(routes
            .iter()
            .any(|r| r.transport == TransportType::Trol && r.route_num == "25"));
        assert!(!routes.iter().any(|r| r.route_name.contains("Праздничный")));
        assert!(!routes.iter().any(|r| r.route_num.contains("11")));
    }

    #[test]
    fn test_parse_stops_bom_inheritance_and_scale() {
        let routes = parse_routes(SAMPLE_ROUTES);
        let allowed: HashSet<String> = routes
            .iter()
            .flat_map(|r| r.stop_ids.iter().cloned())
            .collect();
        let stops = parse_stops(SAMPLE_STOPS, &allowed, &routes);

        assert_eq!(stops.len(), 3);
        assert!(!stops.contains_key("9999"));
        assert!(!stops.contains_key("004"));

        let s1 = &stops["001"];
        assert!((s1.lat - 55.14000).abs() < 1e-6);
        assert!((s1.lng - 61.40000).abs() < 1e-6);
        assert_eq!(s1.name, "Ж.д. вокзал");

        // Inherited name from stop 001
        let s2 = &stops["002"];
        assert_eq!(s2.name, "Ж.д. вокзал");
        assert!((s2.lat - 55.15000).abs() < 1e-6);
    }

    #[test]
    fn test_parse_gps_lng_lat_order_and_flags() {
        let gps = "\
1,19,61399429,55160069,20,88,014 z\n\
2,14A,61413738,55141491,30,10,8060 z\n\
3,O,61400000,55150000,15,180,1227\n";
        let vehicles = parse_gps(gps);
        assert_eq!(vehicles.len(), 3);

        let v0 = &vehicles[0];
        assert_eq!(v0.transport, TransportType::Trol);
        assert!((v0.lng - 61.399429).abs() < 1e-6);
        assert!((v0.lat - 55.160069).abs() < 1e-6);
        assert!(v0.low_floor);
        assert_eq!(v0.id, "trol_014");

        let v1 = &vehicles[1];
        assert_eq!(v1.transport, TransportType::Bus);
        assert_eq!(v1.normalized_num, normalize_route_num("14А"));
        assert!(v1.low_floor);

        let v2 = &vehicles[2];
        assert_eq!(v2.transport, TransportType::Tram);
        assert_eq!(v2.normalized_num, "О");
        assert!(!v2.low_floor);
    }

    #[test]
    fn test_eta_direction_disambiguation_and_arriving() {
        let routes = parse_routes(SAMPLE_ROUTES);
        let allowed: HashSet<String> = routes
            .iter()
            .flat_map(|r| r.stop_ids.iter().cloned())
            .collect();
        let stops = parse_stops(SAMPLE_STOPS, &allowed, &routes);
        let mut by_route = std::collections::HashMap::new();
        for (i, r) in routes.iter().enumerate() {
            by_route
                .entry((r.transport, r.normalized_num.clone()))
                .or_insert_with(Vec::new)
                .push(i);
        }

        // Vehicle moving NORTH (bearing 0) between 001 (55.14) and 002 (55.15), heading to 003 (55.16)
        // Vehicle moving SOUTH (bearing 180) between 001 and 002 (already passed 003!)
        // Vehicle very close to 003 (arriving now)
        let gps = "\
2,14A,61400000,55145000,25,0,101 z\n\
2,14A,61400000,55145000,25,180,102\n\
2,14A,61400000,55159500,15,0,103\n";
        let vehicles = parse_gps(gps);
        let arrivals = compute_stop_arrivals("003", &vehicles, &routes, &stops, &by_route);

        // 102 is moving south (away from 003), so it must NOT appear as arriving at 003
        assert!(arrivals.iter().all(|a| a.vehicle_id != "bus_102"));
        assert_eq!(arrivals.len(), 2);

        // 103 should be first and marked arriving_now
        assert_eq!(arrivals[0].vehicle_id, "bus_103");
        assert!(arrivals[0].arriving_now);
        assert_eq!(arrivals[0].eta_minutes, 0);

        // 101 should be second with eta_minutes > 0
        assert_eq!(arrivals[1].vehicle_id, "bus_101");
        assert!(!arrivals[1].arriving_now);
        assert!(arrivals[1].eta_minutes >= 2);
        assert_eq!(arrivals[1].stops_away, 1);
    }

    #[test]
    fn test_alert_evaluator_deduplication_and_stages() {
        let mut ev = AlertEvaluator::new();
        let rule = AlertRule {
            id: "a1".to_string(),
            stop_id: "003".to_string(),
            stop_name: "Площадь Революции".to_string(),
            transport: Some(TransportType::Bus),
            route_num: Some("14A".to_string()), // Latin homoglyph
            lead_minutes: 5,
            notify_arriving: true,
            enabled: true,
        };

        let make_arr = |eta_min: i64, arriving: bool, dist: f64| StopArrival {
            vehicle_id: "bus_101".to_string(),
            transport: TransportType::Bus,
            route_num: "14А".to_string(),
            normalized_num: normalize_route_num("14А"),
            direction_name: "Ж.д. вокзал - Центр".to_string(),
            route_type: "a-b".to_string(),
            eta_seconds: eta_min * 60,
            eta_minutes: eta_min,
            distance_meters: dist,
            stops_away: if arriving { 0 } else { 2 },
            arriving_now: arriving,
            low_floor: true,
            speed_kmh: 25.0,
        };

        // 1) 4 min away -> fires LeadTime once
        let a1 = [make_arr(4, false, 1200.0)];
        let (events, etas) = ev.evaluate(&[rule.clone()], |_| &a1);
        assert_eq!(events.len(), 1);
        assert_eq!(events[0].kind, AlertKind::LeadTime);
        assert_eq!(etas[0].eta_minutes, Some(4));

        // 2) 3 min away -> does NOT duplicate LeadTime
        let a2 = [make_arr(3, false, 900.0)];
        let (events, _) = ev.evaluate(&[rule.clone()], |_| &a2);
        assert!(events.is_empty());

        // 3) Arriving now -> fires ArrivingNow once
        let a3 = [make_arr(0, true, 80.0)];
        let (events, etas) = ev.evaluate(&[rule.clone()], |_| &a3);
        assert_eq!(events.len(), 1);
        assert_eq!(events[0].kind, AlertKind::ArrivingNow);
        assert!(etas[0].arriving_now);

        // 4) Still arriving -> does NOT duplicate ArrivingNow
        let (events, _) = ev.evaluate(&[rule.clone()], |_| &a3);
        assert!(events.is_empty());

        // 5) Vehicle leaves (empty arrivals) -> state resets
        let empty: [StopArrival; 0] = [];
        let (events, _) = ev.evaluate(&[rule.clone()], |_| &empty);
        assert!(events.is_empty());

        // 6) Next bus (same id) approaches again -> fires LeadTime again
        let (events, _) = ev.evaluate(&[rule], |_| &a1);
        assert_eq!(events.len(), 1);
        assert_eq!(events[0].kind, AlertKind::LeadTime);
    }

    #[test]
    fn test_unicode_russian_search() {
        let mut engine = TransitEngine::new(CityConfig::chelyabinsk());
        engine.load_static_data(SAMPLE_STOPS, SAMPLE_ROUTES);
        engine.load_gps_text("2,14A,61400000,55145000,25,0,101 z\n");

        let res = engine.search("вокзал");
        assert!(!res.stops.is_empty());
        assert_eq!(res.stops[0].name, "Ж.д. вокзал");
        assert!(!res.routes.is_empty());

        let by_num = engine.search("14a");
        assert_eq!(by_num.routes.len(), 1);
        assert_eq!(by_num.routes[0].live_count, 1);
    }

    #[test]
    #[ignore]
    fn test_live_gortrans74() {
        let fetch = |url: &str| -> String {
            let out = std::process::Command::new("curl")
                .args(["-sSfL", "--max-time", "15", url])
                .output()
                .expect("curl should execute");
            assert!(
                out.status.success(),
                "curl failed for {}: {}",
                url,
                String::from_utf8_lossy(&out.stderr)
            );
            String::from_utf8(out.stdout).expect("UTF-8 response")
        };

        let stops_txt = fetch("https://gortrans74.ru/chelyabinsk/stops.txt");
        let routes_txt = fetch("https://gortrans74.ru/chelyabinsk/routes.txt");
        let gps_txt = fetch("https://gortrans74.ru/gps.txt");

        let mut engine = TransitEngine::new(CityConfig::chelyabinsk());
        let status = engine.load_and_cache_static_data(
            "/tmp/rus_bus_tracker_live_test",
            &stops_txt,
            &routes_txt,
        );
        let gps_res = engine.ingest_gps(&gps_txt);
        println!("LIVE STATUS: {:?}", status);
        println!("LIVE GPS COUNT: {}", gps_res.vehicles.len());
        assert!(status.ok);
        assert!(status.stops_count > 1000);
        assert!(status.routes_count > 80);
        assert!(gps_res.vehicles.len() > 20);

        let search = engine.search("вокзал");
        println!("SEARCH 'вокзал' stops={}", search.stops.len());
        let mut found_arrivals = 0;
        for stop in search.stops.iter().take(15) {
            let resp = engine.get_stop_arrivals(&stop.id);
            if !resp.arrivals.is_empty() {
                println!(
                    "STOP {} ({}) -> {} arrivals, first: {:?} №{} in {} min ({} m)",
                    stop.id,
                    stop.name,
                    resp.arrivals.len(),
                    resp.arrivals[0].transport,
                    resp.arrivals[0].route_num,
                    resp.arrivals[0].eta_minutes,
                    resp.arrivals[0].distance_meters
                );
                found_arrivals += resp.arrivals.len();
            }
        }
        assert!(found_arrivals > 0, "Expected live arrivals near вокзал");
    }

    #[test]
    fn test_decode_osrm_polyline() {
        use crate::route_shape::{decode_polyline, parse_osrm_route_response};
        // Classic Google polyline example: (38.5, -120.2), (40.7, -120.95), (43.252, -126.453)
        let encoded = "_p~iF~ps|U_ulLnnqC_mqNvxq`@";
        let pts = decode_polyline(encoded);
        assert_eq!(pts.len(), 3);
        assert!((pts[0].lat - 38.5).abs() < 1e-5);
        assert!((pts[0].lng - (-120.2)).abs() < 1e-5);
        assert!((pts[2].lat - 43.252).abs() < 1e-5);
        assert!((pts[2].lng - (-126.453)).abs() < 1e-5);

        let osrm_json = format!(
            r#"{{"code":"Ok","routes":[{{"geometry":"{}"}}]}}"#,
            encoded
        );
        let parsed = parse_osrm_route_response(&osrm_json);
        assert_eq!(parsed.len(), 3);
        assert!((parsed[1].lat - 40.7).abs() < 1e-5);
    }

    #[test]
    fn test_parse_overpass_tram_geometry_chaining() {
        use crate::route_shape::parse_overpass_tram_geometry;
        let overpass = r#"{
            "elements": [
                {
                    "type": "relation",
                    "id": 1,
                    "members": [
                        { "type": "way", "geometry": [{"lat": 55.14, "lon": 61.40}, {"lat": 55.15, "lon": 61.40}] },
                        { "type": "way", "geometry": [{"lat": 55.16, "lon": 61.40}, {"lat": 55.15, "lon": 61.40}] }
                    ]
                },
                {
                    "type": "relation",
                    "id": 2,
                    "members": [
                        { "type": "way", "geometry": [{"lat": 55.20, "lon": 61.50}, {"lat": 55.21, "lon": 61.50}] }
                    ]
                }
            ]
        }"#;
        // Request direction 55.16 -> 55.14 so relation 1 should be chosen and reversed cleanly
        let pts = parse_overpass_tram_geometry(overpass, 55.16, 61.40, 55.14, 61.40);
        assert_eq!(pts.len(), 3);
        assert!((pts[0].lat - 55.16).abs() < 1e-6);
        assert!((pts[1].lat - 55.15).abs() < 1e-6);
        assert!((pts[2].lat - 55.14).abs() < 1e-6);
    }
}
