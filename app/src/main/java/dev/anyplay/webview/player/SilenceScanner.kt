package dev.anyplay.webview.player

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.nio.ByteOrder
import java.util.concurrent.Executors

/** Only skip complete quiet runs. Leave a margin on both sides of speech. */
internal class QuietRun {
    private var start = -1L
    fun sample(us: Long, quiet: Boolean): LongRange? {
        if (quiet) {
            if (start < 0) start = us
            return null
        }
        val from = start
        start = -1
        return if (from >= 0 && us-from >= 800_000) (from+150_000)..(us-180_000) else null
    }
}

/** Decode a bounded lookahead of a local audio stream. Seeking mpv keeps video and subtitles in sync. */
internal class SilenceScanner(context: Context, uri: Uri, track: Int, start: Double, failed: () -> Unit) {
    private val executor = Executors.newSingleThreadExecutor()
    @Volatile private var position = (start * 1e6).toLong()
    private val gaps = java.util.concurrent.ConcurrentLinkedQueue<LongRange>()

    init {
        executor.execute {
            val source = MediaExtractor()
            try {
                source.setDataSource(context,uri,null)
                val index = (0 until source.trackCount).filter {
                    source.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
                }[track]
                source.selectTrack(index)
                val format = source.getTrackFormat(index)
                val decoder = MediaCodec.createDecoderByType(checkNotNull(format.getString(MediaFormat.KEY_MIME)))
                try {
                    decoder.configure(format,null,null,0)
                    decoder.start()
                    scan(source,decoder)
                } finally { decoder.release() }
            } catch (_: Exception) {
                if (!executor.isShutdown) failed()
            } finally { source.release() }
        }
    }

    fun close() { executor.shutdownNow() }
    fun target(seconds: Double): Double? {
        position = (seconds * 1e6).toLong()
        while (true) {
            val run = gaps.peek() ?: return null
            if (position < run.first) return null
            gaps.poll()
            if (run.last-position > 150_000) return run.last/1e6
        }
    }

    private fun scan(source: MediaExtractor, decoder: MediaCodec) {
        val info = MediaCodec.BufferInfo()
        var run = QuietRun()
        var cursor = Long.MIN_VALUE
        var ended = false
        var sentEnd = false
        while (!executor.isShutdown) {
            val now = position
            if (cursor == Long.MIN_VALUE || (!ended && now > cursor+2_000_000) || now < cursor-22_000_000) {
                source.seekTo(now,MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                decoder.flush()
                gaps.clear()
                run = QuietRun()
                cursor = now
                sentEnd = false
                ended = false
            }
            if (ended || cursor > now+20_000_000) {
                Thread.sleep(200)
                continue
            }
            if (!sentEnd) {
                val i = decoder.dequeueInputBuffer(5000)
                if (i >= 0) {
                    val size = source.readSampleData(checkNotNull(decoder.getInputBuffer(i)),0)
                    sentEnd = size < 0
                    decoder.queueInputBuffer(i,0,size.coerceAtLeast(0),source.sampleTime.coerceAtLeast(0),
                        if (sentEnd) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                    if (!sentEnd) source.advance()
                }
            }
            val i = decoder.dequeueOutputBuffer(info,5000)
            if (i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                val format = decoder.outputFormat
                if (format.containsKey(MediaFormat.KEY_PCM_ENCODING))
                    require(format.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_16BIT)
            }
            if (i < 0) continue
            ended = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
            if (info.size > 0) {
                val samples = checkNotNull(decoder.getOutputBuffer(i)).order(ByteOrder.nativeOrder()).asShortBuffer()
                var quiet = true
                while (samples.hasRemaining()) {
                    if (samples.get().toInt() !in -160..160) { quiet = false; break }
                }
                cursor = info.presentationTimeUs
                run.sample(cursor,quiet)?.let { gaps.add(it) }
            }
            decoder.releaseOutputBuffer(i,false)
        }
    }
}
