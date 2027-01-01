package uk.jj.oneemulator.core

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/** One JSON file on the phone, kept in memory as a flow and written back (atomically) shortly after each change. */
class JsonStore<T>(private val file: File, private val serializer: KSerializer<T>, private val tidy: (T) -> T = { it }, default: () -> T) {
    private val _flow = MutableStateFlow(read() ?: default())
    val flow: StateFlow<T> = _flow
    val value: T get() = _flow.value

    init {
        @OptIn(FlowPreview::class)
        scope.launch { _flow.drop(1).debounce(400).collect { write(it) } }
    }

    fun update(f: (T) -> T) { synchronized(this) { _flow.value = f(_flow.value) } }
    fun set(v: T) { _flow.value = v }

    /** Reads the file again (after another process changed it). */
    fun reload() { read()?.let { _flow.value = it } }

    /** Writes now (used before the app may be killed). */
    fun flush() = write(_flow.value)

    /** The file, or its backup if the file is missing or unreadable (a write that was cut off). */
    private fun read(): T? = parse(file) ?: parse(File(file.path + ".bak"))
    private fun parse(f: File): T? = runCatching { if (f.exists()) tidy(json.decodeFromString(serializer, f.readText())) else null }.getOrNull()

    /** True when the last write reached the disk. */
    @Volatile var lastWriteOk = true; private set

    /**
     * Writes safely: the new document to a temporary file (synced), the current one kept as .bak, then swapped in.
     * Whatever fails, the file afterwards is either the old document or the complete new one, and the backup is
     * there for [read]. One writer at a time.
     */
    @Synchronized private fun write(v: T) {
        lastWriteOk = runCatching {
            file.parentFile?.mkdirs()
            val text = json.encodeToString(serializer, v)
            val tmp = File(file.path + ".tmp")
            java.io.FileOutputStream(tmp).use { o -> o.write(text.toByteArray()); o.fd.sync() }
            val bak = File(file.path + ".bak")
            if (file.exists()) {
                bak.delete()
                check(file.renameTo(bak)) { "couldn't keep the backup" }
            }
            if (!tmp.renameTo(file)) {
                // Put the previous document back; the new one is lost but nothing that was saved is.
                bak.renameTo(file); tmp.delete()
                error("couldn't replace ${file.name}")
            }
        }.onFailure { android.util.Log.w("JsonStore", "write ${file.name}: ${it.message}") }.isSuccess
    }

    companion object {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; coerceInputValues = true }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}

/** How the app looks: following the phone, or always one of the three. */
enum class ThemeMode { AUTO, BLACK, DARK, LIGHT }
/** The accent colours to choose from. ONE is the app's own blue and pink. */
enum class Accent { ONE, ARCADE, SUNSET, OCEAN, FOREST, MONO }
enum class RegionPref { EUROPE, USA, JAPAN, ALL }
/** What Play does with a game left half way: carry on, ask, or start from the beginning. */
enum class ResumeMode { AUTO, ASK, FRESH }
enum class SortBy { NAME, RECENT, ADDED, YEAR, PLAYED }

@Serializable
data class Settings(
    val theme: ThemeMode = ThemeMode.AUTO,
    val accent: Accent = Accent.ONE,
    val intro: Boolean = true,
    val introSound: Boolean = true,
    val menuSounds: Boolean = false,
    val haptics: Boolean = true,
    val lightMotion: Boolean = false,
    /** Lets the screen behind the menus take its colour from the game's cover. */
    val coverTint: Boolean = true,
    val coverDownload: Boolean = true,
    val region: RegionPref = homeRegion(),
    val sort: SortBy = SortBy.NAME,
    /** Covers across on an upright phone. */
    val columns: Int = 3,
    val resume: ResumeMode = ResumeMode.AUTO,
    /** Whether games for systems played by another Torus app are listed. */
    val partners: Boolean = true,
    val welcomed: Boolean = false,
)

/** The version of a game to show first, going by the phone's own country. */
private fun homeRegion(): RegionPref = when (android.content.res.Resources.getSystem().configuration.locales[0].country) {
    "US", "CA", "MX", "BR" -> RegionPref.USA
    "JP" -> RegionPref.JAPAN
    else -> RegionPref.EUROPE
}

/** What has been played and kept: favourites, history and time. */
@Serializable
data class Player(
    val favourites: List<String> = emptyList(),
    val recent: List<String> = emptyList(),
    val playSeconds: Map<String, Long> = emptyMap(),
    val lastPlayed: Map<String, Long> = emptyMap(),
) {
    /** Every reference to a game changed to its new identity. Two that become the same game are one from then on. */
    fun reId(ids: Map<String, String>): Player {
        fun n(id: String) = ids[id] ?: id
        return Player(
            favourites = favourites.map(::n).distinct(), recent = recent.map(::n).distinct(),
            playSeconds = playSeconds.entries.groupBy({ n(it.key) }, { it.value }).mapValues { it.value.sum() },
            lastPlayed = lastPlayed.entries.groupBy({ n(it.key) }, { it.value }).mapValues { it.value.max() },
        )
    }
    fun tidy(): Player = copy(favourites = favourites.distinct(), recent = recent.distinct())
}

/** The app's saved state. Library data lives in [uk.jj.oneemulator.library.Library]. */
object Store {
    lateinit var settings: JsonStore<Settings>; private set
    lateinit var player: JsonStore<Player>; private set
    lateinit var play: JsonStore<PlayPrefs>; private set
    lateinit var dir: File; private set
    private var ready = false

    fun init(c: Context) {
        if (ready) return
        dir = c.filesDir
        settings = JsonStore(File(dir, "settings.json"), Settings.serializer()) { Settings() }
        player = JsonStore(File(dir, "player.json"), Player.serializer(), { it.tidy() }) { Player() }
        play = JsonStore(File(dir, "play.json"), PlayPrefs.serializer()) { PlayPrefs() }
        ready = true
    }

    fun isFavourite(id: String) = id in player.value.favourites
    fun toggleFavourite(id: String) = player.update { p -> p.copy(favourites = if (id in p.favourites) p.favourites - id else listOf(id) + p.favourites) }

    fun markPlayed(id: String, seconds: Long, at: Long = System.currentTimeMillis()) = player.update { p ->
        p.copy(
            recent = (listOf(id) + p.recent.filter { it != id }).take(60),
            playSeconds = p.playSeconds + (id to ((p.playSeconds[id] ?: 0) + seconds)),
            lastPlayed = p.lastPlayed + (id to at),
        )
    }
    /** Takes a game out of Continue without touching its saves. */
    fun forgetRecent(id: String) = player.update { it.copy(recent = it.recent - id) }

    fun flushAll() { if (ready) { settings.flush(); player.flush(); play.flush() } }
}
