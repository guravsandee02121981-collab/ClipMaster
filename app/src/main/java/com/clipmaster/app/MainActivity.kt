package com.clipmaster.app

import android.app.Activity
import android.app.AlertDialog
import android.content.ContentValues
import android.content.Intent
import android.media.MediaCodec
import android.media.MediaPlayer
import android.media.MediaMetadataRetriever
import android.graphics.Bitmap
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.view.Gravity
import android.view.Surface
import android.view.TextureView
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONObject
import java.nio.ByteBuffer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread

class MainActivity : Activity() {
    private lateinit var video: TextureView
    private var mediaPlayer: MediaPlayer? = null
    private var videoSurface: Surface? = null
    private lateinit var youtubePreview: WebView
    private lateinit var status: TextView
    private lateinit var captionOverlay: TextView
    private lateinit var aiBackendUrl: EditText
    private val captionLines = mutableListOf<Triple<Long, Long, String>>()
    private var sourceUri: Uri? = null
    private var startMs = 0L
    private var endMs = 0L
    private var durationMs = 0L

    private val pickVideo = 1001

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildScreen()
    }

    private fun buildScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 28, 20, 20)
            setBackgroundColor(0xFF10131B.toInt())
        }
        fun label(text: String, size: Float, color: Int = 0xFFFFFFFF.toInt()) =
            TextView(this).apply { this.text = text; textSize = size; setTextColor(color) }
        val heading = label("ClipMaster", 28f).apply { gravity = Gravity.CENTER }
        val subtitle = label("Quick video clips • simple editing", 14f, 0xFFB9C2D0.toInt()).apply {
            gravity = Gravity.CENTER
        }
        video = TextureView(this).apply {
            setBackgroundColor(0xFF000000.toInt())
            isOpaque = true
            setOnClickListener {
                mediaPlayer?.let { player ->
                    if (player.isPlaying) player.pause() else player.start()
                }
            }
        }
        youtubePreview = WebView(this).apply {
            setBackgroundColor(0xFF000000.toInt())
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            webChromeClient = WebChromeClient()
            webViewClient = WebViewClient()
            visibility = ViewGroup.GONE
        }
        captionOverlay = label("", 18f).apply {
            gravity = Gravity.CENTER
            setPadding(12, 8, 12, 8)
            setBackgroundColor(0x99000000.toInt())
            visibility = ViewGroup.GONE
        }
        val previewFrame = FrameLayout(this).apply {
            addView(video, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            ))
            addView(youtubePreview, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            ))
            addView(captionOverlay, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            ).apply { setMargins(12, 0, 12, 24) })
        }
        status = label("Choose a video from your phone to get started.", 14f, 0xFFD7DEEA.toInt())
        val import = Button(this).apply { text = "Import phone video"; setOnClickListener { openPicker() } }
        val youtubeUrl = EditText(this).apply {
            hint = "Paste a YouTube link to preview here"
            setHintTextColor(0xFF8993A3.toInt())
            setTextColor(0xFFFFFFFF.toInt())
            setSingleLine(true)
        }
        val openYoutube = Button(this).apply {
            text = "Preview YouTube here"
            setOnClickListener {
                val videoId = extractYouTubeId(youtubeUrl.text.toString().trim())
                if (videoId != null) {
                    video.visibility = ViewGroup.GONE
                    youtubePreview.visibility = ViewGroup.VISIBLE
                    val html = """
                        <!doctype html><html><body style="margin:0;background:#000;">
                        <iframe width="100%" height="100%" style="position:absolute;inset:0;border:0"
                        src="https://www.youtube.com/embed/$videoId?playsinline=1&rel=0"
                        title="YouTube video player" frameborder="0"
                        allow="accelerometer; autoplay; clipboard-write; encrypted-media; gyroscope; picture-in-picture; web-share"
                        allowfullscreen></iframe></body></html>
                    """.trimIndent()
                    youtubePreview.loadDataWithBaseURL("https://www.youtube.com", html, "text/html", "UTF-8", null)
                    status.text = "YouTube preview loaded. Playback depends on the video's embed settings."
                } else {
                    Toast.makeText(this@MainActivity, "Enter a valid YouTube video link.", Toast.LENGTH_SHORT).show()
                }
            }
        }
        val markStart = Button(this).apply {
            text = "Set clip start here"
            setOnClickListener {
                startMs = (mediaPlayer?.currentPosition ?: 0).toLong()
                status.text = "Start: ${formatTime(startMs)}"
            }
        }
        val markEnd = Button(this).apply {
            text = "Set clip end here"
            setOnClickListener {
                endMs = (mediaPlayer?.currentPosition ?: 0).toLong()
                status.text = "Clip: ${formatTime(startMs)} → ${formatTime(endMs)}"
            }
        }
        val export = Button(this).apply {
            text = "Export trimmed clip"
            setOnClickListener { exportClip() }
        }
        val highlights = Button(this).apply {
            text = "Find highlight moments"
            setOnClickListener { findHighlights() }
        }
        aiBackendUrl = EditText(this).apply {
            hint = "Your secure AI backend URL (https://.../analyze)"
            setHintTextColor(0xFF8993A3.toInt())
            setTextColor(0xFFFFFFFF.toInt())
            setSingleLine(true)
            setText(getSharedPreferences("clipmaster", MODE_PRIVATE).getString("ai_backend_url", ""))
        }
        val aiHighlights = Button(this).apply {
            text = "AI find viral moments (online)"
            setOnClickListener { findHighlightsWithAi() }
        }
                val captions = Button(this).apply {
            text = "Add caption at current time"
            setOnClickListener { addCaption() }
        }
        val exportCaptions = Button(this).apply {
            text = "Export subtitles (.SRT)"
            setOnClickListener { exportCaptions() }
        }
        listOf(heading, subtitle).forEach { root.addView(it) }
        root.addView(previewFrame, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(220)
        ).apply { topMargin = 18; bottomMargin = 12 })
        listOf(import, youtubeUrl, openYoutube, markStart, markEnd, export, highlights, aiBackendUrl, aiHighlights, captions, exportCaptions, status).forEach {
            root.addView(it, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = 6 })
        }
        val scroll = android.widget.ScrollView(this).apply {
            isFillViewport = true
            setBackgroundColor(0xFF10131B.toInt())
            addView(root, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        setContentView(scroll)
    }

    private fun extractYouTubeId(link: String): String? {
        return try {
            val uri = Uri.parse(link)
            val host = uri.host?.lowercase(Locale.US) ?: return null
            val id = when {
                host == "youtu.be" -> uri.lastPathSegment
                host == "youtube.com" || host == "www.youtube.com" || host == "m.youtube.com" -> {
                    when {
                        uri.path == "/watch" -> uri.getQueryParameter("v")
                        uri.pathSegments.firstOrNull() == "shorts" -> uri.pathSegments.getOrNull(1)
                        uri.pathSegments.firstOrNull() == "embed" -> uri.pathSegments.getOrNull(1)
                        else -> null
                    }
                }
                else -> null
            }
            id?.takeIf { it.matches(Regex("[A-Za-z0-9_-]{11}")) }
        } catch (_: Exception) { null }
    }

    private fun openPicker() {
        video.visibility = ViewGroup.VISIBLE
        youtubePreview.visibility = ViewGroup.GONE
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "video/*"
        }
        startActivityForResult(intent, pickVideo)
    }

    @Deprecated("Legacy callback retained for broad Android compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == pickVideo && resultCode == Activity.RESULT_OK) {
            data?.data?.let { uri ->
                sourceUri = uri
                youtubePreview.visibility = ViewGroup.GONE
                video.visibility = ViewGroup.VISIBLE
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                prepareVideo(uri)
            }
        }
    }


    private fun prepareVideo(uri: Uri) {
        try {
            mediaPlayer?.release()
            mediaPlayer = null
            videoSurface?.release()
            videoSurface = null

            val startPlayer = {
                val texture = video.surfaceTexture
                if (texture != null) {
                    val surface = Surface(texture)
                    videoSurface = surface
                    val player = MediaPlayer()
                    mediaPlayer = player
                    player.setDataSource(this, uri)
                    player.setSurface(surface)
                    player.setOnPreparedListener { mp ->
                        durationMs = mp.duration.toLong()
                        endMs = durationMs
                        mp.isLooping = false
                        mp.start()
                        status.text = "Loaded video • ${formatTime(durationMs)}. Tap preview to pause or play."
                    }
                    player.setOnErrorListener { _, what, extra ->
                        status.text = "Preview playback error ($what/$extra)."
                        true
                    }
                    player.setOnCompletionListener { status.text = "Video finished • tap preview to replay." }
                    player.prepareAsync()
                }
            }
            if (video.isAvailable) {
                startPlayer()
            } else {
                video.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    override fun onSurfaceTextureAvailable(surface: android.graphics.SurfaceTexture, width: Int, height: Int) {
                        startPlayer()
                    }
                    override fun onSurfaceTextureSizeChanged(surface: android.graphics.SurfaceTexture, width: Int, height: Int) {}
                    override fun onSurfaceTextureDestroyed(surface: android.graphics.SurfaceTexture): Boolean {
                        mediaPlayer?.setSurface(null)
                        videoSurface?.release()
                        videoSurface = null
                        return true
                    }
                    override fun onSurfaceTextureUpdated(surface: android.graphics.SurfaceTexture) {}
                }
            }
        } catch (e: Exception) {
            status.text = "Could not start video preview: ${e.message}"
        }
    }

    override fun onDestroy() {
        mediaPlayer?.release()
        mediaPlayer = null
        videoSurface?.release()
        videoSurface = null
        super.onDestroy()
    }

    private fun findHighlights() {
        val uri = sourceUri
        if (uri == null || durationMs < 5000L) {
            Toast.makeText(this, "Import a local video at least 5 seconds long first.", Toast.LENGTH_SHORT).show()
            return
        }
        status.text = "Scanning for visually active moments..."
        thread {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(this, uri)
                val scores = mutableListOf<Pair<Long, Double>>()
                var previous: Bitmap? = null
                var time = 1000L
                while (time < durationMs - 1000L) {
                    val frame = retriever.getFrameAtTime(time * 1000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    if (frame != null) {
                        val small = Bitmap.createScaledBitmap(frame, 32, 18, true)
                        if (small !== frame) frame.recycle()
                        val old = previous
                        if (old != null) {
                            var diff = 0.0
                            var count = 0
                            for (y in 0 until 18 step 2) for (x in 0 until 32 step 2) {
                                val a = old.getPixel(x, y)
                                val b = small.getPixel(x, y)
                                diff += (kotlin.math.abs(((a shr 16) and 255) - ((b shr 16) and 255)) + kotlin.math.abs(((a shr 8) and 255) - ((b shr 8) and 255)) + kotlin.math.abs((a and 255) - (b and 255))) / 765.0
                                count++
                            }
                            scores.add(time to diff / count)
                            old.recycle()
                        }
                        previous = small
                    }
                    time += 2000L
                }
                previous?.recycle()
                val picks = mutableListOf<Pair<Long, Double>>()
                for (candidate in scores.sortedByDescending { it.second }) {
                    if (picks.size == 3) break
                    if (picks.none { kotlin.math.abs(it.first - candidate.first) < 10000L }) picks.add(candidate)
                }
                picks.sortBy { it.first }
                runOnUiThread {
                    if (picks.isEmpty()) { status.text = "No highlight suggestions found."; return@runOnUiThread }
                    val labels = picks.mapIndexed { index, item ->
                        val from = (item.first - 4000L).coerceAtLeast(0L)
                        val to = (from + 8000L).coerceAtMost(durationMs)
                        "Moment " + (index + 1) + ": " + formatTime(from) + " - " + formatTime(to)
                    }.toTypedArray()
                    AlertDialog.Builder(this).setTitle("Suggested highlight clips")
                        .setItems(labels) { _, which ->
                            startMs = (picks[which].first - 4000L).coerceAtLeast(0L)
                            endMs = (startMs + 8000L).coerceAtMost(durationMs)
                            status.text = "Highlight selected. Tap Export trimmed clip to save it."
                        }.setPositiveButton("Close", null).show()
                }
            } catch (e: Exception) {
                runOnUiThread { status.text = "Highlight scan failed: " + e.message }
            } finally {
                try { retriever.release() } catch (_: Exception) {}
            }
        }
    }
    private fun findHighlightsWithAi() {
        val uri = sourceUri
        if (uri == null || durationMs < 5000L) {
            Toast.makeText(this, "Import a local phone video first.", Toast.LENGTH_SHORT).show()
            return
        }
        val endpoint = aiBackendUrl.text.toString().trim().trimEnd('/')
        if (!endpoint.startsWith("https://") || !endpoint.endsWith("/analyze")) {
            Toast.makeText(this, "Enter your secure HTTPS backend URL ending in /analyze.", Toast.LENGTH_LONG).show()
            return
        }
        getSharedPreferences("clipmaster", MODE_PRIVATE).edit().putString("ai_backend_url", endpoint).apply()
        status.text = "Uploading video securely for AI analysis..."
        val mimeType = contentResolver.getType(uri) ?: "video/mp4"
        thread {
            var connection: HttpURLConnection? = null
            try {
                val boundary = "ClipMaster-" + System.currentTimeMillis()
                connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 30000
                    readTimeout = 180000
                    doOutput = true
                    setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
                    setRequestProperty("Accept", "application/json")
                    setChunkedStreamingMode(0)
                }
                connection.outputStream.use { output ->
                    val header = "--$boundary\r\nContent-Disposition: form-data; name=\"video\"; filename=\"clipmaster-video.mp4\"\r\nContent-Type: video/mp4\r\n\r\n"
                    output.write(header.toByteArray(Charsets.UTF_8))
                    contentResolver.openInputStream(uri)!!.use { input -> input.copyTo(output, 64 * 1024) }
                    output.write("\r\n--$boundary--\r\n".toByteArray(Charsets.UTF_8))
                }
                val code = connection.responseCode
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                val body = stream?.bufferedReader()?.use { it.readText() } ?: "{}"
                if (code !in 200..299) throw Exception(JSONObject(body).optString("error", "AI backend error ($code)"))
                val json = JSONObject(body)
                val array = json.optJSONArray("highlights") ?: org.json.JSONArray()
                val results = mutableListOf<Triple<Long, Long, String>>()
                for (i in 0 until array.length()) {
                    val item = array.getJSONObject(i)
                    val from = (item.optDouble("start", 0.0) * 1000).toLong().coerceIn(0L, durationMs)
                    val to = (item.optDouble("end", 0.0) * 1000).toLong().coerceIn(0L, durationMs)
                    if (to > from) {
                        val title = item.optString("title", "Highlight")
                        val reason = item.optString("reason", "AI-selected moment")
                        results.add(Triple(from, to, "$title — $reason"))
                    }
                }
                runOnUiThread {
                    if (results.isEmpty()) { status.text = "AI couldn't find a strong highlight in this video."; return@runOnUiThread }
                    val labels = results.mapIndexed { index, item ->
                        "${index + 1}. ${formatTime(item.first)}–${formatTime(item.second)}  ${item.third}"
                    }.toTypedArray()
                    AlertDialog.Builder(this).setTitle("AI highlight suggestions")
                        .setItems(labels) { _, which ->
                            startMs = results[which].first
                            endMs = results[which].second
                            status.text = "AI highlight selected. Tap Export trimmed clip to save it."
                        }.setPositiveButton("Close", null).show()
                }
            } catch (e: Exception) {
                runOnUiThread { status.text = "AI analysis failed: ${e.message}" }
            } finally {
                connection?.disconnect()
            }
        }
    }
    private fun addCaption() {
        if (sourceUri == null || durationMs <= 0L) {
            Toast.makeText(this, "Import and play a phone video first.", Toast.LENGTH_SHORT).show()
            return
        }
        val input = EditText(this).apply {
            hint = "Type the subtitle for this moment"
            minLines = 2
        }
        AlertDialog.Builder(this)
            .setTitle("Add subtitle")
            .setView(input)
            .setPositiveButton("Add") { _, _ ->
                val text = input.text.toString().trim()
                if (text.isNotEmpty()) {
                    val from = (mediaPlayer?.currentPosition ?: 0).toLong()
                    val to = (from + 3000L).coerceAtMost(durationMs)
                    if (to > from) {
                        captionLines.add(Triple(from, to, text))
                        captionOverlay.text = text
                        captionOverlay.visibility = ViewGroup.VISIBLE
                        status.text = "Caption added at ${formatTime(from)} • ${captionLines.size} total"
                    }
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun exportCaptions() {
        if (captionLines.isEmpty()) {
            Toast.makeText(this, "Add at least one caption first.", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME,
                    "ClipMaster_subtitles_${System.currentTimeMillis()}.srt")
                put(MediaStore.MediaColumns.MIME_TYPE, "application/x-subrip")
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/ClipMaster")
            }
            val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw Exception("Could not create subtitle file.")
            val srt = captionLines.sortedBy { it.first }.mapIndexed { index, item ->
                (index + 1).toString() + "\n" + formatSrtTime(item.first) + " --> " +
                    formatSrtTime(item.second) + "\n" + item.third + "\n"
            }.joinToString("\n")
            contentResolver.openOutputStream(uri)!!.bufferedWriter().use { it.write(srt) }
            status.text = "Subtitles saved in Downloads/ClipMaster"
            Toast.makeText(this, "Subtitle file exported!", Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            status.text = "Subtitle export failed: ${e.message}"
        }
    }

    private fun formatSrtTime(ms: Long): String {
        val hours = ms / 3_600_000
        val minutes = (ms / 60_000) % 60
        val seconds = (ms / 1_000) % 60
        val millis = ms % 1_000
        return String.format(Locale.US, "%02d:%02d:%02d,%03d", hours, minutes, seconds, millis)
    }

    private fun exportClip() {
        val uri = sourceUri
        if (uri == null) {
            Toast.makeText(this, "Import a video first.", Toast.LENGTH_SHORT).show()
            return
        }
        val from = startMs
        val to = if (endMs > from) endMs else durationMs
        if (to <= from) {
            Toast.makeText(this, "Set an end point after the start point.", Toast.LENGTH_SHORT).show()
            return
        }
        status.text = "Exporting clip…"
        thread {
            try {
                val input = cacheDir.resolve("clipmaster-input.mp4")
                contentResolver.openInputStream(uri)!!.use { source ->
                    input.outputStream().use { target -> source.copyTo(target) }
                }
                val output = File(cacheDir, "clipmaster-${System.currentTimeMillis()}.mp4")
                trimMp4(input, output, from * 1000, to * 1000)
                val values = ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME,
                        "ClipMaster_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}.mp4")
                    put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                    put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/ClipMaster")
                }
                val saved = contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                    ?: throw Exception("Could not create output video.")
                contentResolver.openOutputStream(saved)!!.use { sink -> output.inputStream().use { it.copyTo(sink) } }
                runOnUiThread { status.text = "Saved trimmed video in Movies/ClipMaster"; Toast.makeText(this, "Export complete!", Toast.LENGTH_LONG).show() }
            } catch (e: Exception) {
                runOnUiThread { status.text = "Export failed: ${e.message}"; Toast.makeText(this, "Could not export this video.", Toast.LENGTH_LONG).show() }
            }
        }
    }

    private fun trimMp4(input: File, output: File, startUs: Long, endUs: Long) {
        val extractor = MediaExtractor()
        extractor.setDataSource(input.absolutePath)
        val muxer = MediaMuxer(output.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        val trackMap = HashMap<Int, Int>()
        for (i in 0 until extractor.trackCount) {
            val format = extractor.getTrackFormat(i)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
            if (mime.startsWith("video/") || mime.startsWith("audio/")) {
                extractor.selectTrack(i)
                trackMap[i] = muxer.addTrack(format)
            }
        }
        if (trackMap.isEmpty()) throw Exception("No audio/video tracks found.")
        muxer.start()
        val buffer = ByteBuffer.allocate(4 * 1024 * 1024)
        val info = MediaCodec.BufferInfo()
        extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
        val baseTimeUs = extractor.sampleTime.coerceAtLeast(0L)
        while (true) {
            buffer.clear()
            val size = extractor.readSampleData(buffer, 0)
            if (size < 0) break
            val sourceTrack = extractor.sampleTrackIndex
            val time = extractor.sampleTime
            val outputTrack = trackMap[sourceTrack]
            if (time > endUs) break
            if (outputTrack != null && time >= baseTimeUs) {
                info.offset = 0
                info.size = size
                info.presentationTimeUs = time - baseTimeUs
                info.flags = extractor.sampleFlags
                muxer.writeSampleData(outputTrack, buffer, info)
            }
            if (!extractor.advance()) break
        }
        muxer.stop()
        muxer.release()
        extractor.release()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun formatTime(ms: Long): String =
        String.format(Locale.US, "%02d:%02d", ms / 60000, (ms / 1000) % 60)
}
