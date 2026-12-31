package ru.chelbustracker.app.ui.sheets

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Accessible
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ru.chelbustracker.app.data.Stop
import ru.chelbustracker.app.data.StopArrival
import ru.chelbustracker.app.data.TransportType
import ru.chelbustracker.app.ui.theme.ArrivingPulse
import ru.chelbustracker.app.ui.theme.color

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StopDetailSheet(
    stop: Stop,
    arrivals: List<StopArrival>,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    onRouteClicked: (TransportType, String) -> Unit,
    onVehicleClicked: (String) -> Unit,
    onCreateAlert: (transport: TransportType?, routeNum: String?, leadMinutes: Long, notifyArriving: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var alertTarget by remember { mutableStateOf<Pair<TransportType?, String?>?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        stop.name,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (stop.street.isNotBlank()) {
                        Text(
                            stop.street,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(onClick = { alertTarget = null to null }) {
                    Icon(
                        Icons.Default.NotificationsNone,
                        contentDescription = "Создать уведомление",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                IconButton(onClick = onToggleFavorite) {
                    Icon(
                        if (isFavorite) Icons.Default.Star else Icons.Outlined.StarBorder,
                        contentDescription = "Избранное",
                        tint = if (isFavorite) Color(0xFFF59E0B) else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (stop.routes.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                ) {
                    stop.routes.forEach { badge ->
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(badge.transport.color())
                                .clickable { onRouteClicked(badge.transport, badge.routeNum) }
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Text(
                                "${badge.transport.shortLabelRu} ${badge.routeNum}",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            Text(
                "Прогноз прибытия",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(6.dp))

            if (arrivals.isEmpty()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 28.dp)
                ) {
                    Text(
                        "Сейчас поблизости нет транспорта на маршрутах к этой остановке",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                ) {
                    items(arrivals, key = { it.vehicleId }) { arrival ->
                        ArrivalRow(
                            arrival = arrival,
                            onRowClick = { onVehicleClicked(arrival.vehicleId) },
                            onBellClick = {
                                alertTarget = arrival.transport to arrival.routeNum
                            }
                        )
                        HorizontalDivider(thickness = 0.5.dp)
                    }
                }
            }
        }
    }

    val target = alertTarget
    if (target != null) {
        CreateAlertDialog(
            stopName = stop.name,
            transport = target.first,
            routeNum = target.second,
            onConfirm = { leadMin, notifyArriving ->
                onCreateAlert(target.first, target.second, leadMin, notifyArriving)
                alertTarget = null
            },
            onDismiss = { alertTarget = null }
        )
    }
}

@Composable
private fun ArrivalRow(
    arrival: StopArrival,
    onRowClick: () -> Unit,
    onBellClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onRowClick)
            .padding(vertical = 10.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(width = 48.dp, height = 34.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(arrival.transport.color())
        ) {
            Text(
                arrival.routeNum,
                color = Color.White,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleSmall
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    arrival.transport.labelRu,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold
                )
                if (arrival.lowFloor) {
                    Spacer(modifier = Modifier.width(5.dp))
                    Icon(
                        Icons.AutoMirrored.Filled.Accessible,
                        contentDescription = "Низкопольный",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            Text(
                arrival.directionName.ifBlank { "По маршруту" },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                "~${arrival.distanceMeters.toInt()} м • ост.: ${arrival.stopsAway}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Column(horizontalAlignment = Alignment.End) {
            val badgeBg = if (arrival.arrivingNow) ArrivingPulse else MaterialTheme.colorScheme.primaryContainer
            val badgeFg = if (arrival.arrivingNow) Color.White else MaterialTheme.colorScheme.onPrimaryContainer
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(badgeBg)
                    .padding(horizontal = 9.dp, vertical = 4.dp)
            ) {
                Text(
                    if (arrival.arrivingNow) "Подъезжает" else "${arrival.etaMinutes} мин",
                    color = badgeFg,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        IconButton(onClick = onBellClick) {
            Icon(
                Icons.Default.NotificationsActive,
                contentDescription = "Напомнить",
                tint = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
fun CreateAlertDialog(
    stopName: String,
    transport: TransportType?,
    routeNum: String?,
    onConfirm: (leadMinutes: Long, notifyArriving: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedMinutes by remember { mutableLongStateOf(5L) }
    var notifyArriving by remember { mutableStateOf(true) }
    val options = listOf(1L, 3L, 5L, 7L, 10L, 15L)

    val title = if (routeNum != null && transport != null) {
        "${transport.labelRu} №$routeNum"
    } else {
        "Любой транспорт"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Уведомление о прибытии") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "$title → «$stopName»",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    "Предупредить за:",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    options.forEach { min ->
                        FilterChip(
                            selected = selectedMinutes == min,
                            onClick = { selectedMinutes = min },
                            label = { Text("$min мин") }
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        "Уведомить при подъезде",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(
                        checked = notifyArriving,
                        onCheckedChange = { notifyArriving = it }
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(selectedMinutes, notifyArriving) }) {
                Text("Сохранить")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Отмена")
            }
        }
    )
}
