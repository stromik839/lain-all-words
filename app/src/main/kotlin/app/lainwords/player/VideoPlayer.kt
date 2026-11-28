package app.lainwords.player

import android.content.Context
import android.graphics.Bitmap
import android.view.TextureView
import android.view.ViewGroup
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import app.lainwords.data.Settings
import app.lainwords.data.VideoOutput
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer
import org.videolan.libvlc.util.VLCVideoLayout
import java.io.File

/**
 * The episode's video, played by VLC: the files are 10-bit H.264 (hi10p), which the phone's own
 * decoders usually cannot play; VLC decodes them itself when the hardware cannot.
 *
 * Everything here is called on the main thread. The position is read many times a second and
 * smoothed between VLC's own updates.
 */
class VideoPlayer(context: Context, settings: Settings) {
    private val lib: LibVLC
    private val player: MediaPlayer
    private val main = Handler(Looper.getMainLooper())

    var lengthMs: Long = 0L
        private set
    var error: String? = null
        private set
    var ended: Boolean = false
        private set
    /** How many video outputs VLC has made: 0 while playing means the sound plays without a picture. */
    var voutCount: Int = 0
        private set

    private var started = false
    private var pendingSeek: Long? = null
    private var pauseWhenStarted = false
    private var rate = 1f

    // the smoothed clock: VLC's time and when it was read
    private var lastRaw = -1L
    private var lastRawAt = 0L
    private var seekTarget: Long? = null
    private var seekAt = 0L
    private var layout: VLCVideoLayout? = null

    init {
        val options = arrayListOf("--no-sub-autodetect-file")
        if (!settings.simpleVideo) {
            options += listOf("--audio-time-stretch", "--no-stats", "--file-caching=600")
            // 10-bit video (hi10p) is drawn by OpenGL: the plain Android output could not take it
            // ("Failed to adapt decoder format to display") and only the sound played
            options += when (settings.videoOutput) {
                VideoOutput.GL -> "--vout=gles2,android_display"
                VideoOutput.ANDROID -> "--vout=android_display,gles2"
            }
        }
        if (settings.fastDecoding && !settings.simpleVideo) {
            options += "--avcodec-skiploopfilter=4"
            options += "--avcodec-fast"
        }
        lib = LibVLC(context.applicationContext, options)
        player = MediaPlayer(lib)
        player.setEventListener { e ->
            when (e.type) {
                MediaPlayer.Event.Playing -> onStarted()
                MediaPlayer.Event.LengthChanged -> lengthMs = maxOf(lengthMs, player.length)
                MediaPlayer.Event.EndReached -> ended = true
                MediaPlayer.Event.EncounteredError -> error = "VLC не смог открыть видео"
                MediaPlayer.Event.Vout -> voutCount = e.voutCount
                else -> Unit
            }
        }
    }

    /** Opens [file]; the video starts at [startMs] and waits there unless [play]. */
    fun open(file: File, settings: Settings, startMs: Long, play: Boolean) {
        error = null
        ended = false
        started = false
        pendingSeek = startMs
        pauseWhenStarted = !play
        val media = Media(lib, Uri.fromFile(file))
        media.setHWDecoderEnabled(settings.hardwareDecoding, false)
        if (!settings.videoSubtitles) media.addOption(":no-spu")
        if (settings.audioOnly) media.addOption(":no-video")
        player.setMedia(media)
        media.release()
        rate = settings.speed
        player.setRate(rate)
        // VLC can only seek once it plays: it starts muted-short and is moved at once (see onStarted)
        player.play()
    }

    private fun onStarted() {
        lengthMs = maxOf(lengthMs, player.length)
        if (started) return
        started = true
        pendingSeek?.let { seekTo(it) }
        pendingSeek = null
        if (pauseWhenStarted) main.post { player.pause() }
    }

    fun attach(view: VLCVideoLayout) {
        if (layout === view) return
        detach()
        layout = view
        // a TextureView: drawn like any other view, so the rounded corners and overlays work
        player.attachViews(view, null, false, true)
    }

    fun detach() {
        if (layout != null) {
            runCatching { player.detachViews() }
            layout = null
        }
    }

    /** The picture on the screen right now (for a character's photo); null when there is none. */
    fun snapshot(): Bitmap? {
        fun find(v: View): TextureView? = when (v) {
            is TextureView -> v
            is ViewGroup -> (0 until v.childCount).firstNotNullOfOrNull { find(v.getChildAt(it)) }
            else -> null
        }
        val tv = layout?.let(::find) ?: return null
        if (!tv.isAvailable) return null
        return runCatching { tv.bitmap }.getOrNull()
    }

    val isPlaying: Boolean get() = runCatching { player.isPlaying }.getOrDefault(false)

    fun play() {
        if (ended) {
            ended = false
        }
        if (!started) pauseWhenStarted = false
        player.play()
    }

    fun pause() {
        if (!started) pauseWhenStarted = true
        if (player.isPlaying) player.pause()
    }

    fun seekTo(ms: Long) {
        val t = ms.coerceAtLeast(0)
        if (!started) {
            pendingSeek = t
            return
        }
        ended = false
        seekTarget = t
        seekAt = SystemClock.elapsedRealtime()
        lastRaw = t
        lastRawAt = seekAt
        player.setTime(t, false)
    }

    fun setSpeed(speed: Float) {
        rate = speed
        player.setRate(speed)
    }

    /**
     * Where the video is now, in ms. Between VLC's updates the time is moved on by the clock; right
     * after a jump the place jumped to is told until VLC catches up.
     */
    fun position(): Long {
        if (!started) return pendingSeek ?: 0L
        val now = SystemClock.elapsedRealtime()
        val raw = player.time
        val target = seekTarget
        if (target != null) {
            if (kotlin.math.abs(raw - target) < 2500 || now - seekAt > 2500) {
                seekTarget = null
            } else {
                return target + if (isPlaying) ((now - seekAt) * rate).toLong().coerceAtMost(1500) else 0
            }
        }
        if (raw != lastRaw) {
            lastRaw = raw
            lastRawAt = now
        }
        return if (isPlaying) lastRaw + ((now - lastRawAt) * rate).toLong().coerceIn(0, 500) else lastRaw
    }

    /** Lets go of VLC; the heavy part away from the screen's thread. */
    fun release() {
        detach()
        player.setEventListener(null)
        Thread {
            runCatching { player.stop() }
            runCatching { player.release() }
            runCatching { lib.release() }
        }.start()
    }

    companion object {
        fun newLayout(context: Context): VLCVideoLayout = VLCVideoLayout(context).apply {
            keepScreenOn = true
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
    }
}
