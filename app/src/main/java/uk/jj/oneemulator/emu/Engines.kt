package uk.jj.oneemulator.emu

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import androidx.annotation.StringRes
import uk.jj.oneemulator.R
import uk.jj.oneemulator.core.Fit
import uk.jj.oneemulator.core.PlayPrefs
import uk.jj.oneemulator.core.Spot
import uk.jj.oneemulator.core.Store
import uk.jj.oneemulator.core.Tilt
import uk.jj.oneemulator.library.BiosFiles
import uk.jj.oneemulator.library.Game
import uk.jj.oneemulator.library.GameSystem
import uk.jj.oneemulator.library.Look
import java.io.File
import java.util.Locale
import java.util.zip.ZipInputStream

/** How each system's engine is set up: its library, its options, how sharp it draws, and what extras suit it. */
object Engines {
    fun library(c: Context, sys: GameSystem) = File(c.applicationInfo.nativeLibraryDir, "libcore_${sys.engine}.so").absolutePath

    /** Drawn by the phone's graphics chip, so how sharply they draw can be chosen. (The PlayStation's engine doubles its picture itself.) */
    val threeD = setOf("n64", "psp", "dc", "ps1")
    /** Machines whose picture Android can throw away while the app is in the background. */
    fun usesGpu(sys: GameSystem) = sys.id in setOf("n64", "psp", "dc")

    fun canRewind(sys: GameSystem) = sys.rewind
    /** Quick machines that can run a frame twice without the phone noticing. */
    fun canQuick(sys: GameSystem) = sys.id in setOf("nes", "snes", "gb", "gbc", "gba", "sg", "sms", "gg", "md", "s32x", "pce", "ngp", "ws", "a26", "a78", "lynx")
    /** Memory for rewinding: more for machines with more to remember. */
    fun rewindMb(sys: GameSystem) = when (sys.id) { "ps1" -> 192; "arcade", "mcd", "s32x" -> 96; else -> 64 }
    /** Games that need L2 and R2 themselves; elsewhere a controller's triggers rewind and fast-forward. */
    fun triggersFree(sys: GameSystem) = sys.id !in setOf("ps1", "n64", "psp", "dc")

    // ------------------------------------------------------------------ picture
    private fun key(g: Game) = "g:" + g.id
    fun look(sys: GameSystem, g: Game?, p: PlayPrefs = Store.play.value): Look =
        (g?.let { p.looks[key(it)] } ?: p.looks[sys.id])?.let { n -> Look.entries.firstOrNull { it.name == n } } ?: sys.look
    fun fit(sys: GameSystem, g: Game?, p: PlayPrefs = Store.play.value): Fit =
        (g?.let { p.fits[key(it)] } ?: p.fits[sys.id])?.let { n -> Fit.entries.firstOrNull { it.name == n } } ?: Fit.FIT

    /** The four steps of sharpness a 3D system offers, lowest first, as its engine names them. */
    fun steps(sys: GameSystem): List<String> = when (sys.id) {
        "n64" -> listOf("640x480", "960x720", "1280x960", "1440x1080")
        "psp" -> listOf("480x272", "960x544", "1440x816", "1920x1088")
        "dc" -> listOf("640x480", "960x720", "1280x960", "1440x1080")
        "ps1" -> listOf("disabled", "disabled", "enabled", "enabled")
        else -> emptyList()
    }
    /** What this phone starts at when the app decides: 1 for a modest phone, 2 for most, 3 for a fast one. */
    fun startStep(c: Context): Int {
        val am = c.getSystemService(ActivityManager::class.java)
        val gb = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }.totalMem / 1e9
        val quick = (0 until Runtime.getRuntime().availableProcessors()).maxOfOrNull { n -> runCatching { File("/sys/devices/system/cpu/cpu$n/cpufreq/cpuinfo_max_freq").readText().trim().toInt() }.getOrDefault(0) } ?: 0
        val perf = if (Build.VERSION.SDK_INT >= 31) Build.VERSION.MEDIA_PERFORMANCE_CLASS else 0
        return when { perf >= 33 || (gb > 7.2 && quick >= 2_800_000) -> 3; gb < 4.2 || quick in 1..2_000_000 -> 1; else -> 2 }
    }
    /** The step in use: the player's, or what the app has settled on, or where this phone starts. */
    fun step(c: Context, sys: GameSystem, p: PlayPrefs = Store.play.value): Int = (p.quality[sys.id] ?: 0).takeIf { it in 1..4 } ?: p.learned[sys.id] ?: startStep(c)
    fun auto(sys: GameSystem, p: PlayPrefs = Store.play.value) = (p.quality[sys.id] ?: 0) == 0
    /** The option that changes sharpness, and whether the engine takes it while a game is running. */
    fun sharpness(sys: GameSystem, step: Int): Pair<String, String>? {
        val v = steps(sys).getOrNull(step - 1) ?: return null
        return when (sys.id) { "n64" -> "mupen64plus-43screensize" to v; "psp" -> "ppsspp_internal_resolution" to v; "dc" -> "reicast_internal_resolution" to v; "ps1" -> "pcsx_rearmed_neon_enhancement_enable" to v; else -> null }
    }
    fun sharpensLive(sys: GameSystem) = sys.id != "n64"

    // ------------------------------------------------------------------ the touch pad
    fun hasStick(sys: GameSystem) = Pads.of(sys).upright.any { it.kind == Kind.STICK }
    /** Where moved buttons are kept: for a system or one game, upright or sideways. */
    fun spotKey(sys: GameSystem, g: Game, own: Boolean, upright: Boolean) = (if (own) key(g) else sys.id) + if (upright) "/u" else "/s"
    fun ownSpots(sys: GameSystem, g: Game, upright: Boolean, p: PlayPrefs = Store.play.value) = spotKey(sys, g, true, upright) in p.spots
    fun spots(sys: GameSystem, g: Game, upright: Boolean, p: PlayPrefs = Store.play.value): Map<String, Spot> = p.spots[spotKey(sys, g, true, upright)] ?: p.spots[spotKey(sys, g, false, upright)] ?: emptyMap()
    /** How solid the pad is here: this game's choice, this system's, or everyone's. */
    fun fade(sys: GameSystem, g: Game, p: PlayPrefs = Store.play.value): Int = p.fades[key(g)] ?: p.fades[sys.id] ?: p.padAlpha
    fun setFade(sys: GameSystem, g: Game, v: Int, p: PlayPrefs): PlayPrefs = when { key(g) in p.fades -> p.copy(fades = p.fades + (key(g) to v)); sys.id in p.fades -> p.copy(fades = p.fades + (sys.id to v)); else -> p.copy(padAlpha = v) }
    fun tilt(g: Game, p: PlayPrefs = Store.play.value): Tilt = p.tilt[key(g)] ?: Tilt.OFF
    fun setTilt(g: Game, t: Tilt, p: PlayPrefs): PlayPrefs = p.copy(tilt = if (t == Tilt.OFF) p.tilt - key(g) else p.tilt + (key(g) to t))

    // ------------------------------------------------------------------ a machine's own choices
    /** Something about the machine itself worth choosing: which socket the joystick is in, which model it is. */
    data class Choice(val option: String, @param:StringRes val name: Int, val values: List<Pair<String, Int>>, val restart: Boolean = false, @param:StringRes val note: Int = 0)
    fun choices(sys: GameSystem): List<Choice> = when (sys.id) {
        "gb" -> listOf(Choice("mgba_gb_colors", R.string.ch_colours, listOf("Grayscale" to R.string.col_grey, "DMG Green" to R.string.col_green, "GB Pocket" to R.string.col_pocket, "GB Light" to R.string.col_light)))
        "c64" -> listOf(Choice("vice_joyport", R.string.ch_port, listOf("2" to R.string.port_2, "1" to R.string.port_1), note = R.string.ch_port_note))
        "zx" -> listOf(Choice("fuse_machine", R.string.ch_model, listOf("Spectrum 128K" to R.string.zx_128, "Spectrum 48K" to R.string.zx_48, "Spectrum +3" to R.string.zx_3), restart = true),
            Choice(ZX_STICK, R.string.ch_stick, listOf("kempston" to R.string.stick_kempston, "sinclair 1" to R.string.stick_sinclair, "cursor" to R.string.stick_cursor), restart = true))
        "amiga" -> listOf(Choice("puae_model", R.string.ch_model, listOf("auto" to R.string.auto, "A500" to R.string.am_500, "A600" to R.string.am_600, "A1200" to R.string.am_1200), restart = true))
        "n64" -> listOf(Choice("mupen64plus-pak1", R.string.ch_pak, listOf("memory" to R.string.pak_memory, "rumble" to R.string.pak_rumble), note = R.string.ch_pak_note))
        "ws" -> listOf(Choice("wswan_rotate_display", R.string.ch_hold, listOf("landscape" to R.string.hold_flat, "portrait" to R.string.hold_up)))
        "ps1" -> listOf(Choice(PS_PAD, R.string.ch_pad, listOf("dualshock" to R.string.pad_dualshock, "standard" to R.string.pad_digital), restart = true, note = R.string.ch_pad_note))
        else -> emptyList()
    }
    /** Two choices that are the controller plugged in rather than an engine option. */
    const val ZX_STICK = "zx-stick"
    const val PS_PAD = "ps-pad"
    fun chosen(sys: GameSystem, c: Choice, p: PlayPrefs = Store.play.value): String = p.choices["${sys.id}/${c.option}"]?.takeIf { v -> c.values.any { it.first == v } } ?: c.values.first().first

    // ------------------------------------------------------------------ options
    /** Every option the app sets, exactly as the engines name them (a test checks each against the engines' own lists). */
    fun options(sys: GameSystem, step: Int, multitap: Boolean = false, p: PlayPrefs = Store.play.value, light: Boolean = false, cheats: Boolean = false): Map<String, String> {
        val lang = Locale.getDefault().language
        val base: Map<String, String> = when (sys.id) {
            "nes" -> mapOf("fceumm_sndquality" to "High", "fceumm_aspect" to "8:7 PAR", "fceumm_up_down_allowed" to "disabled")
            "snes" -> mapOf("snes9x_overclock_superfx" to "100%", "snes9x_up_down_allowed" to "disabled")
            "gb", "gbc", "gba" -> mapOf("mgba_skip_bios" to "ON", "mgba_sgb_borders" to "OFF", "mgba_idle_optimization" to "Remove Known",
                // Games with a sunlight sensor use the phone's own, when it has one.
                "mgba_solar_sensor_level" to (if (light) "sensor" else "0"))
            "sg", "sms", "gg", "md", "mcd" -> mapOf("genesis_plus_gx_system_bram" to "per game", "genesis_plus_gx_cart_bram" to "per game", "genesis_plus_gx_add_on" to "auto", "genesis_plus_gx_system_hw" to "auto",
                "genesis_plus_gx_gun_input" to "touchscreen", "genesis_plus_gx_cd_precache" to "disabled")
            "s32x" -> mapOf("picodrive_input1" to "6 button pad", "picodrive_input2" to "6 button pad", "picodrive_renderer" to "accurate")
            "n64" -> mapOf("mupen64plus-rdp-plugin" to "gliden64", "mupen64plus-rsp-plugin" to "hle", "mupen64plus-cpucore" to "dynamic_recompiler", "mupen64plus-aspect" to "4:3", "mupen64plus-ThreadedRenderer" to "False",
                "mupen64plus-pak2" to "memory", "mupen64plus-pak3" to "memory", "mupen64plus-pak4" to "memory", "mupen64plus-EnableFBEmulation" to "True", "mupen64plus-BilinearMode" to "standard")
            "psp" -> mapOf("ppsspp_cpu_core" to "JIT", "ppsspp_fast_memory" to "enabled", "ppsspp_frameskip" to "disabled", "ppsspp_auto_frameskip" to "disabled", "ppsspp_inflight_frames" to "Up to 1",
                "ppsspp_button_preference" to "Cross", "ppsspp_enable_wlan" to "disabled", "ppsspp_enable_upnp" to "disabled", "ppsspp_texture_anisotropic_filtering" to (if (step >= 3) "8x" else "4x"),
                "ppsspp_language" to when (lang) { "fr" -> "French"; "de" -> "German"; "es" -> "Spanish"; "it" -> "Italian"; "pt" -> "Portuguese"; "ru" -> "Russian"; "zh" -> "Chinese Simplified"; "ja" -> "Japanese"; else -> "English" })
            "dc" -> mapOf("reicast_hle_bios" to (if (BiosFiles.present(sys.bios.first())) "disabled" else "enabled"), "reicast_per_content_vmus" to "All VMUs", "reicast_cable_type" to "TV (RGB)", "reicast_broadcast" to "Default",
                "reicast_threaded_rendering" to "enabled", "reicast_dcnet" to "disabled", "reicast_upnp" to "disabled", "reicast_emulate_bba" to "disabled",
                "reicast_language" to when (lang) { "fr" -> "French"; "de" -> "German"; "es" -> "Spanish"; "it" -> "Italian"; "ja" -> "Japanese"; else -> "English" })
            "ps1" -> mapOf("pcsx_rearmed_drc" to "enabled", "pcsx_rearmed_bios" to "auto", "pcsx_rearmed_region" to "auto", "pcsx_rearmed_memcard1" to "libretro", "pcsx_rearmed_memcard2" to "none",
                "pcsx_rearmed_multitap" to (if (multitap) "port 1" else "disabled"), "pcsx_rearmed_show_bios_bootlogo" to "disabled", "pcsx_rearmed_frameskip_type" to "disabled", "pcsx_rearmed_display_info" to "disabled",
                "pcsx_rearmed_spu_interpolation" to "gaussian", "pcsx_rearmed_vibration" to "enabled")
            "nds" -> mapOf("melonds_sysfile_mode" to (if (sys.bios.all { BiosFiles.present(it) }) "native" else "builtin"), "melonds_boot_mode" to "direct", "melonds_console_mode" to "ds",
                // The engine draws both screens one above the other; the app sets them out on the phone itself.
                "melonds_number_of_screen_layouts" to "1", "melonds_screen_layout1" to "top-bottom", "melonds_screen_gap" to "0", "melonds_touch_mode" to "touch", "melonds_show_cursor" to "disabled",
                "melonds_threaded_renderer" to "enabled", "melonds_jit_enable" to "enabled", "melonds_network_mode" to "disabled", "melonds_mic_input" to "silence", "melonds_dsi_sdcard" to "disabled", "melonds_show_bios_warnings" to "disabled",
                "melonds_show_current_layout" to "disabled", "melonds_show_mic_state" to "disabled", "melonds_show_camera_state" to "disabled", "melonds_show_lid_state" to "disabled", "melonds_show_sensor_reading" to "disabled", "melonds_show_unsupported_features" to "disabled")
            "pce" -> mapOf("pce_fast_cdbios" to "System Card 3", "pce_fast_cdspeed" to "1")
            "ngp" -> mapOf("ngp_language" to "english")
            "ws" -> mapOf("wswan_gfx_colors" to "24bit", "wswan_language" to "english", "wswan_rotate_keymap" to "auto")
            "arcade" -> mapOf("fbneo-samplerate" to "48000", "fbneo-allow-patched-romsets" to "enabled", "fbneo-vertical-mode" to "disabled")
            "a26" -> mapOf("stella2014_color_depth" to "24bit")
            "a78" -> mapOf("prosystem_color_depth" to "24bit")
            "lynx" -> mapOf("handy_rot" to "Auto")
            "c64" -> mapOf("vice_gfx_colors" to "24bit", "vice_autostart" to "enabled", "vice_autoloadwarp" to "enabled", "vice_crop" to "auto", "vice_drive_sound_emulation" to "disabled", "vice_vkbd_theme" to "dark",
                "vice_statusbar_startup" to "disabled", "vice_statusbar_messages" to "disabled", "vice_read_vicerc" to "disabled")
            "amiga" -> mapOf("puae_kickstart" to "auto", "puae_video_standard" to "PAL auto", "puae_cpu_compatibility" to "normal", "puae_gfx_colors" to "24bit", "puae_floppy_speed" to "100", "puae_floppy_sound" to "100",
                "puae_autoloadfastforward" to "enabled", "puae_crop" to "auto", "puae_vkbd_theme" to "dark", "puae_statusbar_startup" to "disabled", "puae_statusbar_messages" to "disabled")
            "zx" -> mapOf("fuse_size_border" to "small", "fuse_auto_load" to "enabled", "fuse_fast_load" to "enabled", "fuse_load_sound" to "disabled")
            else -> emptyMap()
        }
        val own = choices(sys).filter { it.option != ZX_STICK && it.option != PS_PAD }.associate { it.option to chosen(sys, it, p) }
        return base + own + listOfNotNull(sharpness(sys, step), if (cheats) cheatSwitch(sys) else null)
    }

    /** The option an engine wants on before it'll listen to cheats. */
    fun cheatSwitch(sys: GameSystem): Pair<String, String>? = if (sys.id == "psp") "ppsspp_cheats" to "enabled" else null
    /** Whether this phone should keep the last half minute of this machine's games: always for the older ones, and for the 3D ones when it has power to spare. */
    fun films(c: Context, sys: GameSystem) = sys.id !in threeD || startStep(c) >= 2

    /** The controller in each socket, by part of the engine's name for it. */
    fun devices(sys: GameSystem, g: Game, multitap: Boolean, read: (Long, Int) -> ByteArray?): List<String> = when (sys.id) {
        "zx" -> choices(sys).first { it.option == ZX_STICK }.let { c -> chosen(sys, c).let { if (it == "sinclair 1") listOf(it, "sinclair 2") else listOf(it, "sinclair 1") } }
        "ps1" -> choices(sys).first { it.option == PS_PAD }.let { c -> List(4) { chosen(sys, c) } }
        else -> Players.devices(sys, g, multitap, read)
    }

    /** Seldom changes, so it's only unpacked when it does. */
    private const val PSP_DATA = "1.20.4"
    fun pspReady() = File(BiosFiles.systemDir(), "PPSSPP/.version").let { it.exists() && it.readText() == PSP_DATA }

    /** The folder engines look in for firmware and their own data (PSP fonts and tables are unpacked on first use). */
    fun prepare(c: Context, sys: GameSystem): File {
        val dir = BiosFiles.systemDir()
        if (sys.id == "psp" && !pspReady()) {
            val target = File(dir, "PPSSPP").apply { mkdirs() }
            ZipInputStream(c.assets.open("engines/ppsspp.dat")).use { z ->
                while (true) {
                    val e = z.nextEntry ?: break; val f = File(target, e.name)
                    if (!f.canonicalPath.startsWith(target.canonicalPath)) continue
                    if (e.isDirectory) { f.mkdirs(); continue }
                    f.parentFile?.mkdirs(); f.outputStream().use { z.copyTo(it) }
                }
            }
            File(target, ".version").writeText(PSP_DATA)
        }
        return dir
    }

    /** A game that can't start without firmware the phone hasn't got: the file it needs, or null. */
    fun missingFirmware(g: Game): uk.jj.oneemulator.library.Bios? {
        val sys = g.gameSystem ?: return null; val ext = g.fileName.substringAfterLast('.', "").lowercase()
        fun need(file: String) = sys.bios.firstOrNull { it.file == file }?.takeIf { !BiosFiles.present(it) }
        return when {
            sys.id == "nes" && ext == "fds" -> need("disksys.rom")
            sys.id == "n64" && ext == "ndd" -> need("IPL.n64")
            sys.id == "mcd" && sys.bios.none { BiosFiles.present(it) } -> sys.bios.first()
            sys.id == "pce" && ext in setOf("cue", "chd", "m3u") -> need("syscard3.pce")
            else -> null
        }
    }
}
