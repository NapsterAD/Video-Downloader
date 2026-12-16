package com.nova.downloader

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import com.nova.downloader.feature.player.PlaybackService
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Guards the Library/Downloads → player hand-off at the manifest boundary.
 *
 * [PlaybackService] is a Media3 [androidx.media3.session.MediaSessionService].
 * PlayerScreen builds its controller with `SessionToken(context, ComponentName)`,
 * which resolves the token type from the service's intent-filter action. A plain
 * `<service>` declaration makes that constructor throw
 * "Manifest doesn't declare one of either MediaSessionService, ..." — the app
 * then crashes on the first row tap instead of opening NOVA's player.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PlaybackServiceManifestTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Test
    fun playback_service_is_declared_and_private() {
        val info = context.packageManager.getServiceInfo(
            ComponentName(context, PlaybackService::class.java),
            0
        )
        assertNotNull("PlaybackService must be declared in AndroidManifest.xml", info)
        assertFalse("The media session must stay private to NOVA", info.exported)
    }

    @Test
    fun playback_service_declares_media3_session_service_action() {
        val query = Intent(androidx.media3.session.MediaSessionService.SERVICE_INTERFACE)
            .setPackage(context.packageName)
        val resolved = context.packageManager.queryIntentServices(query, 0)
        val className = ComponentName(context, PlaybackService::class.java).className
        assertTrue(
            "PlaybackService must declare the " +
                "${androidx.media3.session.MediaSessionService.SERVICE_INTERFACE} " +
                "intent-filter action so SessionToken(context, ComponentName) resolves; " +
                "resolved services: ${resolved.map { it.serviceInfo?.name }}",
            resolved.any { it.serviceInfo?.name == className }
        )
    }
}
