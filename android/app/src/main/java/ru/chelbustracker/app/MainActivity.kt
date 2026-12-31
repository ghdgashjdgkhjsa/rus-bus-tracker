package ru.chelbustracker.app

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import org.maplibre.android.MapLibre
import ru.chelbustracker.app.service.BusMonitorService
import ru.chelbustracker.app.service.NotificationHelper
import ru.chelbustracker.app.ui.MainViewModel
import ru.chelbustracker.app.ui.map.MapScreen
import ru.chelbustracker.app.ui.screens.AlertsScreen
import ru.chelbustracker.app.ui.screens.FavoritesScreen
import ru.chelbustracker.app.ui.sheets.StopDetailSheet
import ru.chelbustracker.app.ui.sheets.VehicleDetailSheet
import ru.chelbustracker.app.ui.theme.RusBusTrackerTheme

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    private val alertsDisabledReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            viewModel.reloadAlertsFromPrefs()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // MUST initialize MapLibre BEFORE inflating MapView
        MapLibre.getInstance(this)

        NotificationHelper.ensureChannels(this)
        handleFocusIntent(intent)

        val filter = IntentFilter(BusMonitorService.ACTION_ALERTS_DISABLED)
        ContextCompat.registerReceiver(
            this,
            alertsDisabledReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )

        setContent {
            RusBusTrackerTheme {
                val state by viewModel.uiState.collectAsState()

                var hasNotifPermission by remember {
                    mutableStateOf(NotificationHelper.hasNotificationPermission(this))
                }
                var hasLocationPermission by remember {
                    mutableStateOf(hasLocationPerm())
                }

                val notifLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) { granted ->
                    hasNotifPermission = granted
                }

                val locationLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestMultiplePermissions()
                ) { result ->
                    hasLocationPermission = result.values.any { it }
                }

                LaunchedEffect(Unit) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotifPermission) {
                        notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }

                val activeAlertsCount = state.alertRules.count { it.enabled }

                Scaffold(
                    bottomBar = {
                        NavigationBar {
                            NavigationBarItem(
                                selected = state.activeTab == 0,
                                onClick = { viewModel.setActiveTab(0) },
                                icon = { Icon(Icons.Default.Map, contentDescription = null) },
                                label = { Text("Карта") }
                            )
                            NavigationBarItem(
                                selected = state.activeTab == 1,
                                onClick = { viewModel.setActiveTab(1) },
                                icon = { Icon(Icons.Default.Star, contentDescription = null) },
                                label = { Text("Избранное") }
                            )
                            NavigationBarItem(
                                selected = state.activeTab == 2,
                                onClick = { viewModel.setActiveTab(2) },
                                icon = {
                                    BadgedBox(
                                        badge = {
                                            if (activeAlertsCount > 0) {
                                                Badge { Text("$activeAlertsCount") }
                                            }
                                        }
                                    ) {
                                        Icon(Icons.Default.Notifications, contentDescription = null)
                                    }
                                },
                                label = { Text("Уведомления") }
                            )
                        }
                    }
                ) { padding ->
                    Box(modifier = Modifier.padding(padding)) {
                        when (state.activeTab) {
                            0 -> MapScreen(
                                state = state,
                                hasLocationPermission = hasLocationPermission,
                                onRequestLocationPermission = {
                                    locationLauncher.launch(
                                        arrayOf(
                                            Manifest.permission.ACCESS_FINE_LOCATION,
                                            Manifest.permission.ACCESS_COARSE_LOCATION
                                        )
                                    )
                                },
                                onSearchQueryChange = viewModel::onSearchQueryChange,
                                onClearSearch = viewModel::clearSearch,
                                onFilterSelected = viewModel::setFilter,
                                onStopSelected = { viewModel.selectStop(it) },
                                onVehicleSelected = viewModel::selectVehicle,
                                onRouteSelected = { t, num, title ->
                                    viewModel.selectRoute(t, num, title)
                                },
                                onToggleRouteDirection = viewModel::toggleRouteDirection,
                                onClearRouteSelection = viewModel::clearRouteSelection,
                                onCycleMapStyle = viewModel::cycleMapStyle,
                                onToggle3DMode = viewModel::toggle3DMode,
                                onRefreshNow = { viewModel.refreshGpsOnce(force = true) },
                                onMapCameraFocused = viewModel::onCameraFocused,
                                onMapBoundsFocused = viewModel::onBoundsFocused
                            )

                            1 -> {
                                val favStops = remember(state.stops, state.favoriteStopIds) {
                                    state.stops.filter { it.id in state.favoriteStopIds }
                                }
                                val liveCounts = remember(state.vehicles) {
                                    state.vehicles.groupingBy { "${it.transport.wire}:${it.routeNum}" }.eachCount()
                                }
                                FavoritesScreen(
                                    favoriteStops = favStops,
                                    favoriteStopArrivals = state.favoriteStopArrivals,
                                    favoriteRoutes = state.favoriteRoutes,
                                    routeLiveCounts = liveCounts,
                                    onStopClick = { viewModel.selectStop(it, focusCamera = true) },
                                    onRemoveStop = viewModel::toggleFavoriteStop,
                                    onRouteClick = { t, num, title ->
                                        viewModel.selectRoute(t, num, title)
                                    },
                                    onRemoveRoute = {
                                        viewModel.toggleFavoriteRoute(it.transport, it.routeNum, it.title)
                                    }
                                )
                            }

                            2 -> AlertsScreen(
                                rules = state.alertRules,
                                liveEtas = state.alertLiveEtas,
                                hasNotificationPermission = hasNotifPermission,
                                onRequestNotificationPermission = {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                },
                                onToggleRule = viewModel::toggleAlertRule,
                                onDeleteRule = viewModel::deleteAlertRule,
                                onTestNotification = {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotifPermission) {
                                        notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    } else {
                                        viewModel.sendTestNotification()
                                    }
                                }
                            )
                        }
                    }

                    // Stop bottom sheet
                    val selectedStop = state.selectedStop
                    if (selectedStop != null) {
                        StopDetailSheet(
                            stop = selectedStop,
                            arrivals = state.selectedStopArrivals,
                            isFavorite = selectedStop.id in state.favoriteStopIds,
                            onToggleFavorite = { viewModel.toggleFavoriteStop(selectedStop.id) },
                            onRouteClicked = { t, num ->
                                viewModel.selectRoute(t, num)
                            },
                            onVehicleClicked = { vid -> viewModel.selectVehicle(vid) },
                            onCreateAlert = { t, num, leadMin, notifyArriving ->
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotifPermission) {
                                    notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                                viewModel.addAlertRule(
                                    stop = selectedStop,
                                    transport = t,
                                    routeNum = num,
                                    leadMinutes = leadMin,
                                    notifyArriving = notifyArriving
                                )
                            },
                            onDismiss = viewModel::dismissStopSheet
                        )
                    }

                    // Vehicle bottom sheet
                    val vDetails = state.selectedVehicleDetails
                    val selVehicle = vDetails?.vehicle
                    if (vDetails != null && selVehicle != null) {
                        val isFavRoute = state.favoriteRoutes.any {
                            it.transport == selVehicle.transport && it.routeNum == selVehicle.routeNum
                        }
                        VehicleDetailSheet(
                            details = vDetails,
                            isFavoriteRoute = isFavRoute,
                            onToggleFavoriteRoute = {
                                viewModel.toggleFavoriteRoute(
                                    selVehicle.transport,
                                    selVehicle.routeNum,
                                    vDetails.directionName
                                )
                            },
                            onShowRouteOnMap = {
                                viewModel.selectRoute(
                                    selVehicle.transport,
                                    selVehicle.routeNum,
                                    vDetails.directionName
                                )
                            },
                            onUpcomingStopClicked = { stopId ->
                                viewModel.selectStopById(stopId, focusCamera = true)
                            },
                            onDismiss = viewModel::dismissVehicleSheet
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleFocusIntent(intent)
    }

    override fun onDestroy() {
        unregisterReceiver(alertsDisabledReceiver)
        super.onDestroy()
    }

    private fun handleFocusIntent(intent: Intent?) {
        val stopId = intent?.getStringExtra(EXTRA_FOCUS_STOP_ID) ?: return
        viewModel.selectStopById(stopId, focusCamera = true)
    }

    private fun hasLocationPerm(): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    companion object {
        const val EXTRA_FOCUS_STOP_ID = "extra_focus_stop_id"
    }
}
