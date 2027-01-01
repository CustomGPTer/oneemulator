package uk.jj.oneemulator.core

import android.content.Context
import androidx.annotation.StringRes

/** Words for messages made away from the screens (scans, network folders). */
object Txt {
    private lateinit var app: Context
    fun init(c: Context) { app = c }
    fun s(@StringRes id: Int, vararg args: Any): String = if (args.isEmpty()) app.getString(id) else app.getString(id, *args)
    fun n(id: Int, count: Int, vararg args: Any): String = app.resources.getQuantityString(id, count, *args)
}
