package es.codeoverdose.gym.ui

import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// Crono: quiet forest surfaces and one accent reserved for action/state.
// Both schemes preserve intentional app-selected dark/light preferences.
internal val CronoDark = darkColorScheme(
    primary=Color(0xFFC3F58A), onPrimary=Color(0xFF14210D),
    primaryContainer=Color(0xFF314D26), onPrimaryContainer=Color(0xFFD9F8C1),
    secondary=Color(0xFFB5C6AE), onSecondary=Color(0xFF182B1C),
    secondaryContainer=Color(0xFF26392A), onSecondaryContainer=Color(0xFFD8E8D2),
    tertiary=Color(0xFFADC8B2), onTertiary=Color(0xFF102919),
    tertiaryContainer=Color(0xFF263D2D), onTertiaryContainer=Color(0xFFD0EBD4),
    background=Color(0xFF0B100E), onBackground=Color(0xFFF0F3EC),
    surface=Color(0xFF141C17), onSurface=Color(0xFFF0F3EC),
    surfaceVariant=Color(0xFF202C24), onSurfaceVariant=Color(0xFFB5C1B6),
    outline=Color(0xFF849386), outlineVariant=Color(0xFF3B4B40),
    inverseSurface=Color(0xFFE6EDE4), inverseOnSurface=Color(0xFF18211B),
    inversePrimary=Color(0xFF345D27), surfaceTint=Color(0xFFC3F58A),
    surfaceContainerLowest=Color(0xFF080C0A), surfaceContainerLow=Color(0xFF111914),
    surfaceContainer=Color(0xFF18211B), surfaceContainerHigh=Color(0xFF202B23),
    surfaceContainerHighest=Color(0xFF28362C), surfaceDim=Color(0xFF0B100E),
    surfaceBright=Color(0xFF35463A),
)
internal val CronoLight = lightColorScheme(
    primary=Color(0xFF345D27), onPrimary=Color.White,
    primaryContainer=Color(0xFFDDEFCF), onPrimaryContainer=Color(0xFF13250E),
    secondary=Color(0xFF4E6550), onSecondary=Color.White,
    secondaryContainer=Color(0xFFDCE9DA), onSecondaryContainer=Color(0xFF1A301E),
    tertiary=Color(0xFF466951), onTertiary=Color.White,
    tertiaryContainer=Color(0xFFD2E8D7), onTertiaryContainer=Color(0xFF163322),
    background=Color(0xFFF4F6EE), onBackground=Color(0xFF15221A),
    surface=Color(0xFFFAFCF6), onSurface=Color(0xFF15221A),
    surfaceVariant=Color(0xFFE5ECE0), onSurfaceVariant=Color(0xFF4B5D50),
    outline=Color(0xFF5D7160), outlineVariant=Color(0xFFB7C6B7),
    inverseSurface=Color(0xFF223229), inverseOnSurface=Color(0xFFEDF4E9),
    inversePrimary=Color(0xFFC3F58A), surfaceTint=Color(0xFF345D27),
    surfaceContainerLowest=Color.White, surfaceContainerLow=Color(0xFFEFF3EB),
    surfaceContainer=Color(0xFFE8EEE5), surfaceContainerHigh=Color(0xFFE1E9DE),
    surfaceContainerHighest=Color(0xFFD9E3D8), surfaceDim=Color(0xFFD7E1D4),
    surfaceBright=Color(0xFFFAFCF6),
)

// Platform font: no downloadable dependency or simulated digit asset.
@Composable internal fun cronoDigits(size:Int):TextStyle = MaterialTheme.typography.bodyLarge.copy(
    fontFamily=FontFamily.Monospace,fontSize=size.sp,lineHeight=(size+8).sp,fontWeight=FontWeight.Medium)

// Presentation only; the persisted RestTimer remains the sole time authority.
internal fun cronoRestFraction(remainingMs:Long,durationSeconds:Long):Float =
    if(durationSeconds<=0L)0f else (remainingMs.toDouble()/(durationSeconds.toDouble()*1000.0)).coerceIn(0.0,1.0).toFloat()
