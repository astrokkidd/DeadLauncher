package com.astrokkidd.deadlauncher.music

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.SystemClock
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.view.KeyEvent
import androidx.core.app.NotificationManagerCompat
import com.astrokkidd.deadlauncher.security.AppLauncher

/**
 * Exists only so Android lets us read media sessions (track, artist, play state): that API is
 * reserved for notification listeners. No notification is read or stored.
 */
class MediaListener : NotificationListenerService()

/** What the MUSIC widget shows. [known] is false when we can only send buttons, not read state. */
data class NowPlaying(
    val known: Boolean,
    val playing: Boolean,
    val pkg: String? = null,
    val title: String? = null,
    val artist: String? = null,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
)

/** A music app the widget can be linked to. */
data class MusicApp(val pkg: String, val label: String)

object Music {
    // ---- access ----

    /** True once the user has turned on notification access for us (needed to read the track). */
    fun hasAccess(context: Context) =
        context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context)

    fun openAccessSettings(context: Context) {
        val intent = if (android.os.Build.VERSION.SDK_INT >= 30) {
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                .putExtra(
                    Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                    ComponentName(context, MediaListener::class.java).flattenToString(),
                )
        } else Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure {
                runCatching {
                    context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
    }

    // ---- apps ----

    /** Installed apps that offer media playback to other apps (Spotify, YouTube Music, ...). */
    fun apps(context: Context): List<MusicApp> {
        val pm = context.packageManager
        return pm.queryIntentServices(Intent("android.media.browse.MediaBrowserService"), PackageManager.MATCH_ALL)
            .map { it.serviceInfo.packageName }
            .distinct()
            .filter { it != context.packageName && pm.getLaunchIntentForPackage(it) != null }
            .map { MusicApp(it, label(context, it)) }
            .sortedBy { it.label.lowercase() }
    }

    fun label(context: Context, pkg: String): String = runCatching {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    }.getOrDefault(pkg)

    // ---- sessions ----

    private fun sessions(context: Context): List<MediaController> {
        if (!hasAccess(context)) return emptyList()
        return runCatching {
            context.getSystemService(MediaSessionManager::class.java)
                .getActiveSessions(ComponentName(context, MediaListener::class.java))
        }.getOrDefault(emptyList())
    }

    private fun MediaController.isPlaying() = playbackState?.state == PlaybackState.STATE_PLAYING

    /**
     * The session to show and control: the linked app's if it has one; with no link, whatever
     * is playing, else the most recent session.
     */
    private fun controller(context: Context, linked: String?): MediaController? {
        val all = sessions(context)
        return if (linked != null) all.firstOrNull { it.packageName == linked }
        else all.firstOrNull { it.isPlaying() } ?: all.firstOrNull()
    }

    fun nowPlaying(context: Context, linked: String?): NowPlaying {
        if (!hasAccess(context)) {
            // Without access Android still tells us whether *something* is playing.
            val active = context.getSystemService(AudioManager::class.java).isMusicActive
            return NowPlaying(known = false, playing = active, pkg = linked)
        }
        val c = controller(context, linked) ?: return NowPlaying(known = true, playing = false, pkg = linked)
        val state = c.playbackState
        val meta = c.metadata
        val playing = state?.state == PlaybackState.STATE_PLAYING
        // The reported position is from the last update; move it on by the time since.
        val position = state?.let {
            if (playing && it.lastPositionUpdateTime > 0) {
                it.position + ((SystemClock.elapsedRealtime() - it.lastPositionUpdateTime) * it.playbackSpeed).toLong()
            } else it.position
        } ?: 0L
        val duration = meta?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
        return NowPlaying(
            known = true,
            playing = playing,
            pkg = c.packageName,
            title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE)?.takeIf { it.isNotBlank() },
            artist = (meta?.getString(MediaMetadata.METADATA_KEY_ARTIST)
                ?: meta?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST))?.takeIf { it.isNotBlank() },
            positionMs = position.coerceAtLeast(0),
            durationMs = duration.coerceAtLeast(0),
        )
    }

    // ---- controls ----

    enum class Action(val keyCode: Int) {
        TOGGLE(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE),
        NEXT(KeyEvent.KEYCODE_MEDIA_NEXT),
        PREVIOUS(KeyEvent.KEYCODE_MEDIA_PREVIOUS),
    }

    /**
     * Sends [action] to the linked app, or to whatever was playing last. A linked app that isn't
     * running is woken with a media-button press, which most players (Spotify included) treat as
     * "resume".
     */
    fun send(context: Context, linked: String?, action: Action) {
        val c = controller(context, linked)
        if (c != null) {
            val tc = c.transportControls
            when (action) {
                Action.TOGGLE -> if (c.isPlaying()) tc.pause() else tc.play()
                Action.NEXT -> tc.skipToNext()
                Action.PREVIOUS -> tc.skipToPrevious()
            }
            return
        }
        if (linked != null) {
            // Linked app has no live session: press its media button directly.
            val key = if (action == Action.TOGGLE) KeyEvent.KEYCODE_MEDIA_PLAY else action.keyCode
            pressAppButton(context, linked, key)
            return
        }
        // No link: Android routes the key to the app that played media most recently.
        val audio = context.getSystemService(AudioManager::class.java)
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, action.keyCode))
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, action.keyCode))
    }

    private fun pressAppButton(context: Context, pkg: String, keyCode: Int) {
        listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP).forEach { a ->
            context.sendBroadcast(
                Intent(Intent.ACTION_MEDIA_BUTTON)
                    .setPackage(pkg)
                    .putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(a, keyCode)),
            )
        }
    }

    /** Opens the playing (or linked) app, through the lock if it applies. */
    fun openApp(context: Context, pkg: String?) {
        val intent = pkg?.let { context.packageManager.getLaunchIntentForPackage(it) } ?: return
        AppLauncher.startGuarded(context, intent)
    }
}
