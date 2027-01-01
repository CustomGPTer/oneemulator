package uk.jj.oneemulator.library

import androidx.annotation.StringRes
import androidx.compose.ui.graphics.Color
import uk.jj.oneemulator.R

/** How a system's games physically came. */
enum class Media { CARTRIDGE, DISC, HANDHELD, COMPUTER, ARCADE }

/** Which of the app's own line drawings stands for a system (res/raw/shapes.json). */
enum class Shape { POCKET, WIDE, FOLD, SLIM, CART, DISC, PAD, BAR, KEYS, ARCADE, STICK, LOADER, ROUND, PORTS, CARD, WEDGE, DISH, TWIN, CLICK, SLAB, TALL, DECK }

/** A firmware file a system can use. [md5] lists the known good dumps. */
data class Bios(val file: String, val label: String, val md5: Set<String>, val required: Boolean, val size: Long = 0, val folder: String = "") {
    /** Where the engine looks for it, inside the system folder. */
    val path: String get() = if (folder.isEmpty()) file else "$folder/$file"
}

/** How the picture is shown. By default TV consoles get a television's lines and handhelds their screen's grid. */
enum class Look(val code: Int) { SHARP(0), CRT(2), LCD(3), ROUND(4), SMOOTH(1) }

/** A separate Torus app that plays a system too heavy to build in. Its games are listed here and open there. */
data class Partner(val pkg: String, val app: String, val slug: String)

/**
 * One games machine. Everything the app needs to know about it lives here: the files it plays, which engine runs it, its
 * colours, and where its game catalogue and cover pictures are found.
 */
data class GameSystem(
    val id: String,
    val name: String,
    val short: String,
    val maker: String,
    val year: Int,
    val media: Media,
    val shape: Shape,
    val extensions: Set<String>,
    val engine: String,
    val engineName: String,
    /** The names of its lists in the free libretro picture library, in the order of the catalogue's last column. */
    val catalogues: List<String>,
    val c1: Color,
    val c2: Color,
    val c3: Color,
    val maxPlayers: Int,
    val look: Look,
    val bios: List<Bios> = emptyList(),
    val aspect: Float = 4f / 3f,
    @param:StringRes val blurb: Int,
    val handheld: Boolean = false,
    val rewind: Boolean = true,
    /** Folder names people commonly keep its games in, for files that don't say which system they're for. */
    val folders: Set<String> = emptySet(),
    val partner: Partner? = null,
)

object Systems {
    val NES = GameSystem("nes", "NES", "NES", "Nintendo", 1983, Media.CARTRIDGE, Shape.LOADER, setOf("nes", "fds", "unf", "unif"),
        "fceumm", "FCEUmm", listOf("Nintendo - Nintendo Entertainment System", "Nintendo - Family Computer Disk System"),
        Color(0xFFE4343C), Color(0xFFB4BAC8), Color(0xFF2B2E36), 4, Look.CRT,
        // Famicom Disk System games (.fds) need the disk system's own firmware.
        bios = listOf(Bios("disksys.rom", "Famicom Disk System", setOf("ca30b50f880eb660a320674ed365ef7a"), false, size = 8192)),
        blurb = R.string.sys_nes, folders = setOf("nes", "famicom", "fds"))
    val SNES = GameSystem("snes", "Super NES", "SNES", "Nintendo", 1990, Media.CARTRIDGE, Shape.CART, setOf("sfc", "smc", "swc", "fig", "bs", "st"),
        "snes9x", "Snes9x", listOf("Nintendo - Super Nintendo Entertainment System", "Nintendo - Satellaview", "Nintendo - Sufami Turbo"),
        Color(0xFF7B5CFF), Color(0xFFC7C2E8), Color(0xFF3B2F7A), 5, Look.CRT, blurb = R.string.sys_snes, folders = setOf("snes", "sfc", "superfamicom", "supernintendo"))
    val N64 = GameSystem("n64", "Nintendo 64", "N64", "Nintendo", 1996, Media.CARTRIDGE, Shape.PORTS, setOf("n64", "z64", "v64", "ndd"),
        "mupen", "Mupen64Plus-Next", listOf("Nintendo - Nintendo 64", "Nintendo - Nintendo 64DD"),
        Color(0xFF16A34A), Color(0xFFF5B400), Color(0xFF123C8C), 4, Look.SMOOTH,
        // 64DD disk games (.ndd) need the 64DD's start-up firmware, kept where the engine looks for it.
        bios = listOf(Bios("IPL.n64", "64DD", setOf("8d3d9f294b6e174bc7b1d2fd1c727530"), false, size = 4194304, folder = "Mupen64plus")),
        blurb = R.string.sys_n64, rewind = false, folders = setOf("n64", "nintendo64"))
    val GB = GameSystem("gb", "Game Boy", "GB", "Nintendo", 1989, Media.HANDHELD, Shape.POCKET, setOf("gb", "dmg"),
        "mgba", "mGBA", listOf("Nintendo - Game Boy"), Color(0xFF9BBC0F), Color(0xFF306230), Color(0xFF0F380F), 2, Look.LCD, aspect = 10f / 9f,
        blurb = R.string.sys_gb, handheld = true, folders = setOf("gb", "gameboy"))
    val GBC = GameSystem("gbc", "Game Boy Color", "GBC", "Nintendo", 1998, Media.HANDHELD, Shape.POCKET, setOf("gbc", "cgb", "sgb"),
        "mgba", "mGBA", listOf("Nintendo - Game Boy Color"), Color(0xFF14C8B4), Color(0xFFFF4F9A), Color(0xFF3A1F66), 2, Look.LCD, aspect = 10f / 9f,
        blurb = R.string.sys_gbc, handheld = true, folders = setOf("gbc", "gameboycolor"))
    val GBA = GameSystem("gba", "Game Boy Advance", "GBA", "Nintendo", 2001, Media.HANDHELD, Shape.WIDE, setOf("gba", "agb"),
        "mgba", "mGBA", listOf("Nintendo - Game Boy Advance"), Color(0xFF6A5BF0), Color(0xFF9FA8FF), Color(0xFF221A5C), 2, Look.LCD, aspect = 3f / 2f,
        blurb = R.string.sys_gba, handheld = true, folders = setOf("gba", "gameboyadvance"))
    val NDS = GameSystem("nds", "Nintendo DS", "DS", "Nintendo", 2004, Media.HANDHELD, Shape.FOLD, setOf("nds", "dsi", "ids"),
        "melonds", "melonDS DS", listOf("Nintendo - Nintendo DS"), Color(0xFF38BDF8), Color(0xFFE2E8F0), Color(0xFF1E293B), 1, Look.SHARP, aspect = 2f / 3f,
        bios = listOf(
            Bios("bios7.bin", "DS ARM7", setOf("df692a80a5b1bc90728bc3dfc76cd948"), false, size = 16384),
            Bios("bios9.bin", "DS ARM9", setOf("a392174eb3e572fed6447e956bde4b25"), false, size = 4096),
            Bios("firmware.bin", "DS", emptySet(), false),
        ),
        blurb = R.string.sys_nds, handheld = true, rewind = false, folders = setOf("nds", "ds", "nintendods"))
    val SG = GameSystem("sg", "SG-1000", "SG", "Sega", 1983, Media.CARTRIDGE, Shape.WEDGE, setOf("sg", "sc"),
        "gpgx", "Genesis Plus GX", listOf("Sega - SG-1000"), Color(0xFFF97316), Color(0xFFFDE68A), Color(0xFF3B1A08), 2, Look.CRT, blurb = R.string.sys_sg, folders = setOf("sg1000", "sg-1000"))
    val SMS = GameSystem("sms", "Master System", "SMS", "Sega", 1985, Media.CARTRIDGE, Shape.WEDGE, setOf("sms"),
        "gpgx", "Genesis Plus GX", listOf("Sega - Master System - Mark III"), Color(0xFFFF2D55), Color(0xFFE5E7EB), Color(0xFF16181F), 2, Look.CRT,
        blurb = R.string.sys_sms, folders = setOf("sms", "mastersystem"))
    val GG = GameSystem("gg", "Game Gear", "GG", "Sega", 1990, Media.HANDHELD, Shape.WIDE, setOf("gg"),
        "gpgx", "Genesis Plus GX", listOf("Sega - Game Gear"), Color(0xFF22A6F2), Color(0xFFFF5A36), Color(0xFF101722), 1, Look.LCD, aspect = 10f / 9f,
        blurb = R.string.sys_gg, handheld = true, folders = setOf("gg", "gamegear"))
    val MD = GameSystem("md", "Mega Drive", "MD", "Sega", 1988, Media.CARTRIDGE, Shape.ROUND, setOf("md", "gen", "smd", "bin", "68k"),
        "gpgx", "Genesis Plus GX", listOf("Sega - Mega Drive - Genesis"), Color(0xFF2F74FF), Color(0xFFE8343F), Color(0xFF0B1020), 4, Look.CRT,
        blurb = R.string.sys_md, folders = setOf("md", "genesis", "megadrive", "smd"))
    val MCD = GameSystem("mcd", "Mega-CD", "MCD", "Sega", 1991, Media.DISC, Shape.DECK, setOf("cue", "chd", "iso", "m3u"),
        "gpgx", "Genesis Plus GX", listOf("Sega - Mega-CD - Sega CD"), Color(0xFF4F8DFF), Color(0xFFB9C6DD), Color(0xFF0C1526), 2, Look.CRT,
        bios = listOf(
            Bios("bios_CD_E.bin", "Europe", setOf("e66fa1dc5820d254611fdcdba0662372"), false, size = 131072),
            Bios("bios_CD_U.bin", "North America", setOf("2efd74e3232ff260e371b99f84024f7f", "854b9150240a198070150e4566ae1290"), false, size = 131072),
            Bios("bios_CD_J.bin", "Japan", setOf("278a9397d192149e84e820ac621a8edd"), false, size = 131072),
        ),
        blurb = R.string.sys_mcd, folders = setOf("segacd", "megacd", "mega-cd", "mcd"))
    val S32X = GameSystem("s32x", "32X", "32X", "Sega", 1994, Media.CARTRIDGE, Shape.ROUND, setOf("32x"),
        "pico", "PicoDrive", listOf("Sega - 32X"), Color(0xFFFFC21A), Color(0xFFE8343F), Color(0xFF1B1408), 2, Look.CRT, blurb = R.string.sys_32x, folders = setOf("32x", "sega32x"))
    val DC = GameSystem("dc", "Dreamcast", "DC", "Sega", 1998, Media.DISC, Shape.DISH, setOf("gdi", "cdi", "chd", "cue", "m3u"),
        "flycast", "Flycast", listOf("Sega - Dreamcast"), Color(0xFFFF7A1A), Color(0xFFE8EDF5), Color(0xFF1C2A3E), 4, Look.SMOOTH,
        bios = listOf(
            Bios("dc_boot.bin", "Dreamcast", setOf("e10c53c2f8b90bab96ead2d368858623"), false, size = 2097152, folder = "dc"),
            Bios("dc_flash.bin", "Dreamcast", emptySet(), false, size = 131072, folder = "dc"),
        ),
        blurb = R.string.sys_dc, rewind = false, folders = setOf("dreamcast", "dc"))
    val PS1 = GameSystem("ps1", "PlayStation", "PS1", "Sony", 1994, Media.DISC, Shape.DISC, setOf("cue", "chd", "pbp", "m3u", "ccd", "img", "iso", "ecm", "exe"),
        "pcsx", "PCSX ReARMed", listOf("Sony - PlayStation"), Color(0xFF8FA3C8), Color(0xFF00A3E0), Color(0xFF20242E), 4, Look.CRT,
        bios = listOf(
            Bios("scph5502.bin", "Europe (SCPH-5502)", setOf("32736f17079d0b2b7024407c39bd3050"), false, size = 524288),
            Bios("scph5501.bin", "North America (SCPH-5501)", setOf("490f666e1afb15b7362b406ed1cea246"), false, size = 524288),
            Bios("scph5500.bin", "Japan (SCPH-5500)", setOf("8dd7d5296a650fac7319bce665a6a53c"), false, size = 524288),
            Bios("scph1001.bin", "North America (SCPH-1001)", setOf("924e392ed05558ffdb115408c263dccf"), false, size = 524288),
            Bios("scph7001.bin", "North America (SCPH-7001)", setOf("1e68c231d0896b7eadcad1d7d8e76129"), false, size = 524288),
            Bios("scph101.bin", "PS one (SCPH-101)", setOf("6e3735ff4c7dc899ee98981385f6f3d0"), false, size = 524288),
        ),
        blurb = R.string.sys_ps1, folders = setOf("psx", "ps1", "playstation"))
    val PSP = GameSystem("psp", "PSP", "PSP", "Sony", 2004, Media.HANDHELD, Shape.SLIM, setOf("iso", "cso", "chd", "pbp", "elf", "prx"),
        "ppsspp", "PPSSPP", listOf("Sony - PlayStation Portable"), Color(0xFF7D8DB0), Color(0xFFD7DEEA), Color(0xFF0A0D14), 1, Look.SMOOTH, aspect = 16f / 9f,
        blurb = R.string.sys_psp, handheld = true, rewind = false, folders = setOf("psp"))
    val PCE = GameSystem("pce", "PC Engine", "PCE", "NEC", 1987, Media.CARTRIDGE, Shape.CARD, setOf("pce", "sgx", "cue", "chd", "m3u"),
        "pce", "Beetle PCE Fast", listOf("NEC - PC Engine - TurboGrafx 16", "NEC - PC Engine SuperGrafx", "NEC - PC Engine CD - TurboGrafx-CD"),
        Color(0xFFFF5A1F), Color(0xFFF1F1F1), Color(0xFF2A1410), 5, Look.CRT,
        bios = listOf(Bios("syscard3.pce", "PC Engine CD", setOf("38179df8f4ac870017db21ebcbf53114"), false, size = 262144)),
        blurb = R.string.sys_pce, folders = setOf("pce", "pcengine", "tg16", "turbografx16", "pcecd", "pcenginecd", "tg-cd", "turbografxcd"))
    val NGP = GameSystem("ngp", "Neo Geo Pocket", "NGP", "SNK", 1998, Media.HANDHELD, Shape.CLICK, setOf("ngp", "ngc", "ngpc", "npc"),
        "ngp", "Beetle NeoPop", listOf("SNK - Neo Geo Pocket Color", "SNK - Neo Geo Pocket"), Color(0xFFE11D48), Color(0xFF60A5FA), Color(0xFF111827), 1, Look.LCD, aspect = 20f / 19f,
        blurb = R.string.sys_ngp, handheld = true, folders = setOf("ngp", "ngpc", "neogeopocket"))
    val WS = GameSystem("ws", "WonderSwan", "WS", "Bandai", 1999, Media.HANDHELD, Shape.TWIN, setOf("ws", "wsc", "pc2"),
        "wswan", "Beetle Cygne", listOf("Bandai - WonderSwan Color", "Bandai - WonderSwan"), Color(0xFF2DD4BF), Color(0xFFF5D0FE), Color(0xFF134E4A), 1, Look.LCD, aspect = 14f / 9f,
        blurb = R.string.sys_ws, handheld = true, folders = setOf("ws", "wsc", "wswan", "wonderswan"))
    val ARCADE = GameSystem("arcade", "Arcade", "ARC", "Various", 1978, Media.ARCADE, Shape.ARCADE, emptySet(),
        "fbneo", "FinalBurn Neo", listOf("FBNeo - Arcade Games"), Color(0xFFFF2E97), Color(0xFFFFD23F), Color(0xFF240A35), 4, Look.CRT,
        bios = listOf(Bios("neogeo.zip", "Neo Geo", emptySet(), false, folder = "fbneo")),
        blurb = R.string.sys_arcade, folders = setOf("arcade", "fbneo", "fba", "mame", "neogeo", "cps1", "cps2", "cps3"))
    val A26 = GameSystem("a26", "Atari 2600", "2600", "Atari", 1977, Media.CARTRIDGE, Shape.STICK, setOf("a26"),
        "stella", "Stella", listOf("Atari - 2600"), Color(0xFFC2571A), Color(0xFFF2C14E), Color(0xFF2A170B), 2, Look.CRT, blurb = R.string.sys_a26, folders = setOf("atari2600", "a26", "2600"))
    val A78 = GameSystem("a78", "Atari 7800", "7800", "Atari", 1986, Media.CARTRIDGE, Shape.STICK, setOf("a78"),
        "prosys", "ProSystem", listOf("Atari - 7800"), Color(0xFFF43F5E), Color(0xFFFDBA74), Color(0xFF26090F), 2, Look.CRT, blurb = R.string.sys_a78, folders = setOf("atari7800", "a78", "7800"))
    val LYNX = GameSystem("lynx", "Atari Lynx", "LYNX", "Atari", 1989, Media.HANDHELD, Shape.WIDE, setOf("lnx", "lyx"),
        "handy", "Handy", listOf("Atari - Lynx"), Color(0xFFF59E0B), Color(0xFF94A3B8), Color(0xFF1F1606), 1, Look.LCD, aspect = 80f / 51f,
        bios = listOf(Bios("lynxboot.img", "Lynx", setOf("fcd403db69f54290b51035d82f835e7b"), false, size = 512)),
        blurb = R.string.sys_lynx, handheld = true, folders = setOf("lynx", "atarilynx"))
    val C64 = GameSystem("c64", "Commodore 64", "C64", "Commodore", 1982, Media.COMPUTER, Shape.KEYS, setOf("d64", "t64", "prg", "crt", "g64", "d71", "d81", "x64", "tap", "nib", "m3u"),
        "vice", "VICE", listOf("Commodore - 64"), Color(0xFF7C70DA), Color(0xFFB8C76F), Color(0xFF352879), 2, Look.CRT, blurb = R.string.sys_c64, rewind = false, folders = setOf("c64", "commodore64"))
    val AMIGA = GameSystem("amiga", "Amiga", "AMIGA", "Commodore", 1985, Media.COMPUTER, Shape.KEYS, setOf("adf", "adz", "dms", "ipf", "hdf", "hdz", "lha", "lhz", "uae", "m3u"),
        "puae", "PUAE", listOf("Commodore - Amiga"), Color(0xFFE5303A), Color(0xFFF2F2F2), Color(0xFF1C3FA8), 2, Look.CRT,
        bios = listOf(
            Bios("kick34005.A500", "Kickstart 1.3 (A500)", setOf("82a21c1890cae844b3df741f2762d48d"), false, size = 262144),
            Bios("kick40063.A600", "Kickstart 3.1 (A600)", setOf("e40a5dfb3d017ba8779faba30cbd1c8e"), false, size = 524288),
            Bios("kick40068.A1200", "Kickstart 3.1 (A1200)", setOf("646773759326fbac3b2311fd8c8793ee"), false, size = 524288),
        ),
        blurb = R.string.sys_amiga, rewind = false, folders = setOf("amiga", "a500", "a1200", "amiga500", "amiga1200"))
    val ZX = GameSystem("zx", "ZX Spectrum", "ZX", "Sinclair", 1982, Media.COMPUTER, Shape.KEYS, setOf("tzx", "tap", "z80", "sna", "szx", "dsk", "trd", "scl", "rzx", "pzx"),
        "fuse", "Fuse", listOf("Sinclair - ZX Spectrum +3", "Sinclair - ZX Spectrum"), Color(0xFFFF3B30), Color(0xFFFFCC00), Color(0xFF111111), 2, Look.CRT, blurb = R.string.sys_zx, folders = setOf("zx", "zxspectrum", "spectrum", "zxs"))

    // Heavier systems, each played by its own Torus app.
    val PS2 = GameSystem("ps2", "PlayStation 2", "PS2", "Sony", 2000, Media.DISC, Shape.SLAB, setOf("iso", "chd", "cso", "zso", "gz", "cue", "mdf"),
        "", "PSX2 Pro", listOf("Sony - PlayStation 2"), Color(0xFF3B6BFF), Color(0xFF9BB7FF), Color(0xFF070B1F), 2, Look.SMOOTH, blurb = R.string.sys_ps2, rewind = false, folders = setOf("ps2", "playstation2"),
        partner = Partner("uk.jj.psx2pro", "PSX2 Pro", "psx2pro"))
    val WII = GameSystem("wii", "Wii", "WII", "Nintendo", 2006, Media.DISC, Shape.TALL, setOf("rvz", "wbfs", "wad", "wia", "iso", "gcz"),
        "", "Wee Pro", listOf("Nintendo - Wii"), Color(0xFF4CC9F0), Color(0xFFFFFFFF), Color(0xFF17303A), 4, Look.SMOOTH, blurb = R.string.sys_wii, rewind = false, folders = setOf("wii"),
        partner = Partner("uk.jj.weepro", "Wee Pro", "weepro"))
    val N3DS = GameSystem("n3ds", "Nintendo 3DS", "3DS", "Nintendo", 2011, Media.HANDHELD, Shape.FOLD, setOf("3ds", "cci", "cxi", "cia", "3dsx"),
        "", "3DS Pro", listOf("Nintendo - Nintendo 3DS"), Color(0xFFEF4444), Color(0xFF67E8F9), Color(0xFF1F1315), 1, Look.SMOOTH, blurb = R.string.sys_3ds, handheld = true, rewind = false, folders = setOf("3ds", "n3ds"),
        partner = Partner("uk.jj.threedspro", "3DS Pro", "3ds-pro"))

    /** Shown in this order. */
    val builtIn = listOf(NES, SNES, N64, GB, GBC, GBA, NDS, SG, SMS, GG, MD, MCD, S32X, DC, PS1, PSP, PCE, NGP, WS, ARCADE, A26, A78, LYNX, C64, AMIGA, ZX)
    val all = builtIn + listOf(PS2, WII, N3DS)
    private val byId = all.associateBy { it.id }
    fun of(id: String): GameSystem? = byId[id]

    /** Systems whose games come on discs, told apart by reading the disc. */
    val discSystems = setOf("ps1", "psp", "mcd", "dc", "pce", "ps2", "wii")

    /** Every file type any system plays (plus archives and playlists the scanner looks inside). */
    val allExtensions: Set<String> = all.flatMap { it.extensions }.toSet() - "gz" + setOf("zip", "7z")

    private val byFolder: Map<String, GameSystem> by lazy { all.flatMap { s -> s.folders.map { it.filter(Char::isLetterOrDigit) to s } }.toMap() }
    /** The system a folder is named after ("Mega Drive", "roms/psx"), nearest folder first; null if none is. */
    fun byFolder(path: String): GameSystem? = path.split('/').asReversed().firstNotNullOfOrNull { byFolder[it.lowercase().filter(Char::isLetterOrDigit)] }
}
