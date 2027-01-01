package uk.jj.oneemulator

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.request.crossfade
import uk.jj.oneemulator.core.Accounts
import uk.jj.oneemulator.core.Lang
import uk.jj.oneemulator.core.Lock
import uk.jj.oneemulator.core.Sound
import uk.jj.oneemulator.core.Store
import uk.jj.oneemulator.core.Txt
import uk.jj.oneemulator.emu.Saves
import uk.jj.oneemulator.library.Backup
import uk.jj.oneemulator.library.BiosFiles
import uk.jj.oneemulator.library.Covers
import uk.jj.oneemulator.library.GameDb
import uk.jj.oneemulator.library.Library
import uk.jj.oneemulator.library.Sources

class OneApp : Application(), SingletonImageLoader.Factory {
    override fun onCreate() {
        super.onCreate()
        Txt.init(Lang.wrap(this))
        Store.init(this)
        GameDb.init(this)
        Library.init(this)
        Covers.init(this)
        BiosFiles.init(this)
        Saves.init(this)
        Accounts.init(this)
        val game = getProcessName().endsWith(":game")
        Lock.init(this, cold = !game)
        // The game has a process of its own, which needs none of the library's housekeeping.
        if (game) return
        Backup.init(this)
        Sound.init(this)
        Sources.sealOldPasswords()
    }

    /** Pictures come from the app's own storage only (covers are downloaded separately), so no network loader. */
    override fun newImageLoader(context: PlatformContext): ImageLoader = ImageLoader.Builder(context).crossfade(200).build()
}
