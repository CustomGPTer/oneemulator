package uk.jj.oneemulator.core

import kotlinx.serialization.Serializable

/** How the two screens of a Nintendo DS are set out. */
enum class Twin { BOTH, BIG_TOP, BIG_BOTTOM, TOP, BOTTOM }
/** How the picture fills its place: as large as fits, in whole steps of its own pixels, or stretched over everything. */
enum class Fit { FIT, WHOLE, FILL }
/** Which way round games are played: as the phone is held, or always one way. */
enum class Turn { AUTO, UPRIGHT, SIDEWAYS }

/** What the touch pad is made of: clear glass that lights up, or solid buttons on the body of a handheld. */
enum class PadStyle { GLASS, REAL }
/** Playing by leaning the phone: not at all, left and right (a steering wheel), or every way. */
enum class Tilt { OFF, STEER, LEAN }

/** One button moved from where it was made: how far (in the pad's own steps), its size, and whether it's hidden or fires by itself while held. */
@Serializable
data class Spot(val x: Float = 0f, val y: Float = 0f, val size: Float = 1f, val off: Boolean = false, val rapid: Boolean = false) { val plain get() = this == Spot() }

/** A controller's own set-up: which of its buttons does what, by Android's key number. Anything not listed keeps its usual job. */
@Serializable
data class Controller(val name: String = "", val map: Map<Int, Int> = emptyMap(), val swapped: Boolean = false)

/**
 * Choices made while playing. Kept apart from the app's own settings because the game has a process of its own and writes
 * these itself. Maps are keyed by system, or by "g:" and a game for a choice made for that game alone.
 */
@Serializable
data class PlayPrefs(
    val looks: Map<String, String> = emptyMap(),
    val fits: Map<String, String> = emptyMap(),
    /** How strongly the picture lights the empty space round it, 0 to 100. */
    val glow: Int = 60,
    val corners: Boolean = true,
    val rewind: Boolean = true,
    /** Runs a frame ahead, so buttons act a frame sooner. */
    val quick: Boolean = false,
    val fast: Float = 3f,
    val slow: Float = 0.5f,
    /** Picture quality for 3D systems: 0 lets the app decide, 1 to 4 are fixed. */
    val quality: Map<String, Int> = emptyMap(),
    /** Where the app's own choice has settled on this phone, by system. */
    val learned: Map<String, Int> = emptyMap(),
    val twinUpright: Twin = Twin.BOTH,
    val twinSideways: Twin = Twin.BIG_TOP,
    val multitap: Map<String, Boolean> = emptyMap(),
    /** A system's own choices ("c64/port"), by engine option. */
    val choices: Map<String, String> = emptyMap(),
    val turn: Turn = Turn.AUTO,
    val volume: Int = 100,
    val padAlpha: Int = 80,
    val padSize: Int = 100,
    val padHaptics: Boolean = true,
    val padStyle: PadStyle = PadStyle.GLASS,
    /** Buttons that have been moved, by "system/u" or "system/s" (upright, sideways), or "g:" and a game for that game alone. */
    val spots: Map<String, Map<String, Spot>> = emptyMap(),
    /** How solid the pad looks where a system or a game has its own choice. */
    val fades: Map<String, Int> = emptyMap(),
    /** Tilting is chosen game by game. */
    val tilt: Map<String, Tilt> = emptyMap(),
    /** How far to lean for full lock, in degrees. */
    val tiltReach: Int = 30,
    /** How strongly games shake the phone or controller, 0 to 100. */
    val rumble: Int = 80,
    /** Plays on a television when one is plugged in. */
    val tv: Boolean = true,
    /** On a television, a DS's lower screen goes there too rather than staying on the phone. */
    val tvBoth: Boolean = false,
    /** Keeps the last half minute ready to be saved as a video. */
    val clips: Boolean = true,
    /** Each controller's set-up, by the name Android knows it by. */
    val controllers: Map<String, Controller> = emptyMap(),
)
