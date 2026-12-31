package ru.chelbustracker.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import ru.chelbustracker.app.data.TransportType

val BusGreen = Color(0xFF16A34A)
val TrolBlue = Color(0xFF2563EB)
val TramRed = Color(0xFFDC2626)
val MinibusAmber = Color(0xFFD97706)
val ArrivingPulse = Color(0xFF059669)

fun TransportType.color(): Color = when (this) {
    TransportType.BUS -> BusGreen
    TransportType.TROL -> TrolBlue
    TransportType.TRAM -> TramRed
    TransportType.MINIBUS -> MinibusAmber
}

fun TransportType.colorInt(): Int = when (this) {
    TransportType.BUS -> 0xFF16A34A.toInt()
    TransportType.TROL -> 0xFF2563EB.toInt()
    TransportType.TRAM -> 0xFFDC2626.toInt()
    TransportType.MINIBUS -> 0xFFD97706.toInt()
}

private val LightColors = lightColorScheme(
    primary = Color(0xFF0F766E),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFCCFBF1),
    onPrimaryContainer = Color(0xFF134E4A),
    secondary = Color(0xFF2563EB),
    background = Color(0xFFF8FAFC),
    surface = Color.White,
    surfaceVariant = Color(0xFFF1F5F9),
    onSurface = Color(0xFF0F172A),
    onSurfaceVariant = Color(0xFF475569)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF2DD4BF),
    onPrimary = Color(0xFF042F2E),
    primaryContainer = Color(0xFF115E59),
    onPrimaryContainer = Color(0xFFCCFBF1),
    secondary = Color(0xFF60A5FA),
    background = Color(0xFF0B1220),
    surface = Color(0xFF111827),
    surfaceVariant = Color(0xFF1F2937),
    onSurface = Color(0xFFF1F5F9),
    onSurfaceVariant = Color(0xFF94A3B8)
)

@Composable
fun RusBusTrackerTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content
    )
}
