package uk.jj.oneemulator.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import uk.jj.oneemulator.R
import uk.jj.oneemulator.core.PlayPrefs
import uk.jj.oneemulator.core.ResumeMode
import uk.jj.oneemulator.core.Store
import uk.jj.oneemulator.core.Turn
import uk.jj.oneemulator.library.Systems
import uk.jj.oneemulator.ui.theme.LocalSkin

private fun put(f: (PlayPrefs) -> PlayPrefs) = Store.play.update(f)

/** Settings for playing. The pause menu has the same ones, plus those that belong to a system or a game. */
@Composable
fun PlaySettings() {
    val s = LocalSkin.current; val p by Store.play.flow.collectAsState(); val x by Store.settings.flow.collectAsState()
    Section(text(R.string.set_playing))
    Card {
        Column(Modifier.padding(18.dp)) {
            Text(text(R.string.set_resume), color = s.text, style = MaterialTheme.typography.titleMedium)
            Text(text(when (x.resume) { ResumeMode.AUTO -> R.string.resume_auto_sub; ResumeMode.ASK -> R.string.resume_ask_sub; ResumeMode.FRESH -> R.string.resume_fresh_sub }), Modifier.padding(top = 2.dp), color = s.muted, style = MaterialTheme.typography.bodyMedium)
            Segments(listOf(ResumeMode.AUTO to text(R.string.resume_auto), ResumeMode.ASK to text(R.string.resume_ask), ResumeMode.FRESH to text(R.string.resume_fresh)), x.resume, Modifier.padding(top = 12.dp)) { m -> Store.settings.update { it.copy(resume = m) } }
            Text(text(R.string.turn), Modifier.padding(top = 20.dp), color = s.text, style = MaterialTheme.typography.titleMedium)
            Segments(Turn.entries.map { it to text(turnName(it)) }, p.turn, Modifier.padding(top = 12.dp)) { t -> put { it.copy(turn = t) } }
        }
        Line(); Toggle(text(R.string.set_rewind), text(R.string.set_rewind_sub), p.rewind) { b -> put { it.copy(rewind = b) } }
        Line(); Toggle(text(R.string.quick_buttons), text(R.string.quick_buttons_sub), p.quick) { b -> put { it.copy(quick = b) } }
        Line(); Toggle(text(R.string.set_clips), text(R.string.set_clips_sub), p.clips) { b -> put { it.copy(clips = b) } }
        Line(); Slide(text(R.string.pic_glow), p.glow, 0, 100, 10) { n -> put { it.copy(glow = n) } }
        Line(); Toggle(text(R.string.pic_corners), null, p.corners) { b -> put { it.copy(corners = b) } }
    }
    Section(text(R.string.pad))
    Box(Modifier.bleed(18.dp)) { PadStyles(Systems.SNES, p.padStyle) { x -> put { it.copy(padStyle = x) } } }
    Spacer(Modifier.height(16.dp))
    Card {
        Slide(text(R.string.pad_strength), p.padAlpha, 20, 100, 10) { n -> put { it.copy(padAlpha = n) } }
        Line(); Slide(text(R.string.pad_size), p.padSize, 70, 130, 5) { n -> put { it.copy(padSize = n) } }
        Line(); Toggle(text(R.string.pad_feel), null, p.padHaptics) { b -> put { it.copy(padHaptics = b) } }
    }
    Section(text(R.string.controllers))
    Card {
        Link(text(R.string.controllers), text(R.string.controllers_sub)) { Nav.open(Page.Controllers) }
        Line(); Slide(text(R.string.rumble), p.rumble, 0, 100, 20) { n -> put { it.copy(rumble = n) } }
        Line(); Toggle(text(R.string.tv_use), text(R.string.tv_use_sub), p.tv) { b -> put { it.copy(tv = b) } }
    }
}
