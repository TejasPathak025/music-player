package com.example.musicplayer

import android.app.*
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.Icon
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Binder
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.util.LruCache
import android.widget.Toast
import androidx.core.content.ContextCompat
import java.util.concurrent.Executors

object Art {
    private val cache = LruCache<String, Bitmap>(40)
    private val none = HashSet<String>()
    private val exec = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    fun get(uri: String): Bitmap? = cache.get(uri)
    fun has(uri: String): Boolean = none.contains(uri)

    fun load(ctx: Context, uri: String, done: (Bitmap?) -> Unit) {
        val c = cache.get(uri)
        if (c != null) { done(c); return }
        if (none.contains(uri)) { done(null); return }
        val app = ctx.applicationContext
        exec.execute {
            var bmp: Bitmap? = null
            try {
                val r = MediaMetadataRetriever()
                try {
                    r.setDataSource(app, Uri.parse(uri))
                    val b = r.embeddedPicture
                    if (b != null) {
                        val o = BitmapFactory.Options()
                        o.inJustDecodeBounds = true
                        BitmapFactory.decodeByteArray(b, 0, b.size, o)
                        var s = 1
                        while (o.outWidth / s > 600) s *= 2
                        val o2 = BitmapFactory.Options()
                        o2.inSampleSize = s
                        bmp = BitmapFactory.decodeByteArray(b, 0, b.size, o2)
                    }
                } finally {
                    r.release()
                }
            } catch (e: Exception) { }
            main.post {
                if (bmp != null) cache.put(uri, bmp) else none.add(uri)
                done(bmp)
            }
        }
    }
}

class PlaybackService : Service() {

    inner class LocalBinder : Binder() {
        val service: PlaybackService get() = this@PlaybackService
    }

    private val binder = LocalBinder()
    private val channelId = "playback"
    private val notifId = 1
    private var player: MediaPlayer? = null
    private lateinit var session: MediaSession
    private val handler = Handler(Looper.getMainLooper())
    private val sleepRunnable = Runnable { pause() }
    private var artUri: String? = null
    private var artBmp: Bitmap? = null

    val uris = ArrayList<Uri>()
    val names = ArrayList<String>()
    var index = -1
    var shuffle = false
    var repeat = 0 // 0 = off, 1 = all, 2 = one
    var sleepMinutes = 0
    var onChange: (() -> Unit)? = null

    val isPlaying: Boolean get() = player?.isPlaying == true
    val duration: Int get() = try { player?.duration ?: 0 } catch (e: Exception) { 0 }
    val position: Int get() = try { player?.currentPosition ?: 0 } catch (e: Exception) { 0 }
    val sessionId: Int get() = try { player?.audioSessionId ?: 0 } catch (e: Exception) { 0 }

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        if (change == AudioManager.AUDIOFOCUS_LOSS ||
            change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT
        ) {
            if (isPlaying) pause()
        }
    }

    private val noisy = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) {
            if (isPlaying) pause()
        }
    }

    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= 26) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(channelId, "Playback", NotificationManager.IMPORTANCE_LOW)
            )
        }
        session = MediaSession(this, "MusicPlayer")
        session.setFlags(
            MediaSession.FLAG_HANDLES_MEDIA_BUTTONS or MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS
        )
        session.setCallback(object : MediaSession.Callback() {
            override fun onPlay() { if (player == null) toggle() else if (!isPlaying) resume() }
            override fun onPause() { pause() }
            override fun onSkipToNext() { next() }
            override fun onSkipToPrevious() { prev() }
        })
        session.isActive = true
        ContextCompat.registerReceiver(
            this, noisy, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            "PREV" -> prev()
            "TOGGLE" -> toggle()
            "NEXT" -> next()
        }
        return START_NOT_STICKY
    }

    fun setQueue(u: List<Uri>, n: List<String>) {
        stopPlayer()
        uris.clear(); uris.addAll(u)
        names.clear(); names.addAll(n)
        index = -1
        stopForeground(STOP_FOREGROUND_REMOVE)
        getSystemService(NotificationManager::class.java).cancel(notifId)
        onChange?.invoke()
    }

    private fun requestFocus() {
        @Suppress("DEPRECATION")
        (getSystemService(Context.AUDIO_SERVICE) as AudioManager).requestAudioFocus(
            focusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN
        )
    }

    fun play(i: Int) {
        if (i < 0 || i >= uris.size) return
        stopPlayer()
        index = i
        requestFocus()
        val mp = MediaPlayer()
        try {
            mp.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK)
            mp.setDataSource(this, uris[i])
            mp.setOnCompletionListener {
                if (repeat == 2) {
                    play(index)
                } else {
                    val before = index
                    next()
                    if (index == before && !isPlaying) update()
                }
            }
            mp.prepare()
            mp.start()
            player = mp
        } catch (e: Exception) {
            mp.release()
            player = null
            Toast.makeText(this, "Cannot play this file", Toast.LENGTH_SHORT).show()
        }
        update()
    }

    fun toggle() {
        val p = player
        if (p == null) {
            if (uris.isNotEmpty()) play(if (index >= 0) index else 0)
        } else if (p.isPlaying) pause() else resume()
    }

    fun pause() { player?.pause(); update() }

    fun resume() {
        requestFocus()
        player?.start()
        update()
    }

    fun next() {
        if (uris.isEmpty()) return
        if (shuffle && uris.size > 1) {
            var r = index
            while (r == index) r = (0 until uris.size).random()
            play(r)
        } else if (index + 1 < uris.size) {
            play(index + 1)
        } else if (repeat == 1) {
            play(0)
        }
    }

    fun prev() {
        val p = player
        if ((p != null && position > 3000) || index <= 0) {
            player?.seekTo(0)
            update()
        } else {
            play(index - 1)
        }
    }

    fun seekTo(ms: Int) { player?.seekTo(ms) }

    fun setSleep(minutes: Int) {
        handler.removeCallbacks(sleepRunnable)
        sleepMinutes = minutes
        if (minutes > 0) handler.postDelayed(sleepRunnable, minutes * 60000L)
    }

    private fun stopPlayer() {
        player?.release()
        player = null
    }

    private fun curUri(): String? =
        if (index >= 0 && index < uris.size) uris[index].toString() else null

    private fun loadArt() {
        val u = curUri() ?: return
        if (u == artUri) return
        artUri = u
        artBmp = null
        Art.load(this, u) { b ->
            if (u == curUri() && b != null) {
                artBmp = b
                update()
            }
        }
    }

    private fun update() {
        val playing = isPlaying
        val title = if (index >= 0 && index < names.size) names[index] else "No song selected"
        val art = if (artUri == curUri()) artBmp else null

        val mb = MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, title)
        if (art != null) mb.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, art)
        session.setMetadata(mb.build())
        session.setPlaybackState(
            PlaybackState.Builder()
                .setActions(
                    PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or
                        PlaybackState.ACTION_PLAY_PAUSE or
                        PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS
                )
                .setState(
                    if (playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
                    position.toLong(), 1f
                )
                .build()
        )
        if (player != null) showNotification(title, playing, art)
        onChange?.invoke()
        loadArt()
    }

    private fun showNotification(title: String, playing: Boolean, art: Bitmap?) {
        val b = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, channelId)
        else Notification.Builder(this)
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        b.setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(title)
            .setContentIntent(open)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOnlyAlertOnce(true)
            .setOngoing(playing)
            .addAction(action(android.R.drawable.ic_media_previous, "Prev", "PREV"))
            .addAction(
                action(
                    if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                    if (playing) "Pause" else "Play", "TOGGLE"
                )
            )
            .addAction(action(android.R.drawable.ic_media_next, "Next", "NEXT"))
            .setStyle(
                Notification.MediaStyle()
                    .setMediaSession(session.sessionToken)
                    .setShowActionsInCompactView(0, 1, 2)
            )
        if (art != null) b.setLargeIcon(art)
        val n = b.build()
        val nm = getSystemService(NotificationManager::class.java)
        if (playing) {
            try {
                if (Build.VERSION.SDK_INT >= 29) {
                    startForeground(notifId, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
                } else {
                    startForeground(notifId, n)
                }
            } catch (e: Exception) {
                nm.notify(notifId, n)
            }
        } else {
            stopForeground(STOP_FOREGROUND_DETACH)
            nm.notify(notifId, n)
        }
    }

    private fun action(icon: Int, label: String, act: String): Notification.Action {
        val pi = PendingIntent.getService(
            this, 0, Intent(this, PlaybackService::class.java).setAction(act),
            PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Action.Builder(Icon.createWithResource(this, icon), label, pi).build()
    }

    override fun onDestroy() {
        handler.removeCallbacks(sleepRunnable)
        try { unregisterReceiver(noisy) } catch (e: Exception) { }
        stopPlayer()
        session.release()
        super.onDestroy()
    }
}
