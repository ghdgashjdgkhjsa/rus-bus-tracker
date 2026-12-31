use std::panic::{catch_unwind, AssertUnwindSafe};

use jni::objects::{JClass, JString};
use jni::sys::{jboolean, jdouble, jstring, JNI_TRUE};
use jni::JNIEnv;
use serde_json::json;

use crate::engine::CACHE_TTL_SECS;
use crate::models::{AlertRule, BackgroundPollResponse};
use crate::route_shape::{parse_osrm_route_response, parse_overpass_tram_geometry};
use crate::with_engine;

fn get_string(env: &mut JNIEnv, input: JString) -> Result<String, String> {
    env.get_string(&input)
        .map(|s| s.into())
        .map_err(|e| format!("JNI get_string failed: {}", e))
}

fn to_jstring(env: &mut JNIEnv, value: String) -> jstring {
    match env.new_string(value) {
        Ok(s) => s.into_raw(),
        Err(_) => std::ptr::null_mut(),
    }
}

fn run_json<F>(env: &mut JNIEnv, f: F) -> jstring
where
    F: FnOnce() -> String,
{
    let result = catch_unwind(AssertUnwindSafe(f)).unwrap_or_else(|_| {
        json!({ "error": "Internal Rust panic caught across JNI boundary" }).to_string()
    });
    to_jstring(env, result)
}

#[no_mangle]
pub extern "system" fn Java_ru_chelbustracker_app_rust_NativeBridge_initFromCache(
    mut env: JNIEnv,
    _class: JClass,
    cache_dir: JString,
    allow_stale: jboolean,
) -> jstring {
    let dir = get_string(&mut env, cache_dir).unwrap_or_default();
    let max_age = if allow_stale == JNI_TRUE {
        0
    } else {
        CACHE_TTL_SECS
    };
    run_json(&mut env, || {
        let status = with_engine(|eng| eng.init_from_cache(&dir, max_age));
        serde_json::to_string(&status)
            .unwrap_or_else(|e| json!({"ok": false, "error": e.to_string()}).to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_ru_chelbustracker_app_rust_NativeBridge_loadStaticData(
    mut env: JNIEnv,
    _class: JClass,
    cache_dir: JString,
    stops_text: JString,
    routes_text: JString,
) -> jstring {
    let dir = get_string(&mut env, cache_dir).unwrap_or_default();
    let stops = get_string(&mut env, stops_text).unwrap_or_default();
    let routes = get_string(&mut env, routes_text).unwrap_or_default();
    run_json(&mut env, || {
        let status = with_engine(|eng| eng.load_and_cache_static_data(&dir, &stops, &routes));
        serde_json::to_string(&status)
            .unwrap_or_else(|e| json!({"ok": false, "error": e.to_string()}).to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_ru_chelbustracker_app_rust_NativeBridge_ingestGps(
    mut env: JNIEnv,
    _class: JClass,
    gps_text: JString,
) -> jstring {
    let gps = get_string(&mut env, gps_text).unwrap_or_default();
    run_json(&mut env, || {
        let resp = with_engine(|eng| eng.ingest_gps(&gps));
        serde_json::to_string(&resp).unwrap_or_else(|e| {
            json!({"vehicles": [], "updated_epoch_sec": 0, "error": e.to_string()}).to_string()
        })
    })
}

#[no_mangle]
pub extern "system" fn Java_ru_chelbustracker_app_rust_NativeBridge_ingestGpsAndEvaluateAlerts(
    mut env: JNIEnv,
    _class: JClass,
    gps_text: JString,
    alerts_json: JString,
) -> jstring {
    let gps = get_string(&mut env, gps_text).unwrap_or_default();
    let raw = get_string(&mut env, alerts_json).unwrap_or_else(|_| "[]".to_string());
    run_json(&mut env, || {
        let rules: Vec<AlertRule> = serde_json::from_str(&raw).unwrap_or_default();
        let resp: BackgroundPollResponse =
            with_engine(|eng| eng.ingest_gps_and_evaluate_alerts(&gps, &rules));
        serde_json::to_string(&resp).unwrap_or_else(|e| {
            json!({
                "vehicles_count": 0,
                "updated_epoch_sec": 0,
                "events": [],
                "alert_etas": [],
                "error": e.to_string()
            })
            .to_string()
        })
    })
}

#[no_mangle]
pub extern "system" fn Java_ru_chelbustracker_app_rust_NativeBridge_evaluateAlerts(
    mut env: JNIEnv,
    _class: JClass,
    alerts_json: JString,
) -> jstring {
    let raw = get_string(&mut env, alerts_json).unwrap_or_else(|_| "[]".to_string());
    run_json(&mut env, || {
        let rules: Vec<AlertRule> = serde_json::from_str(&raw).unwrap_or_default();
        let resp = with_engine(|eng| eng.evaluate_alerts_status(&rules));
        serde_json::to_string(&resp).unwrap_or_else(|e| {
            json!({
                "vehicles_count": 0,
                "updated_epoch_sec": 0,
                "events": [],
                "alert_etas": [],
                "error": e.to_string()
            })
            .to_string()
        })
    })
}

#[no_mangle]
pub extern "system" fn Java_ru_chelbustracker_app_rust_NativeBridge_getStops(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    run_json(&mut env, || {
        let stops = with_engine(|eng| eng.get_stops());
        serde_json::to_string(&stops).unwrap_or_else(|_| "[]".to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_ru_chelbustracker_app_rust_NativeBridge_getRoutes(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    run_json(&mut env, || {
        let routes = with_engine(|eng| eng.get_routes());
        serde_json::to_string(&routes).unwrap_or_else(|_| "[]".to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_ru_chelbustracker_app_rust_NativeBridge_getRouteGeometry(
    mut env: JNIEnv,
    _class: JClass,
    transport: JString,
    route_num: JString,
) -> jstring {
    let t = get_string(&mut env, transport).unwrap_or_default();
    let r = get_string(&mut env, route_num).unwrap_or_default();
    run_json(&mut env, || {
        let geom = with_engine(|eng| eng.get_route_geometry(&t, &r));
        serde_json::to_string(&geom).unwrap_or_else(|_| "[]".to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_ru_chelbustracker_app_rust_NativeBridge_getStopArrivals(
    mut env: JNIEnv,
    _class: JClass,
    stop_id: JString,
) -> jstring {
    let sid = get_string(&mut env, stop_id).unwrap_or_default();
    run_json(&mut env, || {
        let resp = with_engine(|eng| eng.get_stop_arrivals(&sid));
        serde_json::to_string(&resp).unwrap_or_else(|e| {
            json!({"stop": null, "arrivals": [], "updated_epoch_sec": 0, "error": e.to_string()})
                .to_string()
        })
    })
}

#[no_mangle]
pub extern "system" fn Java_ru_chelbustracker_app_rust_NativeBridge_getVehicleDetails(
    mut env: JNIEnv,
    _class: JClass,
    vehicle_id: JString,
) -> jstring {
    let vid = get_string(&mut env, vehicle_id).unwrap_or_default();
    run_json(&mut env, || {
        let resp = with_engine(|eng| eng.get_vehicle_details(&vid));
        serde_json::to_string(&resp).unwrap_or_else(|e| {
            json!({"vehicle": null, "direction_name": "", "route_type": "", "upcoming_stops": [], "error": e.to_string()})
                .to_string()
        })
    })
}

#[no_mangle]
pub extern "system" fn Java_ru_chelbustracker_app_rust_NativeBridge_search(
    mut env: JNIEnv,
    _class: JClass,
    query: JString,
) -> jstring {
    let q = get_string(&mut env, query).unwrap_or_default();
    run_json(&mut env, || {
        let resp = with_engine(|eng| eng.search(&q));
        serde_json::to_string(&resp).unwrap_or_else(|_| r#"{"routes":[],"stops":[]}"#.to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_ru_chelbustracker_app_rust_NativeBridge_decodeOsrmRoute(
    mut env: JNIEnv,
    _class: JClass,
    osrm_json: JString,
) -> jstring {
    let raw = get_string(&mut env, osrm_json).unwrap_or_default();
    run_json(&mut env, || {
        let pts = parse_osrm_route_response(&raw);
        serde_json::to_string(&pts).unwrap_or_else(|_| "[]".to_string())
    })
}

#[no_mangle]
pub extern "system" fn Java_ru_chelbustracker_app_rust_NativeBridge_parseOverpassRoute(
    mut env: JNIEnv,
    _class: JClass,
    overpass_json: JString,
    start_lat: jdouble,
    start_lng: jdouble,
    end_lat: jdouble,
    end_lng: jdouble,
) -> jstring {
    let raw = get_string(&mut env, overpass_json).unwrap_or_default();
    run_json(&mut env, || {
        let pts = parse_overpass_tram_geometry(&raw, start_lat, start_lng, end_lat, end_lng);
        serde_json::to_string(&pts).unwrap_or_else(|_| "[]".to_string())
    })
}
