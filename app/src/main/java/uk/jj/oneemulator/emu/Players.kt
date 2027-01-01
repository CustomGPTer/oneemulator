package uk.jj.oneemulator.emu

import uk.jj.oneemulator.core.Store
import uk.jj.oneemulator.library.Game
import uk.jj.oneemulator.library.GameSystem
import uk.jj.oneemulator.library.Titles

/**
 * How many players a game can take, and the multi-player adapter it needs for more than two. A Super NES, Mega Drive or
 * PlayStation has two sockets; players 3 and 4 came through an adapter, and the engines only pass their buttons on when
 * one is "plugged in". It's switched on by itself for games known to use one, because a game that doesn't know the
 * adapter can lose its first controller with one plugged in. The pause menu has a switch for the rest.
 */
object Players {
    /** Codemasters built two extra sockets into some Mega Drive cartridges: four players without any adapter. */
    private fun ownSockets(g: Game) = g.system == "md" && g.players > 2 && (g.publisher.contains("codemasters", true) || g.fullName.contains("j-cart", true))

    /** Whether the pause menu offers the adapter switch for this game. */
    fun offered(g: Game): Boolean = g.system in setOf("snes", "md", "ps1") && !ownSockets(g)

    /** Whether the adapter is on: the player's own choice for this game, else what the game is known to use. */
    fun adapter(g: Game, read: (Long, Int) -> ByteArray?): Boolean = offered(g) && (Store.play.value.multitap[g.id] ?: suits(g, read))

    /** How many controllers get a player of their own. On a one-player machine every controller steers player 1. */
    fun limit(sys: GameSystem, g: Game, adapter: Boolean): Int = when {
        sys.maxPlayers <= 1 -> 1
        sys.id == "md" && ownSockets(g) -> 4
        sys.id in setOf("snes", "md", "ps1") -> if (adapter) 4 else 2
        else -> minOf(4, sys.maxPlayers)
    }

    /** The controller type for each socket, by part of the engine's own name for it (lower case; empty for a plain pad). */
    fun devices(sys: GameSystem, g: Game, adapter: Boolean, read: (Long, Int) -> ByteArray?): List<String> = when {
        // A DualShock, so analogue games get their sticks. (The PlayStation's adapter is an engine option: see Engines.options.)
        sys.id == "ps1" -> List(4) { "dualshock" }
        !adapter -> emptyList()
        // Player 1 stays in the first socket; 2, 3 and 4 share the second.
        sys.id == "snes" -> listOf("", "multitap")
        sys.id == "md" -> {
            val pad = if (support(read).contains('6')) "md joypad 6 button" else "md joypad 3 button"
            listOf("$pad + " + if (fourWay(g)) "4-wayplay" else "teamplayer")
        }
        else -> emptyList()
    }

    private fun suits(g: Game, read: (Long, Int) -> ByteArray?): Boolean = when (g.system) {
        "snes" -> g.players > 2
        // Electronic Arts games look for EA's own adapter; Sega's is named in the cartridge's header.
        "md" -> g.players > 2 && (fourWay(g) && !takesTurns(g) || !fourWay(g) && support(read).contains('4'))
        // The catalogue has no player counts for PlayStation games, so only the well-known adapter games are switched on.
        "ps1" -> Titles.key(Titles.clean(g.fullName)) in ps1Known
        else -> false
    }

    private fun fourWay(g: Game) = g.publisher.contains("electronic arts", true) || g.publisher.contains("ea sports", true)
    private fun takesTurns(g: Game) = g.genre.equals("pinball", true) || g.genre.equals("simulation", true) || g.fullName.contains("golf", true) || g.fullName.contains("pga", true)

    private val ps1Known = setOf("Crash Bash", "CTR - Crash Team Racing", "Crash Team Racing", "Micro Machines V3", "Bomberman World", "Bomberman - Party Edition",
        "Team Buddies", "Poy Poy", "Poy Poy 2", "Gauntlet Legends", "Rampage - World Tour", "Rampage 2 - Universal Tour").map { Titles.key(it) }.toSet()

    /**
     * The controllers a Mega Drive cartridge says it supports: one letter each at 0x190 in its header, '4' for Sega's
     * Team Player and '6' for the six-button pad. Empty when it can't be read. Files in the old .smd layout have a
     * 512-byte start and each 16 KB block split into its odd bytes, then its even ones.
     */
    internal fun support(read: (Long, Int) -> ByteArray?): String = runCatching {
        fun str(b: ByteArray?) = String(b ?: ByteArray(0), Charsets.ISO_8859_1)
        if (str(read(0x100, 4)) == "SEGA") return str(read(0x190, 16)).trim()
        val block = read(512, 16384)?.takeIf { it.size == 16384 } ?: return ""
        fun at(a: Int) = block[(if (a % 2 == 0) 8192 else 0) + a / 2]
        if (str(ByteArray(4) { at(0x100 + it) }) != "SEGA") return ""
        str(ByteArray(16) { at(0x190 + it) }).trim()
    }.getOrDefault("")
}
