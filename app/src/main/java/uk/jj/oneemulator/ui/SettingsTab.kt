package uk.jj.oneemulator.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uk.jj.oneemulator.BuildConfig
import uk.jj.oneemulator.R
import uk.jj.oneemulator.TorusLinks
import uk.jj.oneemulator.core.Accent
import uk.jj.oneemulator.core.Lang
import uk.jj.oneemulator.core.RegionPref
import uk.jj.oneemulator.core.Settings
import uk.jj.oneemulator.core.Store
import uk.jj.oneemulator.core.ThemeMode
import uk.jj.oneemulator.library.Covers
import uk.jj.oneemulator.library.Library
import uk.jj.oneemulator.ui.theme.LocalSkin
import uk.jj.oneemulator.ui.theme.accentOf

private fun set(f: (Settings) -> Settings) = Store.settings.update(f)

@Composable
fun SettingsTab() {
    val s = LocalSkin.current; val c = LocalContext.current; val x by Store.settings.flow.collectAsState(); val scope = rememberCoroutineScope()
    val v by Covers.version.collectAsState()
    var size by remember { mutableLongStateOf(0L) }
    LaunchedEffect(v) { size = withContext(Dispatchers.IO) { Covers.bytes() } }
    val lang = remember { Lang.chosen(c) }; var langs by remember { mutableStateOf(false) }
    var region by remember { mutableStateOf(false) }; var clear by remember { mutableStateOf(false) }
    var update by remember { mutableStateOf<String?>(null) }; var newer by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.widthIn(max = 720.dp)) {
            Text(text(R.string.tab_settings), Modifier.padding(top = 12.dp).semantics { heading() }, color = s.text, style = MaterialTheme.typography.displaySmall)

            Section(text(R.string.set_together))
            val me by uk.jj.oneemulator.core.Accounts.store.flow.collectAsState()
            Card {
                Link(text(R.string.join), text(R.string.join_sub)) { Nav.open(Page.Join) }
                Line(); Link(text(R.string.trophies), if (me.on) text(R.string.account_in, me.user) else text(R.string.trophies_sub)) { Nav.open(Page.Trophies) }
            }

            Section(text(R.string.set_look))
            Card {
                Column(Modifier.padding(18.dp)) {
                    Text(text(R.string.set_theme), color = s.text, style = MaterialTheme.typography.titleMedium)
                    Row(Modifier.padding(top = 12.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(s.cardHi).padding(4.dp)) {
                        listOf(ThemeMode.AUTO to R.string.theme_auto, ThemeMode.BLACK to R.string.theme_black, ThemeMode.DARK to R.string.theme_dark, ThemeMode.LIGHT to R.string.theme_light).forEach { (m, n) ->
                            val on = x.theme == m; val bg by animateColorAsState(if (on) s.text else Color.Transparent, label = "seg")
                            Box(Modifier.weight(1f).heightIn(min = 44.dp).semantics { selected = on }.press(role = Role.RadioButton) { set { it.copy(theme = m) } }.clip(RoundedCornerShape(13.dp)).background(bg), Alignment.Center) { Text(text(n), color = if (on) s.bg else s.muted, style = MaterialTheme.typography.labelLarge, maxLines = 1) }
                        }
                    }
                    Text(text(R.string.set_accent), Modifier.padding(top = 20.dp), color = s.text, style = MaterialTheme.typography.titleMedium)
                    Row(Modifier.padding(top = 12.dp).fillMaxWidth(), Arrangement.SpaceBetween) {
                        val names = listOf(R.string.accent_one, R.string.accent_arcade, R.string.accent_sunset, R.string.accent_ocean, R.string.accent_forest, R.string.accent_mono)
                        Accent.entries.forEachIndexed { i, a ->
                            val (p, q) = accentOf(a, s.light); val on = x.accent == a; val name = text(names[i])
                            Box(Modifier.size(46.dp).semantics { selected = on; contentDescription = name }.press(role = Role.RadioButton) { set { it.copy(accent = a) } }.border(2.dp, if (on) s.text else Color.Transparent, CircleShape).padding(5.dp).clip(CircleShape).background(Brush.linearGradient(listOf(p, q))), Alignment.Center) { if (on) Icon(Icons.Rounded.Check, null, Modifier.size(20.dp), tint = if (p.bright() > 0.62f) Color(0xFF0A0C14) else Color.White) }
                        }
                    }
                }
                Line(); Link(text(R.string.set_language), lang?.let { Lang.name(it) } ?: text(R.string.language_phone)) { langs = true }
                Line(); Toggle(text(R.string.set_tint), text(R.string.set_tint_sub), x.coverTint) { b -> set { it.copy(coverTint = b) } }
                Line(); Toggle(text(R.string.set_calm), text(R.string.set_calm_sub), x.lightMotion) { b -> set { it.copy(lightMotion = b) } }
            }

            Section(text(R.string.set_feel))
            Card {
                Toggle(text(R.string.set_intro), null, x.intro) { b -> set { it.copy(intro = b) } }
                Line(); Toggle(text(R.string.set_intro_sound), text(R.string.set_intro_sound_sub), x.introSound) { b -> set { it.copy(introSound = b) } }
                Line(); Toggle(text(R.string.set_menu_sounds), null, x.menuSounds) { b -> set { it.copy(menuSounds = b) } }
                Line(); Toggle(text(R.string.set_haptics), null, x.haptics) { b -> set { it.copy(haptics = b) } }
            }

            PlaySettings()

            Section(text(R.string.set_safety))
            Card { Link(text(R.string.safety), text(R.string.safety_sub)) { Nav.open(Page.Safety) } }

            Section(text(R.string.set_library))
            Card {
                Link(text(R.string.add_games), text(R.string.set_add_sub)) { Nav.open(Page.Add) }
                Line(); Toggle(text(R.string.set_covers), text(R.string.set_covers_sub), x.coverDownload) { b -> set { it.copy(coverDownload = b) }; if (b) Covers.fetch(Library.titles(Library.data.value.games, x.region).map { it.main }) else Covers.stop() }
                Line(); Link(text(R.string.set_clear_covers), text(R.string.set_clear_covers_sub, android.text.format.Formatter.formatShortFileSize(c, size))) { clear = true }
                Line(); Link(text(R.string.set_region), text(regionName(x.region))) { region = true }
                Line(); Toggle(text(R.string.set_partners), text(R.string.set_partners_sub), x.partners) { b -> set { it.copy(partners = b) } }
            }

            Section(text(R.string.set_about))
            Card {
                Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                    OneMark(Modifier.size(44.dp)); Spacer(Modifier.width(12.dp))
                    Column { Text(text(R.string.app_name), color = s.text, style = MaterialTheme.typography.titleLarge); Text(text(R.string.version, BuildConfig.VERSION_NAME), color = s.muted, style = MaterialTheme.typography.bodyMedium); Text(text(R.string.developed_by), color = s.muted, style = MaterialTheme.typography.bodyMedium) }
                }
                Line(); Link(update ?: text(R.string.check_update), if (newer) text(R.string.update_get) else null) {
                    if (newer) { Play.web(c, TorusLinks.PAGE); return@Link }
                    update = c.getString(R.string.checking)
                    scope.launch {
                        val n = withContext(Dispatchers.IO) { TorusLinks.newest() }
                        newer = n != null && n.second > BuildConfig.VERSION_CODE
                        update = when { n == null -> c.getString(R.string.update_failed); newer -> c.getString(R.string.update_new, n.first); else -> c.getString(R.string.update_none) }
                    }
                }
                Line(); Link(text(R.string.more_apps), "torusapps.com") { Play.web(c, TorusLinks.HOME) }
                Line(); Link(text(R.string.website), "torusapps.com/oneemulator") { Play.web(c, TorusLinks.PAGE) }
                Line(); Link(text(R.string.privacy), text(R.string.privacy_sub)) { Play.web(c, TorusLinks.PRIVACY) }
                Line(); Link(text(R.string.contact), TorusLinks.EMAIL) { runCatching { c.startActivity(android.content.Intent(android.content.Intent.ACTION_SENDTO, android.net.Uri.parse("mailto:${TorusLinks.EMAIL}?subject=One%20Emulator%20${BuildConfig.VERSION_NAME}"))) } }
                Line(); Link(text(R.string.licences), text(R.string.licences_sub)) { Nav.open(Page.Licences) }
            }
            Text(text(R.string.trademarks), Modifier.padding(top = 18.dp), color = s.faint, style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(LocalFoot.current + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 28.dp))
        }
    }
    if (langs) Sheet({ langs = false }) { hide ->
        Text(text(R.string.set_language), Modifier.padding(start = 24.dp, bottom = 8.dp), color = s.text, style = MaterialTheme.typography.headlineSmall)
        Column(Modifier.verticalScroll(rememberScrollState())) {
            (listOf<String?>(null) + Lang.all.map { it.first }).forEach { t -> val on = t == lang
                SheetRow(if (on) Icons.Rounded.Check else Icons.AutoMirrored.Rounded.KeyboardArrowRight, if (t == null) text(R.string.language_phone) else Lang.name(t), tint = if (on) s.a1 else null) { hide { Store.flushAll(); c.activity()?.let { Lang.choose(it, t) } } } }
        }
    }
    if (region) Sheet({ region = false }) { hide ->
        Text(text(R.string.set_region), Modifier.padding(start = 24.dp, bottom = 8.dp), color = s.text, style = MaterialTheme.typography.headlineSmall)
        RegionPref.entries.forEach { r -> SheetRow(if (x.region == r) Icons.Rounded.Check else Icons.AutoMirrored.Rounded.KeyboardArrowRight, text(regionName(r)), tint = if (x.region == r) s.a1 else null) { set { it.copy(region = r) }; hide {} } }
    }
    if (clear) Ask(text(R.string.set_clear_covers), text(R.string.clear_covers_body), text(R.string.clear), onNo = { clear = false }) { clear = false; Covers.clear() }
}

private fun regionName(r: RegionPref) = when (r) { RegionPref.EUROPE -> R.string.region_europe; RegionPref.USA -> R.string.region_usa; RegionPref.JAPAN -> R.string.region_japan; RegionPref.ALL -> R.string.region_all }

@Composable internal fun Section(t: String) = Text(t, Modifier.padding(top = 26.dp, bottom = 10.dp, start = 4.dp).semantics { heading() }, color = LocalSkin.current.muted, style = MaterialTheme.typography.titleMedium)

@Composable
internal fun Toggle(title: String, sub: String?, on: Boolean, change: (Boolean) -> Unit) {
    val s = LocalSkin.current
    Row(Modifier.fillMaxWidth().press(role = Role.Switch, scale = 0.99f) { change(!on) }.heightIn(min = 60.dp).padding(horizontal = 18.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Text(title, color = s.text, style = MaterialTheme.typography.titleMedium); if (sub != null) Text(sub, color = s.muted, style = MaterialTheme.typography.bodyMedium) }
        Spacer(Modifier.width(14.dp))
        Switch(on, null, colors = SwitchDefaults.colors(checkedTrackColor = s.a1, checkedThumbColor = s.onAccent, checkedBorderColor = s.a1, uncheckedTrackColor = s.cardHi, uncheckedThumbColor = s.muted, uncheckedBorderColor = s.faint))
    }
}

@Composable
internal fun Link(title: String, sub: String?, onClick: () -> Unit) {
    val s = LocalSkin.current
    Row(Modifier.fillMaxWidth().press(scale = 0.99f, onClick = onClick).heightIn(min = 60.dp).padding(horizontal = 18.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Text(title, color = s.text, style = MaterialTheme.typography.titleMedium); if (sub != null) Text(sub, color = s.muted, style = MaterialTheme.typography.bodyMedium) }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(22.dp), tint = s.faint)
    }
}

/** Whose work the app stands on. */
@Composable
fun LicencesPage() {
    val s = LocalSkin.current; val c = LocalContext.current
    val words = remember { runCatching { c.assets.open("licences.txt").bufferedReader().use { it.readText() } }.getOrDefault("") }
    Column(Modifier.fillMaxSize().background(s.bg).verticalScroll(rememberScrollState()).statusBarsPadding().padding(horizontal = 20.dp)) {
        BackButton(Modifier.padding(top = 8.dp))
        Text(text(R.string.licences), Modifier.padding(top = 14.dp, bottom = 12.dp).semantics { heading() }, color = s.text, style = MaterialTheme.typography.displaySmall)
        Text(words, color = s.muted, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 32.dp))
    }
}

/** The screen this is part of. */
private fun android.content.Context.activity(): android.app.Activity? { var x: android.content.Context? = this; while (x is android.content.ContextWrapper) { if (x is android.app.Activity) return x; x = x.baseContext }; return null }
