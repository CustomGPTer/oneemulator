package uk.jj.oneemulator.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

enum class Tab { HOME, GAMES, SYSTEMS, SETTINGS }

/** A page above the tabs. [from] says which tile a game was opened from, so its cover can fly to the page and back. */
sealed interface Page {
    data class Game(val id: String, val from: String = "") : Page
    data class System(val id: String) : Page
    data object Search : Page
    data object Add : Page
    data object Licences : Page
    data object Controllers : Page
    data object Join : Page
    data object Safety : Page
    data object Trophies : Page
}

/** Where the player is: one of four tabs, and any pages opened on top. */
object Nav {
    var tab by mutableStateOf(Tab.HOME); private set
    val stack = mutableStateListOf<Page>()
    val top: Page? get() = stack.lastOrNull()
    /** True while the last move was back, so pages slide the right way. */
    var back by mutableStateOf(false); private set

    /** True while the open page has its own dark artwork behind the clock, so the clock is drawn in white whatever the theme. */
    var overArt by mutableStateOf(false)

    fun open(p: Page) { if (top == p) return; back = false; stack.add(p) }
    fun close(): Boolean { if (stack.isEmpty()) return false; back = true; stack.removeAt(stack.lastIndex); return true }
    fun go(t: Tab) { back = t.ordinal < tab.ordinal; if (stack.isNotEmpty()) { back = true; stack.clear() }; tab = t }
    fun reset() { stack.clear(); tab = Tab.HOME; back = false; overArt = false }
}

/** For pages that begin with artwork: [near] says whether the artwork is still at the top. */
@Composable
fun ArtBehindClock(near: () -> Boolean) {
    val now by remember { derivedStateOf(near) }
    LaunchedEffect(now) { Nav.overArt = now }
    DisposableEffect(Unit) { onDispose { Nav.overArt = false } }
}
