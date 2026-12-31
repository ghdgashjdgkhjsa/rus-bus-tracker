use std::collections::{HashMap, HashSet};

use crate::models::{AlertKind, AlertLiveEta, AlertRule, AlertTriggerEvent, StopArrival};
use crate::parser::normalize_route_num;

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
enum AlertStage {
    None,
    LeadNotified,
    ArrivingNotified,
}

#[derive(Default)]
pub struct AlertEvaluator {
    state: HashMap<(String, String), AlertStage>,
}

impl AlertEvaluator {
    pub fn new() -> Self {
        Self {
            state: HashMap::new(),
        }
    }

    /// Evaluates active alert rules against precomputed stop arrivals.
    /// Ensures each approaching vehicle triggers lead notification once and arriving-now once.
    pub fn evaluate<'a, F>(
        &mut self,
        rules: &[AlertRule],
        mut get_arrivals: F,
    ) -> (Vec<AlertTriggerEvent>, Vec<AlertLiveEta>)
    where
        F: FnMut(&str) -> &'a [StopArrival],
    {
        let mut events = Vec::new();
        let mut live_etas = Vec::new();
        let mut active_keys: HashSet<(String, String)> = HashSet::new();

        for rule in rules {
            if !rule.enabled {
                continue;
            }
            let norm_filter = rule.route_num.as_deref().map(normalize_route_num);
            let arrivals = get_arrivals(&rule.stop_id);

            let matching: Vec<&StopArrival> = arrivals
                .iter()
                .filter(|a| {
                    if let Some(t) = rule.transport {
                        if a.transport != t {
                            return false;
                        }
                    }
                    if let Some(ref nf) = norm_filter {
                        if !nf.is_empty() && &a.normalized_num != nf {
                            return false;
                        }
                    }
                    true
                })
                .collect();

            if let Some(nearest) = matching.first() {
                live_etas.push(AlertLiveEta {
                    alert_id: rule.id.clone(),
                    eta_minutes: Some(nearest.eta_minutes),
                    arriving_now: nearest.arriving_now,
                    approaching_route: Some(nearest.route_num.clone()),
                    distance_meters: Some(nearest.distance_meters),
                });
            } else {
                live_etas.push(AlertLiveEta {
                    alert_id: rule.id.clone(),
                    eta_minutes: None,
                    arriving_now: false,
                    approaching_route: None,
                    distance_meters: None,
                });
            }

            for arrival in matching {
                let key = (rule.id.clone(), arrival.vehicle_id.clone());
                let stage = self.state.get(&key).copied().unwrap_or(AlertStage::None);

                // Keep key active while vehicle is still approaching within generous buffer
                let within_lead = arrival.eta_minutes <= rule.lead_minutes;
                if arrival.arriving_now || within_lead || arrival.eta_minutes <= rule.lead_minutes + 3 {
                    active_keys.insert(key.clone());
                }

                if arrival.arriving_now && rule.notify_arriving {
                    if stage != AlertStage::ArrivingNotified {
                        self.state.insert(key, AlertStage::ArrivingNotified);
                        let t_name = arrival.transport.display_ru();
                        events.push(AlertTriggerEvent {
                            alert_id: rule.id.clone(),
                            vehicle_id: arrival.vehicle_id.clone(),
                            stop_id: rule.stop_id.clone(),
                            stop_name: rule.stop_name.clone(),
                            transport: arrival.transport,
                            route_num: arrival.route_num.clone(),
                            kind: AlertKind::ArrivingNow,
                            eta_minutes: 0,
                            distance_meters: arrival.distance_meters,
                            title: format!("{} №{} подъезжает!", t_name, arrival.route_num),
                            body: format!(
                                "Остановка «{}» ({} м)",
                                rule.stop_name,
                                arrival.distance_meters.round() as i64
                            ),
                        });
                    }
                } else if within_lead && !arrival.arriving_now && stage == AlertStage::None {
                    self.state.insert(key, AlertStage::LeadNotified);
                    let t_name = arrival.transport.display_ru();
                    events.push(AlertTriggerEvent {
                        alert_id: rule.id.clone(),
                        vehicle_id: arrival.vehicle_id.clone(),
                        stop_id: rule.stop_id.clone(),
                        stop_name: rule.stop_name.clone(),
                        transport: arrival.transport,
                        route_num: arrival.route_num.clone(),
                        kind: AlertKind::LeadTime,
                        eta_minutes: arrival.eta_minutes,
                        distance_meters: arrival.distance_meters,
                        title: format!(
                            "{} №{} через {} мин",
                            t_name, arrival.route_num, arrival.eta_minutes
                        ),
                        body: format!(
                            "Прибытие на «{}» (~{} м, ост.: {})",
                            rule.stop_name,
                            arrival.distance_meters.round() as i64,
                            arrival.stops_away
                        ),
                    });
                }
            }
        }

        // Remove stale entries for vehicles that left the stop or disabled rules
        self.state.retain(|k, _| active_keys.contains(k));

        (events, live_etas)
    }
}
