package app.luma.gallery.data

import android.content.ContentResolver
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import java.io.File
import java.nio.ByteBuffer

/** «Recortar vídeo» rules (pure, tested): the part kept must last at least [MIN_MS] and fit in the video. */
object TrimRules {
    const val MIN_MS = 1_000L

    /** [start]..[end] put inside 0..[duration] and at least [MIN_MS] long (or the whole video when it is shorter). */
    fun clamp(start: Long, end: Long, duration: Long): Pair<Long, Long> {
        if (duration <= MIN_MS) return 0L to duration
        val s = start.coerceIn(0, duration - MIN_MS)
        val e = end.coerceIn(s + MIN_MS, duration)
        return s to e
    }

    /** True when the range is the whole video (nothing to cut). */
    fun whole(start: Long, end: Long, duration: Long) = start <= 0 && end >= duration
}

/**
 * Cuts a video without re-encoding (MediaExtractor → MediaMuxer): every track from the key frame at or before the
 * start up to the end, so the result can begin a little earlier than asked. Writes to [target] (MP4).
 */
object VideoCutter {
    fun cut(resolver: ContentResolver, source: Uri, startMs: Long, endMs: Long, target: File): Boolean = runCatching {
        val extractor = MediaExtractor()
        resolver.openFileDescriptor(source, "r")!!.use { fd -> extractor.setDataSource(fd.fileDescriptor) }
        val muxer = MediaMuxer(target.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        try {
            val tracks = HashMap<Int, Int>()
            var size = 256 * 1024
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                if (!mime.startsWith("video/") && !mime.startsWith("audio/")) continue
                extractor.selectTrack(i); tracks[i] = muxer.addTrack(format)
                if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) size = maxOf(size, format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE))
            }
            if (tracks.isEmpty()) return false
            runCatching {
                val r = android.media.MediaMetadataRetriever()
                resolver.openFileDescriptor(source, "r")!!.use { fd -> r.setDataSource(fd.fileDescriptor) }
                r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull()?.let(muxer::setOrientationHint)
                r.release()
            }
            muxer.start()
            extractor.seekTo(startMs * 1000, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            val first = extractor.sampleTime
            val buffer = ByteBuffer.allocate(size)
            val info = MediaCodec.BufferInfo()
            while (true) {
                info.size = extractor.readSampleData(buffer, 0)
                if (info.size < 0 || extractor.sampleTime > endMs * 1000) break
                info.offset = 0
                info.presentationTimeUs = (extractor.sampleTime - first).coerceAtLeast(0)
                info.flags = if (extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
                tracks[extractor.sampleTrackIndex]?.let { muxer.writeSampleData(it, buffer, info) }
                extractor.advance()
            }
            muxer.stop()
            true
        } finally { runCatching { muxer.release() }; extractor.release() }
    }.getOrDefault(false)
}
