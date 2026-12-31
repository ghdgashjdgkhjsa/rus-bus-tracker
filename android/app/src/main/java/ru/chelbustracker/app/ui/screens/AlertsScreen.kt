package ru.chelbustracker.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ru.chelbustracker.app.data.AlertLiveEta
import ru.chelbustracker.app.data.AlertRule
import ru.chelbustracker.app.ui.theme.ArrivingPulse
import ru.chelbustracker.app.ui.theme.color

@Composable
fun AlertsScreen(
    rules: List<AlertRule>,
    liveEtas: Map<String, AlertLiveEta>,
    hasNotificationPermission: Boolean,
    onRequestNotificationPermission: () -> Unit,
    onToggleRule: (String, Boolean) -> Unit,
    onDeleteRule: (String) -> Unit,
    onTestNotification: () -> Unit
) {
    val activeCount = rules.count { it.enabled }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (activeCount > 0) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    }
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            if (activeCount > 0) Icons.Default.NotificationsActive else Icons.Default.NotificationsOff,
                            contentDescription = null,
                            tint = if (activeCount > 0) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                if (activeCount > 0) {
                                    "Фоновый мониторинг активен ($activeCount)"
                                } else {
                                    "Фоновый мониторинг выключен"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                "Проверка каждые 15 сек, уведомления при приближении и подъезде к остановке.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!hasNotificationPermission) {
                            Button(onClick = onRequestNotificationPermission) {
                                Text("Разрешить уведомления")
                            }
                        }
                        OutlinedButton(onClick = onTestNotification) {
                            Text("Тест уведомления")
                        }
                    }
                }
            }
        }

        if (rules.isEmpty()) {
            item {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 48.dp, horizontal = 24.dp)
                ) {
                    Text(
                        "Нажмите на любую остановку на карте, затем на колокольчик рядом с маршрутом — здесь появится ваше уведомление.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            items(rules, key = { it.id }) { rule ->
                val eta = liveEtas[rule.id]
                AlertRuleCard(
                    rule = rule,
                    liveEta = eta,
                    onToggle = { enabled -> onToggleRule(rule.id, enabled) },
                    onDelete = { onDeleteRule(rule.id) }
                )
            }
        }
    }
}

@Composable
private fun AlertRuleCard(
    rule: AlertRule,
    liveEta: AlertLiveEta?,
    onToggle: (Boolean) -> Unit,
    onDelete: () -> Unit
) {
    val badgeColor = rule.transport?.color() ?: MaterialTheme.colorScheme.primary
    val routeTitle = if (rule.routeNum != null && rule.transport != null) {
        "${rule.transport.labelRu} №${rule.routeNum}"
    } else {
        "Любой транспорт"
    }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(14.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(width = 48.dp, height = 38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(badgeColor.copy(alpha = if (rule.enabled) 1f else 0.45f))
            ) {
                Text(
                    rule.routeNum ?: "Все",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.labelLarge
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    rule.stopName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    "$routeTitle • за ${rule.leadMinutes} мин" +
                        if (rule.notifyArriving) " + при подъезде" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (rule.enabled && liveEta != null) {
                    Spacer(modifier = Modifier.height(4.dp))
                    val etaText = when {
                        liveEta.arrivingNow -> "Подъезжает (№${liveEta.approachingRoute ?: "?"})"
                        liveEta.etaMinutes != null ->
                            "Ближайший №${liveEta.approachingRoute ?: "?"} через ${liveEta.etaMinutes} мин"
                        else -> "Сейчас машин поблизости нет"
                    }
                    Text(
                        etaText,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (liveEta.arrivingNow) ArrivingPulse else MaterialTheme.colorScheme.primary
                    )
                }
            }
            Switch(
                checked = rule.enabled,
                onCheckedChange = onToggle
            )
            IconButton(
                onClick = onDelete,
                modifier = Modifier.size(34.dp)
            ) {
                Icon(
                    Icons.Default.DeleteOutline,
                    contentDescription = "Удалить",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
