package uk.jj.oneemulator.emu

/** The game host in libone.so. Everything except the input setters is called on the game screen's drawing thread. */
object Native {
    init { System.loadLibrary("one") }
    @JvmStatic external fun open(engine: String, systemDir: String, saveDir: String, keys: Array<String>, values: Array<String>): Boolean
    @JvmStatic external fun glInit()
    @JvmStatic external fun resize(w: Int, h: Int)
    /** Null when the game is running, else what went wrong: "engine", "file" or "game". */
    @JvmStatic external fun load(path: String): String?
    @JvmStatic external fun frame()

    // Input: from any thread.
    @JvmStatic external fun setButtons(port: Int, mask: Int)
    @JvmStatic external fun setAxis(port: Int, axis: Int, value: Int)
    /** A touch on the engine's own picture, 0 to 1 across and down it. */
    @JvmStatic external fun setPointer(x: Float, y: Float, down: Boolean)
    @JvmStatic external fun mouse(dx: Int, dy: Int, buttons: Int)
    @JvmStatic external fun key(down: Boolean, retroKey: Int, ch: Int, mods: Int)
    @JvmStatic external fun releaseKeys()

    @JvmStatic external fun setPaused(paused: Boolean)
    /** 1 is the game's own speed; under 1 is slow motion. */
    @JvmStatic external fun setSpeed(times: Float)
    @JvmStatic external fun setRewinding(on: Boolean)
    @JvmStatic external fun setDisplayRate(hz: Float)
    /** Before [load]: the controller to plug into a socket, by part of the engine's own name for it, in lower case. */
    @JvmStatic external fun setDevice(port: Int, name: String)
    @JvmStatic external fun setOption(key: String, value: String)
    /** The game went into the background, or came back: gives up the sound output, or takes it again. */
    @JvmStatic external fun background(away: Boolean)
    @JvmStatic external fun setVolume(v: Float)

    /** The picture style, how it fills its place, the light round it (0 to 1), its corners in pixels, its shape (0: the engine's) and the colour behind. */
    @JvmStatic external fun look(style: Int, fit: Int, glow: Float, corner: Float, aspect: Float, back: Int)
    /** Where the picture may go, in pixels; or for two screens, eight numbers each: the part of the picture and its place. */
    @JvmStatic external fun area(l: Float, t: Float, r: Float, b: Float, panes: FloatArray?)
    /** Where the picture really is: left, top, right, bottom for each piece. */
    @JvmStatic external fun rects(): FloatArray
    /** While the game is on a television: the phone's own screen, and what of the picture it shows (none for a black screen). */
    @JvmStatic external fun second(w: Int, h: Int, glow: Float, panes: FloatArray?)
    @JvmStatic external fun paintSecond()
    /** Which of the phone's sensors the game wants: 1 leaning, 2 turning, 4 light. */
    @JvmStatic external fun sensors(): Int
    /** What a sensor says: 0 to 2 leaning (in g), 3 to 5 turning (radians a second), 6 light (lux). From any thread. */
    @JvmStatic external fun sense(id: Int, value: Float)
    @JvmStatic external fun tune(rewind: Boolean, rewindMb: Int, runAhead: Boolean)

    @JvmStatic external fun reset()
    @JvmStatic external fun saveState(): ByteArray?
    /** 1 in, -1 refused, 2 waiting for the engine to finish starting (then watch [lastLoad]). */
    @JvmStatic external fun loadState(data: ByteArray): Int
    /** 0 nothing pending, 1 in, 2 still waiting, -1 refused, -2 the engine never finished starting in time. From any thread. */
    @JvmStatic external fun lastLoad(): Int
    /** The game's own save memory ([SAVES]) or its cartridge's clock ([CLOCK]). */
    @JvmStatic external fun getMemory(id: Int): ByteArray?
    /** 1 in, 0 the game has none, -1 refused. */
    @JvmStatic external fun setMemory(id: Int, data: ByteArray): Int
    /** The picture as it is now: ARGB pixels, then the width and height. */
    @JvmStatic external fun screenshot(): IntArray?
    @JvmStatic external fun discCount(): Int
    @JvmStatic external fun discIndex(): Int
    @JvmStatic external fun setDisc(index: Int): Boolean
    @JvmStatic external fun fps(): Float
    @JvmStatic external fun gameFrames(): Long
    @JvmStatic external fun rewindSeconds(): Float
    /** What a game's rumble asks for: strong motor << 8 | weak motor, 0 to 255 each. */
    @JvmStatic external fun rumble(port: Int): Int
    @JvmStatic external fun message(): String?
    /** The engine has given up by itself. */
    @JvmStatic external fun stopped(): Boolean
    /** Parts an arcade set is short of, by name; null when it's complete. */
    @JvmStatic external fun missingParts(): String?
    @JvmStatic external fun close()

    /** Turns on exactly these cheats and any others off. "!" codes are written straight into the machine's memory. */
    @JvmStatic external fun cheats(codes: Array<String>)

    // A video clip: the picture's shape (width over height), one frame of it, and what's heard (stereo, 48,000 a second; how many were taken).
    @JvmStatic external fun shape(): Float
    @JvmStatic external fun paintClip(w: Int, h: Int)
    @JvmStatic external fun clipSound(on: Boolean)
    @JvmStatic external fun takeClipSound(into: ShortArray): Int

    // Two phones: pictures and sound leaving this one (from the sending thread)...
    @JvmStatic external fun castOn(on: Boolean)
    /** Someone new is watching, so the next picture is a whole one. */
    @JvmStatic external fun castWhole()
    @JvmStatic external fun takeCast(): ByteArray?
    @JvmStatic external fun takeCastSound(): ByteArray?
    // ...or arriving at it.
    @JvmStatic external fun guestStart(fps: Float)
    @JvmStatic external fun guestPicture(data: ByteArray): Boolean
    @JvmStatic external fun guestSound(data: ByteArray)

    // Achievements (cpp/trophies.h says what each line holds).
    @JvmStatic external fun trophyHash(console: Int, path: String): String?
    @JvmStatic external fun trophyStart(user: String, token: String, hash: String, console: Int)
    @JvmStatic external fun trophyStop()
    @JvmStatic external fun trophyIdle()
    @JvmStatic external fun trophyHold(on: Boolean)
    @JvmStatic external fun trophyRequest(): String?
    @JvmStatic external fun trophyReply(number: Int, status: Int, body: ByteArray?)
    @JvmStatic external fun trophyEvent(): String?
    @JvmStatic external fun trophyList(): String?

    const val SAVES = 0
    const val CLOCK = 1
}
