package com.local.musique.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

enum class ThemeMode(val label: String) {
    SYSTEM("Système"), LIGHT("Clair"), DARK("Sombre"), AMOLED("AMOLED (noir pur)")
}

enum class Accent(val label: String, val color: Color?) {
    DEFAULT("Par défaut", null),
    DYNAMIC("Android (Material You)", null),
    VIOLET("Violet", Color(0xFF9A82DB)),
    BLUE("Bleu", Color(0xFF4A90E2)),
    GREEN("Vert", Color(0xFF3DBE7A)),
    RED("Rouge", Color(0xFFE5534B)),
    ORANGE("Orange", Color(0xFFF0902E))
}

enum class PlayerStyle(val label: String){
    SOLID("Uni (couleur de thème)"),
    BLUR("Pochette flouttée"),
    GLASS("Verre (flou + panneaux translucides")
}

/** Réglages mémorisés (SharedPreferences) et observables par Compose. */
class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var mode by mutableStateOf(
        runCatching { ThemeMode.valueOf(prefs.getString("mode", "") ?: "") }.getOrDefault(ThemeMode.SYSTEM)
    )
        private set
    var accent by mutableStateOf(
        runCatching { Accent.valueOf(prefs.getString("accent", "") ?: "") }.getOrDefault(Accent.DEFAULT)
    )
        private set
    var style by mutableStateOf(
        runCatching { PlayerStyle.valueOf(prefs.getString("style","") ?: "") }
            .getOrDefault(PlayerStyle.BLUR)
    )
        private set

    fun updateMode(m: ThemeMode) { mode = m; prefs.edit().putString("mode", m.name).apply() }
    fun updateAccent(a: Accent) { accent = a; prefs.edit().putString("accent", a.name).apply() }
    fun updateStyle(s: PlayerStyle){ style = s; prefs.edit().putString("style", s.name).apply() }
}

@Composable
fun isDarkTheme(mode: ThemeMode): Boolean = when (mode) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    else -> true
}

/** Construit les couleurs de l'appli d'après le thème et l'accent choisis. */
@Composable
fun appColorScheme(mode: ThemeMode, accent: Accent): ColorScheme {
    val ctx = LocalContext.current
    val dark = isDarkTheme(mode)
    val c = accent.color
    val base = when {
        accent == Accent.DYNAMIC ->
            if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        c != null ->
            if (dark) darkColorScheme(primary = c, secondary = c, tertiary = c)
            else lightColorScheme(primary = c, secondary = c, tertiary = c)
        else -> if (dark) darkColorScheme() else lightColorScheme()
    }
    return if (mode == ThemeMode.AMOLED) {
        base.copy(
            background = Color.Black,
            surface = Color.Black,
            surfaceVariant = Color(0xFF1A1A1A),
            surfaceContainerLowest = Color.Black,
            surfaceContainerLow = Color(0xFF0A0A0A),
            surfaceContainer = Color(0xFF0E0E0E),
            surfaceContainerHigh = Color(0xFF161616),
            surfaceContainerHighest = Color(0xFF1E1E1E)
        )
    } else base
}

@Composable
private fun OptionRow(label: String, selected: Boolean, swatch: Color?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = null)
        Spacer(Modifier.width(12.dp))
        if (swatch != null) {
            Box(Modifier.size(20.dp).clip(CircleShape).background(swatch))
            Spacer(Modifier.width(10.dp))
        }
        Text(label)
    }
}

@Composable
fun SettingsScreen(settings: SettingsStore, onClose: () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onClose) { Text("Retour") }
            Text("Réglages", style = MaterialTheme.typography.titleMedium)
        }
        Text(
            "Thème", style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp)
        )
        ThemeMode.entries.forEach { m ->
            OptionRow(m.label, settings.mode == m, null) { settings.updateMode(m) }
        }
        Text(
            "Couleur d'accent", style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 16.dp, top = 24.dp, bottom = 4.dp)
        )
        Accent.entries.forEach { a ->
            OptionRow(a.label, settings.accent == a, a.color) { settings.updateAccent(a) }
        }
        Text(
            "Fond du lecteur", style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 16.dp, top = 24.dp, bottom = 4.dp)
        )
        PlayerStyle.entries.forEach { s ->
            OptionRow(s.label, settings.style == s, null) { settings.updateStyle(s) }
        }
        Spacer(Modifier.height(24.dp))
    }
}