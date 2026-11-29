package fr.juno2.kiadiag.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import fr.juno2.kiadiag.obd.Vehicle

/** Palette « tableau de bord » : bleu nuit profond, contrastes nets, lisible en voiture. */
private val Night = Color(0xFF05141F)
private val NightSurface = Color(0xFF0C2131)
private val NightSurfaceHigh = Color(0xFF14304A)
private val Polar = Color(0xFFF3F5F7)
private val Mist = Color(0xFF9FB1C1)

val StatusOk = Color(0xFF2FBF71)
val StatusWarn = Color(0xFFF2A93B)
val StatusAlert = Color(0xFFE5484D)

/** Couleur d'accent selon le véhicule choisi. */
fun accentFor(v: Vehicle): Color = when (v) {
    Vehicle.KIA_XCEED -> Color(0xFF3DB8F5)          // bleu clair sur fond nuit
    Vehicle.TOYOTA_YARIS_CROSS -> Color(0xFFEB0A1E) // rouge
    Vehicle.GENERIC -> Color(0xFF7C8CF8)
}

@Composable
fun DiagTheme(vehicle: Vehicle = Vehicle.KIA_XCEED, content: @Composable () -> Unit) {
    val accent = accentFor(vehicle)
    val scheme = if (isSystemInDarkTheme()) {
        darkColorScheme(
            primary = accent,
            onPrimary = Night,
            secondary = Mist,
            background = Night,
            onBackground = Polar,
            surface = Night,
            onSurface = Polar,
            surfaceVariant = NightSurface,
            onSurfaceVariant = Mist,
            surfaceContainer = NightSurface,
            surfaceContainerHigh = NightSurfaceHigh,
            surfaceContainerHighest = NightSurfaceHigh,
            surfaceContainerLow = NightSurface,
            secondaryContainer = NightSurfaceHigh,
            onSecondaryContainer = Polar,
            primaryContainer = NightSurfaceHigh,
            onPrimaryContainer = Polar,
            errorContainer = Color(0xFF4A1518),
            onErrorContainer = Color(0xFFFFDADB),
            error = StatusAlert,
            outline = Color(0xFF2A4560),
            outlineVariant = Color(0xFF1C3549),
        )
    } else {
        lightColorScheme(
            primary = if (vehicle == Vehicle.TOYOTA_YARIS_CROSS) accent else Night,
            onPrimary = Polar,
            secondary = Color(0xFF4B5D6E),
            background = Color(0xFFF4F6F8),
            surface = Color(0xFFF4F6F8),
            surfaceVariant = Color.White,
            surfaceContainer = Color.White,
            surfaceContainerHigh = Color(0xFFE9EEF3),
            surfaceContainerHighest = Color(0xFFE2E8EE),
            surfaceContainerLow = Color.White,
            secondaryContainer = Color(0xFFE3EAF1),
            onSecondaryContainer = Night,
            error = StatusAlert,
        )
    }
    val base = Typography()
    val type = base.copy(
        titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold),
        titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    )
    MaterialTheme(colorScheme = scheme, typography = type, content = content)
}
