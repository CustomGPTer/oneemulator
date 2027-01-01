package uk.jj.oneemulator.emu

import android.app.Presentation
import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.view.Display
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/** The game on a television or monitor (by USB-C, or cast from the phone's own settings), while the phone becomes the controller. */
class Television(c: Context, display: Display, private val onPicture: (SurfaceHolder?, Int, Int) -> Unit) : Presentation(c, display) {
    val name: String = display.name ?: ""

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window?.run {
            addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); setBackgroundDrawableResource(android.R.color.black)
            WindowCompat.setDecorFitsSystemWindows(this, false); WindowInsetsControllerCompat(this, decorView).hide(WindowInsetsCompat.Type.systemBars())
            // A television that can go faster than sixty pictures a second is left at its usual rate: that's the one it's best at.
        }
        val v = SurfaceView(context).apply { isFocusable = false }
        v.holder.addCallback(object : SurfaceHolder.Callback {
            override fun surfaceCreated(h: SurfaceHolder) {}
            override fun surfaceChanged(h: SurfaceHolder, f: Int, w: Int, hh: Int) = onPicture(h, w, hh)
            override fun surfaceDestroyed(h: SurfaceHolder) = onPicture(null, 0, 0)
        })
        setContentView(v, ViewGroup.LayoutParams(-1, -1)); v.keepScreenOn = true; window?.decorView?.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
    }

    companion object {
        /** The television plugged in now, if there is one. */
        fun find(m: DisplayManager): Display? = m.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION).firstOrNull { it.displayId != Display.DEFAULT_DISPLAY && it.state != Display.STATE_OFF }
    }
}
