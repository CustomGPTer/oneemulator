package uk.jj.oneemulator.emu

import uk.jj.oneemulator.library.GameSystem

/** The buttons every engine understands, by their number. */
object Pad {
    const val B = 0; const val Y = 1; const val SELECT = 2; const val START = 3; const val UP = 4; const val DOWN = 5; const val LEFT = 6; const val RIGHT = 7
    const val A = 8; const val X = 9; const val L = 10; const val R = 11; const val L2 = 12; const val R2 = 13; const val L3 = 14; const val R3 = 15
    fun bit(b: Int) = 1 shl b
}

/** What a thing on the touch pad is. */
enum class Kind { DPAD, STICK, BUTTON, PILL, SHOULDER }
/** Which edge of the screen it keeps its distance from. */
enum class Side { LEFT, RIGHT, MIDDLE }

/**
 * One thing on the touch pad. Places and sizes are in steps of about a millimetre and a half (dp on an ordinary phone):
 * [x] from its side's edge (or from the middle) to its centre, [y] up from the pad's foot to its centre.
 */
data class Key(
    val id: String, val kind: Kind, val side: Side, val x: Float, val y: Float, val w: Float, val h: Float = w,
    val button: Int = -1, val label: String = "", val tint: Long = 0,
    /** Sticks: 0 the left one, 1 the right. Buttons that push a stick (the N64's C buttons): which way. */
    val stick: Int = -1, val pushX: Int = 0, val pushY: Int = 0,
)

/** A whole touch pad: how tall it is when the phone is upright, and what's on it either way up. */
class PadPlan(val height: Float, val upright: List<Key>, val sideways: List<Key>)

/** The body a machine's pad sits on in the realistic style: its plastic, its cross and sticks, and its buttons' own colour (0 for each button's own). */
class Shell(val body: Int, val dark: Int, val caps: Int = 0, val trim: Int = 0)

/** The touch pad for each machine, with its own buttons, names and colours. */
object Pads {
    private const val WHITE = 0xFFE8ECF8; private const val RED = 0xFFFF5F6D; private const val GREEN = 0xFF4BE38A; private const val BLUE = 0xFF5FA8FF
    private const val YELLOW = 0xFFFFD24A; private const val PINK = 0xFFFF7EC8; private const val PURPLE = 0xFFA58BFF; private const val CYAN = 0xFF4FE0F0; private const val ORANGE = 0xFFFF9A4A

    /** Colours in the spirit of each machine, on a body of the app's own design. */
    fun shell(id: String): Shell = shells[id] ?: Shell(0xFF23262F.toInt(), 0xFF14161C.toInt())
    private val shells = mapOf(
        "nes" to Shell(0xFFC9CBD1.toInt(), 0xFF26282E.toInt(), trim = 0xFFB3262E.toInt()), "snes" to Shell(0xFFCFCEDB.toInt(), 0xFF3A3946.toInt(), trim = 0xFF6C5FB0.toInt()),
        "gb" to Shell(0xFFC4C6BE.toInt(), 0xFF24262A.toInt(), 0xFF9C2F5D.toInt(), 0xFF3F4F8C.toInt()), "gbc" to Shell(0xFF6A46B4.toInt(), 0xFF1C1D22.toInt(), 0xFF2A2B31.toInt(), 0xFFFFC94D.toInt()),
        "gba" to Shell(0xFF4A47A6.toInt(), 0xFFB9BCC8.toInt(), 0xFFB9BCC8.toInt(), 0xFF8F8CE0.toInt()), "nds" to Shell(0xFFBCC1CB.toInt(), 0xFF8D939F.toInt(), 0xFFA9AFBA.toInt(), 0xFF5E6675.toInt()),
        "n64" to Shell(0xFF51555F.toInt(), 0xFF9A9EA8.toInt(), trim = 0xFFD8A31A.toInt()), "sg" to Shell(0xFF2A2D35.toInt(), 0xFF111318.toInt(), 0xFF3B3F4A.toInt(), 0xFF3F7FE0.toInt()),
        "sms" to Shell(0xFF23252C.toInt(), 0xFF0F1014.toInt(), 0xFF34373F.toInt(), 0xFFC22B33.toInt()), "gg" to Shell(0xFF1E2027.toInt(), 0xFF0D0E12.toInt(), 0xFF33363F.toInt(), 0xFF3AA7D8.toInt()),
        "md" to Shell(0xFF202229.toInt(), 0xFF0F1014.toInt(), 0xFF33363E.toInt(), 0xFFB92B33.toInt()), "mcd" to Shell(0xFF24262E.toInt(), 0xFF101116.toInt(), 0xFF373A43.toInt(), 0xFF3F6FD0.toInt()),
        "s32x" to Shell(0xFF26272C.toInt(), 0xFF101115.toInt(), 0xFF3A3C43.toInt(), 0xFFD9A520.toInt()), "dc" to Shell(0xFFDFE2E8.toInt(), 0xFF8E95A3.toInt(), trim = 0xFFF07A1C.toInt()),
        "ps1" to Shell(0xFFABADB3.toInt(), 0xFF4A4C53.toInt(), 0xFF3E4047.toInt(), 0xFF7A7C84.toInt()), "psp" to Shell(0xFF15161B.toInt(), 0xFF2A2C34.toInt(), 0xFF24262D.toInt(), 0xFF8A8F9C.toInt()),
        "pce" to Shell(0xFFDCD8CD.toInt(), 0xFF3A3936.toInt(), 0xFF4A4845.toInt(), 0xFFE0672B.toInt()), "ngp" to Shell(0xFF2E3F73.toInt(), 0xFF15171E.toInt(), 0xFFB73540.toInt(), 0xFFB9C3E6.toInt()),
        "ws" to Shell(0xFF3C5A66.toInt(), 0xFF16191D.toInt(), 0xFF23282D.toInt(), 0xFF9AD4E0.toInt()), "arcade" to Shell(0xFF191A21.toInt(), 0xFF0B0C10.toInt(), trim = 0xFFE23B6D.toInt()),
        "a26" to Shell(0xFF4A3325.toInt(), 0xFF141210.toInt(), 0xFFC4342C.toInt(), 0xFFE0A24A.toInt()), "a78" to Shell(0xFF2A2B30.toInt(), 0xFF121317.toInt(), 0xFFC4342C.toInt(), 0xFFB9BDC6.toInt()),
        "lynx" to Shell(0xFF3B3D43.toInt(), 0xFF16171B.toInt(), 0xFF55575F.toInt(), 0xFFF0A030.toInt()), "c64" to Shell(0xFFB9AE98.toInt(), 0xFF3B352B.toInt(), 0xFFB23A34.toInt(), 0xFF6E5A3C.toInt()),
        "amiga" to Shell(0xFFD6D0C2.toInt(), 0xFF4A4640.toInt(), trim = 0xFFC2453C.toInt()), "zx" to Shell(0xFF1C1D22.toInt(), 0xFF0C0D10.toInt(), 0xFFC4342C.toInt(), 0xFF4AB7D9.toInt()),
    )

    fun of(sys: GameSystem): PadPlan = plans.getOrPut(sys.id) { build(sys) }
    private val plans = HashMap<String, PadPlan>()

    private class Face(val button: Int, val label: String, val tint: Long, val dx: Float, val dy: Float, val size: Float, val stick: Int = -1, val px: Int = 0, val py: Int = 0)

    private fun two(b: String, a: String, tb: Long = WHITE, ta: Long = WHITE, size: Float = 70f) = listOf(Face(Pad.B, b, tb, -39f, -20f, size), Face(Pad.A, a, ta, 39f, 20f, size))
    private fun diamond(top: Pair<String, Long>, right: Pair<String, Long>, bottom: Pair<String, Long>, left: Pair<String, Long>, r: Float = 51f, size: Float = 62f) = listOf(
        Face(Pad.X, top.first, top.second, 0f, r, size), Face(Pad.A, right.first, right.second, r, 0f, size), Face(Pad.B, bottom.first, bottom.second, 0f, -r, size), Face(Pad.Y, left.first, left.second, -r, 0f, size))
    /** Two rows of three, rising a little to the right as they do on the real pads. */
    private fun six(low: List<Pair<Int, String>>, high: List<Pair<Int, String>>, lowTint: Long, highTint: Long, size: Float = 56f) =
        low.mapIndexed { i, (b, n) -> Face(b, n, lowTint, (i - 1) * 60f, -34f + (i - 1) * 9f, size) } + high.mapIndexed { i, (b, n) -> Face(b, n, highTint, (i - 1) * 60f, 32f + (i - 1) * 9f, size * 0.9f) }

    private fun build(s: GameSystem): PadPlan {
        val start = Pad.START to "START"; val select = Pad.SELECT to "SELECT"
        var faces: List<Face>; var pills = listOf(select, start); var shoulders = emptyList<Pair<Int, String>>(); var stick = false; var second = false; var extra = emptyList<Key>()
        when (s.id) {
            "nes" -> { faces = two("B", "A", RED, RED) }
            "gb", "gbc" -> { faces = two("B", "A", PINK, PINK) }
            "gba" -> { faces = two("B", "A", PURPLE, PURPLE); shoulders = listOf(Pad.L to "L", Pad.R to "R") }
            "snes" -> { faces = diamond("X" to BLUE, "A" to RED, "B" to YELLOW, "Y" to GREEN); shoulders = listOf(Pad.L to "L", Pad.R to "R") }
            "nds" -> { faces = diamond("X" to WHITE, "A" to WHITE, "B" to WHITE, "Y" to WHITE, 46f, 56f); shoulders = listOf(Pad.L to "L", Pad.R to "R") }
            "n64" -> { stick = true; shoulders = listOf(Pad.L to "L", Pad.L2 to "Z", Pad.R to "R"); pills = listOf(start)
                faces = listOf(Face(Pad.B, "A", BLUE, -4f, -52f, 66f), Face(Pad.Y, "B", GREEN, -62f, -20f, 56f),
                    Face(-1, "▲", YELLOW, 34f, 74f, 42f, 1, 0, -1), Face(-1, "▶", YELLOW, 66f, 42f, 42f, 1, 1, 0), Face(-1, "▼", YELLOW, 34f, 10f, 42f, 1, 0, 1), Face(-1, "◀", YELLOW, 2f, 42f, 42f, 1, -1, 0)) }
            "sg", "sms" -> { faces = two("1", "2", WHITE, WHITE); pills = listOf(Pad.START to "PAUSE") }
            "gg" -> { faces = two("1", "2", WHITE, WHITE); pills = listOf(start) }
            "md", "mcd", "s32x" -> { faces = six(listOf(Pad.Y to "A", Pad.B to "B", Pad.A to "C"), listOf(Pad.L to "X", Pad.X to "Y", Pad.R to "Z"), WHITE, BLUE); pills = listOf(Pad.SELECT to "MODE", start) }
            "dc" -> { stick = true; shoulders = listOf(Pad.L2 to "L", Pad.R2 to "R"); pills = listOf(start); faces = diamond("Y" to GREEN, "B" to BLUE, "A" to RED, "X" to YELLOW) }
            "ps1" -> { stick = true; second = true; shoulders = listOf(Pad.L2 to "L2", Pad.L to "L1", Pad.R to "R1", Pad.R2 to "R2"); faces = diamond("△" to GREEN, "○" to RED, "✕" to BLUE, "□" to PINK) }
            "psp" -> { stick = true; shoulders = listOf(Pad.L to "L", Pad.R to "R"); faces = diamond("△" to GREEN, "○" to RED, "✕" to BLUE, "□" to PINK) }
            "pce" -> { faces = two("II", "I", WHITE, WHITE); pills = listOf(select, Pad.START to "RUN") }
            "ngp" -> { faces = two("A", "B", RED, RED); pills = listOf(Pad.START to "OPTION") }
            "ws" -> { faces = two("B", "A", CYAN, CYAN, 62f); pills = listOf(start)
                // The second cross, used when the machine is held upright.
                extra = listOf(Key("y", Kind.DPAD, Side.LEFT, 84f, 0f, 104f, button = 1)) }
            "arcade" -> { faces = six(listOf(Pad.B to "1", Pad.A to "2", Pad.R to "6"), listOf(Pad.Y to "3", Pad.X to "4", Pad.L to "5"), RED, YELLOW); pills = listOf(Pad.SELECT to "COIN", start) }
            "a26" -> { faces = listOf(Face(Pad.B, "FIRE", RED, 0f, 0f, 92f)); pills = listOf(select, Pad.START to "RESET") }
            "a78" -> { faces = two("1", "2", RED, RED); pills = listOf(select, Pad.X to "RESET", Pad.START to "PAUSE") }
            "lynx" -> { faces = two("B", "A", ORANGE, ORANGE); pills = listOf(Pad.L to "OPT 1", Pad.START to "PAUSE", Pad.R to "OPT 2") }
            "c64" -> { faces = listOf(Face(Pad.B, "FIRE", RED, 8f, -6f, 88f)); pills = listOf(Pad.SELECT to "KEYS", Pad.X to "SPACE") }
            "amiga" -> { faces = listOf(Face(Pad.B, "FIRE", RED, -24f, -18f, 78f), Face(Pad.A, "2", BLUE, 48f, 26f, 58f)); pills = listOf(Pad.SELECT to "KEYS") }
            "zx" -> { faces = listOf(Face(Pad.A, "FIRE", RED, 8f, -6f, 88f)); pills = listOf(Pad.SELECT to "KEYS", Pad.R to "SPACE", Pad.L to "ENTER") }
            else -> faces = two("B", "A")
        }
        val tall = if (second) 350f else if (extra.isNotEmpty()) 318f else if (stick) 312f else if (shoulders.isNotEmpty()) 286f else 248f
        return PadPlan(tall, lay(faces, pills, shoulders, stick, second, extra, false, tall), lay(faces, pills, shoulders, stick, second, extra, true, tall))
    }

    private fun lay(faces: List<Face>, pills: List<Pair<Int, String>>, sh: List<Pair<Int, String>>, stick: Boolean, second: Boolean, extra: List<Key>, wide: Boolean, tall: Float): List<Key> {
        val out = ArrayList<Key>()
        val six = faces.size == 6 && faces.none { it.stick >= 0 }
        // Where the hands rest. With a stick, the stick has the best spot and the cross goes below it (or the other way on a PlayStation).
        val lx = if (wide) 100f else 88f; val rx = if (six) (if (wide) 116f else 104f) else if (wide) 108f else 92f
        val fy = if (wide) (if (second) 176f else 128f) else if (second) 222f else if (stick) 156f else 142f
        val dy = if (!stick) fy else if (second) fy else 92f
        out += Key("dpad", Kind.DPAD, Side.LEFT, if (stick && !second) (if (wide) 136f else 108f) else lx, dy, if (!stick) 146f else if (second) 128f else 104f)
        if (second) { val x = if (wide) 196f else 118f; val y = if (wide) 66f else 97f; out += Key("ls", Kind.STICK, Side.LEFT, x, y, 96f, stick = 0); out += Key("rs", Kind.STICK, Side.RIGHT, x, y, 96f, stick = 1) }
        else if (stick) out += Key("ls", Kind.STICK, Side.LEFT, if (wide) 84f else 78f, if (wide) 204f else 208f, 112f, stick = 0)
        faces.forEachIndexed { i, f -> out += Key("b$i", Kind.BUTTON, Side.RIGHT, rx - f.dx, fy + f.dy, f.size, button = f.button, label = f.label, tint = f.tint, stick = f.stick, pushX = f.px, pushY = f.py) }
        // Shoulders sit along the top of the pad upright, and above the thumbs sideways.
        val left = sh.filter { it.second.startsWith("L") || it.second == "Z" }; val right = sh - left.toSet()
        val top = if (!wide) tall - 26f else if (stick) 284f else 246f
        fun row(list: List<Pair<Int, String>>, side: Side) = list.forEachIndexed { i, (b, n) ->
            val k = if (side == Side.LEFT) i else list.size - 1 - i
            out += Key("s$n", Kind.SHOULDER, side, (if (wide) 66f else 52f) + k * (if (wide) 96f else 82f), top, if (wide) 88f else 74f, 40f, button = b, label = n)
        }
        row(left, Side.LEFT); row(right, Side.RIGHT)
        // Upright, Start and Select are along the foot in the middle. Sideways they go under each thumb, clear of the picture.
        if (!wide) { val step = if (pills.size > 2) 84f else 92f; pills.forEachIndexed { i, (b, n) -> out += Key("p$n", Kind.PILL, Side.MIDDLE, (i - (pills.size - 1) / 2f) * step, if (second) 23f else 26f, if (pills.size > 2) 76f else 82f, 32f, button = b, label = n) } }
        else {
            val lone = pills.size == 1; val foot = if (second) 40f else 24f
            pills.forEachIndexed { i, (b, n) ->
                val onLeft = i == 0 && !lone; val x = if (second) 66f else if (onLeft) (if (stick) 44f else lx) else if (pills.size > 2) (if (i == 1) 156f else 66f) else rx
                out += Key("p$n", Kind.PILL, if (onLeft) Side.LEFT else Side.RIGHT, x, foot, 78f, 32f, button = b, label = n)
            }
        }
        extra.forEach { out += if (wide) it.copy(x = lx, y = 258f, w = 100f) else it.copy(x = 88f, y = tall - 52f, w = 96f) }
        return out
    }
}
