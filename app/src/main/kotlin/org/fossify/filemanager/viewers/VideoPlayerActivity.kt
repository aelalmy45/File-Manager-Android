package org.fossify.filemanager.viewers

import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import org.fossify.commons.extensions.getProperPrimaryColor
import org.fossify.commons.extensions.toast
import org.fossify.filemanager.R
import org.fossify.filemanager.activities.SimpleActivity
import org.fossify.filemanager.activities.UiKit
import java.io.File
import java.util.Locale

/**
 * Plays one video with ExoPlayer (Media3), the player Ahmed chose: more formats and subtitle
 * support than the system player. The controls are ours, laid out like the approved mockup:
 * a big play button, a seek bar with both times, speed, 10 second jumps and the file details.
 */
class VideoPlayerActivity : SimpleActivity() {
    companion object {
        const val EXTRA_PATH = "extra_path"
        private val SPEEDS = floatArrayOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)
        private const val SKIP_MS = 10_000L
    }

    private var player: ExoPlayer? = null
    private lateinit var playerView: PlayerView
    private lateinit var seekBar: SeekBar
    private lateinit var positionView: TextView
    private lateinit var durationView: TextView
    private lateinit var playButton: TextView
    private lateinit var speedButton: TextView
    private lateinit var subtitleView: TextView
    private lateinit var footer: TextView

    private var smallButton: TextView? = null
    private lateinit var headerBar: LinearLayout
    private lateinit var bottomBar: LinearLayout
    private var controlsVisible = true
    private val hideControls = Runnable { setControlsVisible(false) }

    private val handler = Handler(Looper.getMainLooper())
    private var speedIndex = 2
    private var durationMs = 0L
    private var dragging = false

    private val ticker = object : Runnable {
        override fun run() {
            updateProgress()
            handler.postDelayed(this, 500)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val path = intent.getStringExtra(EXTRA_PATH).orEmpty()
        val file = File(path)
        if (path.isEmpty() || !file.isFile) {
            finish()
            return
        }

        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        buildScreen(file)
        startPlayback(file)
    }

    private fun buildScreen(file: File) {
        val root = FrameLayout(this).apply { setBackgroundColor(0xFF000000.toInt()) }

        playerView = PlayerView(this).apply {
            useController = false
            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
            setShutterBackgroundColor(0xFF000000.toInt())
        }
        root.addView(playerView, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(ViewerChrome.dp(this@VideoPlayerActivity, 10),
                ViewerChrome.statusBarHeight(this@VideoPlayerActivity) + ViewerChrome.dp(this@VideoPlayerActivity, 8),
                ViewerChrome.dp(this@VideoPlayerActivity, 12), ViewerChrome.dp(this@VideoPlayerActivity, 10))
            background = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0xCC000000.toInt(), 0x00000000)
            )
        }

        header.addView(ViewerChrome.iconButton(this, R.drawable.ic_viewer_back) { finish() }, LinearLayout.LayoutParams(
            ViewerChrome.dp(this, 40), ViewerChrome.dp(this, 40)
        ))

        val titles = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }
        titles.addView(UiKit.text(this, file.name, 15f, UiKit.TEXT, true).apply {
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
            gravity = Gravity.CENTER
        })
        subtitleView = UiKit.text(this, UiKit.humanSize(file.length()), 11.5f, 0xCCEEF0FA.toInt()).apply {
            gravity = Gravity.CENTER
        }
        titles.addView(subtitleView)
        header.addView(titles, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        header.addView(ViewerChrome.iconButton(this, R.drawable.ic_viewer_info) { showFileInfo() }, LinearLayout.LayoutParams(
            ViewerChrome.dp(this, 40), ViewerChrome.dp(this, 40)
        ))

        headerBar = header
        root.addView(header, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP
        ))

        playButton = ViewerChrome.roundButton(
            ctx = this,
            glyph = "\u25B6",
            sizeDp = 64,
            colors = intArrayOf(getProperPrimaryColor(), getProperPrimaryColor()),
            onClick = { togglePlay() }
        )
        root.addView(playButton, FrameLayout.LayoutParams(
            ViewerChrome.dp(this, 72), ViewerChrome.dp(this, 72), Gravity.CENTER
        ))

        bottomBar = buildBottomBar()
        root.addView(bottomBar, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM
        ))

        // a tap on the picture brings the controls back, a second tap hides them again
        root.setOnClickListener {
            if (controlsVisible) {
                setControlsVisible(false)
            } else {
                setControlsVisible(true)
                scheduleHide()
            }
        }

        setContentView(root)
        window.statusBarColor = 0xFF000000.toInt()
        window.navigationBarColor = 0xFF000000.toInt()
    }

    private fun buildBottomBar(): LinearLayout {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(ViewerChrome.dp(this@VideoPlayerActivity, 16), ViewerChrome.dp(this@VideoPlayerActivity, 10),
                ViewerChrome.dp(this@VideoPlayerActivity, 16), ViewerChrome.dp(this@VideoPlayerActivity, 18))
            background = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.BOTTOM_TOP,
                intArrayOf(0xE6000000.toInt(), 0x00000000)
            )
        }

        seekBar = SeekBar(this).apply {
            max = 1000
            ViewerChrome.tintSeekBar(this, getProperPrimaryColor())
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                    if (fromUser && durationMs > 0) {
                        positionView.text = formatTime(durationMs * progress / 1000)
                    }
                }

                override fun onStartTrackingTouch(seekBar: SeekBar) {
                    dragging = true
                }

                override fun onStopTrackingTouch(seekBar: SeekBar) {
                    dragging = false
                    if (durationMs > 0) {
                        player?.seekTo(durationMs * seekBar.progress / 1000)
                    }
                }
            })
        }
        bar.addView(seekBar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val times = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        positionView = UiKit.text(this, "00:00", 11.5f, UiKit.TEXT)
        durationView = UiKit.text(this, "00:00", 11.5f, UiKit.TEXT).apply { gravity = Gravity.END }
        times.addView(positionView, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        times.addView(durationView, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        bar.addView(times)

        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, ViewerChrome.dp(this@VideoPlayerActivity, 12), 0, 0)
        }

        speedButton = UiKit.text(this, "1.0\u00D7", 12f, UiKit.TEXT, true).apply {
            gravity = Gravity.CENTER
            setPadding(ViewerChrome.dp(this@VideoPlayerActivity, 12), ViewerChrome.dp(this@VideoPlayerActivity, 7),
                ViewerChrome.dp(this@VideoPlayerActivity, 12), ViewerChrome.dp(this@VideoPlayerActivity, 7))
            background = ViewerChrome.pill(this@VideoPlayerActivity, 18, 0xCC1A1F33.toInt())
            isClickable = true
            setOnClickListener { cycleSpeed() }
        }
        controls.addView(speedButton, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        controls.addView(skipButton(false), LinearLayout.LayoutParams(0, ViewerChrome.dp(this, 44), 1f))
        smallButton = playButtonSmall()
        controls.addView(smallButton, LinearLayout.LayoutParams(ViewerChrome.dp(this, 56), ViewerChrome.dp(this, 56)))
        controls.addView(skipButton(true), LinearLayout.LayoutParams(0, ViewerChrome.dp(this, 44), 1f))
        controls.addView(ViewerChrome.iconButton(this, R.drawable.ic_viewer_info) { showFileInfo() }, LinearLayout.LayoutParams(
            ViewerChrome.dp(this, 40), ViewerChrome.dp(this, 40)
        ))

        bar.addView(controls, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        footer = UiKit.text(this, "", 11f, 0x99EEF0FA.toInt()).apply { gravity = Gravity.CENTER }
        bar.addView(footer, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = ViewerChrome.dp(this@VideoPlayerActivity, 10) })

        return bar
    }

    private fun playButtonSmall(): TextView = UiKit.text(this, "\u25B6", 20f, 0xFFFFFFFF.toInt(), true).apply {
        gravity = Gravity.CENTER
        background = android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.OVAL
            setColor(getProperPrimaryColor())
        }
        isClickable = true
        setOnClickListener { togglePlay() }
    }

    private fun skipButton(forward: Boolean): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            isClickable = true
            setOnClickListener { skip(if (forward) SKIP_MS else -SKIP_MS) }
        }
        row.addView(android.widget.ImageView(this).apply {
            setImageResource(R.drawable.ic_viewer_rotate)
            setColorFilter(UiKit.TEXT)
            scaleX = if (forward) 1f else -1f
        }, LinearLayout.LayoutParams(ViewerChrome.dp(this, 20), ViewerChrome.dp(this, 20)))
        row.addView(UiKit.text(this, "10", 11f, UiKit.TEXT, true).apply {
            setPadding(ViewerChrome.dp(this@VideoPlayerActivity, 2), 0, 0, 0)
        })
        return row
    }

    private fun startPlayback(file: File) {
        val exoPlayer = ExoPlayer.Builder(this).build()
        player = exoPlayer
        playerView.player = exoPlayer
        exoPlayer.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                toast(R.string.viewer_playback_failed)
                finish()
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                updatePlayGlyph(isPlaying)
                if (isPlaying) {
                    scheduleHide()
                } else {
                    setControlsVisible(true)
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) {
                    durationMs = exoPlayer.duration.coerceAtLeast(0)
                    durationView.text = formatTime(durationMs)
                }
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.height > 0) {
                    subtitleView.text = "${videoSize.height}p \u00B7 ${UiKit.humanSize(file.length())}"
                }
            }
        })
        exoPlayer.setMediaItem(MediaItem.fromUri(Uri.fromFile(file)))
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
        updatePlayGlyph(true)
        footer.text = buildString {
            append(file.extension.uppercase(Locale.US))
            append(" \u00B7 ")
            append(UiKit.humanSize(file.length()))
        }
        handler.post(ticker)
    }

    private fun updatePlayGlyph(isPlaying: Boolean) {
        val glyph = if (isPlaying) "\u23F8" else "\u25B6"
        playButton.text = glyph
        smallButton?.text = glyph
    }

    /** Controls fade away a few seconds into playback and come back on a tap. */
    private fun scheduleHide() {
        handler.removeCallbacks(hideControls)
        if (player?.isPlaying == true) {
            handler.postDelayed(hideControls, 3000)
        }
    }

    private fun setControlsVisible(visible: Boolean) {
        controlsVisible = visible
        handler.removeCallbacks(hideControls)
        val alpha = if (visible) 1f else 0f
        arrayOf<View>(headerBar, bottomBar).forEach { bar ->
            bar.animate().alpha(alpha).setDuration(220).start()
            bar.visibility = if (visible) View.VISIBLE else View.GONE
        }

        // the big centre button only shows while paused or right after a tap
        val showCentre = visible || player?.isPlaying != true
        playButton.animate().alpha(if (showCentre) 1f else 0f).setDuration(220).start()
        playButton.visibility = if (showCentre) View.VISIBLE else View.GONE
    }

    private fun togglePlay() {
        val exoPlayer = player ?: return
        if (exoPlayer.isPlaying) {
            exoPlayer.pause()
            setControlsVisible(true)
        } else {
            exoPlayer.play()
            scheduleHide()
        }
    }

    private fun skip(offsetMs: Long) {
        val exoPlayer = player ?: return
        val target = (exoPlayer.currentPosition + offsetMs).coerceIn(0, durationMs.coerceAtLeast(0))
        exoPlayer.seekTo(target)
        updateProgress()
    }

    private fun cycleSpeed() {
        speedIndex = (speedIndex + 1) % SPEEDS.size
        val speed = SPEEDS[speedIndex]
        player?.setPlaybackSpeed(speed)
        speedButton.text = if (speed % 1f == 0f) {
            "${speed.toInt()}.0\u00D7"
        } else {
            String.format(Locale.US, "%.2f\u00D7", speed)
        }
    }

    private fun updateProgress() {
        val exoPlayer = player ?: return
        if (durationMs <= 0) {
            durationMs = exoPlayer.duration.coerceAtLeast(0)
            if (durationMs > 0) {
                durationView.text = formatTime(durationMs)
            }
        }
        if (!dragging && durationMs > 0) {
            seekBar.progress = (exoPlayer.currentPosition * 1000 / durationMs).toInt().coerceIn(0, 1000)
            positionView.text = formatTime(exoPlayer.currentPosition)
        }
    }

    private fun formatTime(millis: Long): String {
        val totalSeconds = (millis / 1000).coerceAtLeast(0)
        val minutes = totalSeconds / 60
        val seconds = totalSeconds % 60
        return String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }

    private fun showFileInfo() {
        org.fossify.commons.dialogs.PropertiesDialog(this, intent.getStringExtra(EXTRA_PATH).orEmpty(), false)
    }

    override fun onStop() {
        super.onStop()
        player?.pause()
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacks(ticker)
        playerView.player = null
        player?.release()
        player = null
    }
}
