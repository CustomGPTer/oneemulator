package uk.jj.oneemulator

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.imageDecoderEnabled
import coil3.request.allowHardware
import uk.jj.oneemulator.core.Store
import uk.jj.oneemulator.emu.Saves
import uk.jj.oneemulator.library.BiosFiles
import uk.jj.oneemulator.library.Covers
import uk.jj.oneemulator.library.GameDb
import uk.jj.oneemulator.library.Library

class TestApp : Application(), SingletonImageLoader.Factory {
    override fun onCreate() {
        super.onCreate()
        // ONE_LANG=de draws every screen in German, and so on.
        System.getenv("ONE_LANG")?.takeIf { it.isNotBlank() }?.let { org.robolectric.RuntimeEnvironment.setQualifiers("+$it"); java.util.Locale.setDefault(resources.configuration.locales[0]) }
        // Robolectric reports no free space unless told; give the test file system plenty.
        org.robolectric.shadows.ShadowStatFs.registerStats("/", 1 shl 24, 1 shl 23, 1 shl 23)
        org.robolectric.shadows.ShadowStatFs.registerStats(filesDir, 1 shl 24, 1 shl 23, 1 shl 23)
        org.robolectric.shadows.ShadowStatFs.registerStats(cacheDir, 1 shl 24, 1 shl 23, 1 shl 23)
        uk.jj.oneemulator.core.Txt.init(this); Store.init(this); GameDb.init(this); Library.init(this); Covers.init(this); BiosFiles.init(this); Saves.init(this)
        uk.jj.oneemulator.core.Accounts.init(this); uk.jj.oneemulator.core.Lock.init(this, cold = false); uk.jj.oneemulator.library.Backup.init(this)
    }
    override fun newImageLoader(context: PlatformContext): ImageLoader = ImageLoader.Builder(context).allowHardware(false).imageDecoderEnabled(false).build()
}
