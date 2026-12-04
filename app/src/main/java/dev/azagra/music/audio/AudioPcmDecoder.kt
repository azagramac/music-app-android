package dev.azagra.music.audio

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.util.Log
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Shared streaming PCM decoder used by background audio analysis (Phase 3 loudness / true-peak
 * and Phase 4 real quality analysis).
 *
 * Uses Android's [MediaExtractor] + [MediaCodec] pipeline (native FLAC, ALAC, MP3, AAC, Opus,
 * Vorbis, and raw WAV on API 33+), delivering interleaved floating-point PCM chunks without
 * loading full tracks into memory.
 */
object AudioPcmDecoder {
    private const val TAG = "AudioPcmDecoder"
    private const val TIMEOUT_US = 10_000L

    data class DecodedStreamInfo(
        val sampleRateHz: Int,
        val channelCount: Int,
        val pcmEncoding: Int,
        val durationUs: Long,
    )

    /**
     * Decodes a local audio track (via [filePath] or [contentUri]) into interleaved float PCM
     * chunks in `[-1.0, +1.0]` and invokes [onChunk] for each decoded buffer.
     *
     * @param startUs Optional start seek position in microseconds (0 for full-track loudness scan).
     * @param maxDurationUs Optional maximum duration to decode in microseconds (0 = full track).
     * @param isCancelled Cooperative cancellation check polled on every codec iteration.
     * @return [DecodedStreamInfo] on success, or `null` if the source cannot be decoded.
     */
    fun decodeToFloatChunks(
        context: Context,
        filePath: String?,
        contentUri: Uri?,
        startUs: Long = 0L,
        maxDurationUs: Long = 0L,
        isCancelled: () -> Boolean = { false },
        onStreamOpened: (DecodedStreamInfo) -> Unit = {},
        onChunk: (samples: FloatArray, frameCount: Int, sampleRateHz: Int, channelCount: Int, pcmEncoding: Int, rawBuffer: ByteBuffer?) -> Unit,
    ): DecodedStreamInfo? {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            val file = filePath?.takeIf { it.isNotBlank() }?.let(::File)?.takeIf { it.exists() && it.canRead() }
            if (file != null) {
                extractor.setDataSource(file.absolutePath)
            } else if (contentUri != null && contentUri != Uri.EMPTY) {
                extractor.setDataSource(context, contentUri, null)
            } else {
                return null
            }

            var audioTrackIndex = -1
            var inputFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    inputFormat = fmt
                    break
                }
            }
            if (audioTrackIndex < 0 || inputFormat == null) return null

            extractor.selectTrack(audioTrackIndex)
            if (startUs > 0L) {
                extractor.seekTo(startUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
            }

            val mime = inputFormat.getString(MediaFormat.KEY_MIME) ?: return null
            var sampleRate = inputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channelCount = inputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 8)
            var pcmEncoding = if (inputFormat.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                inputFormat.getInteger(MediaFormat.KEY_PCM_ENCODING)
            } else {
                AudioFormat.ENCODING_PCM_16BIT
            }
            val durationUs = if (inputFormat.containsKey(MediaFormat.KEY_DURATION)) {
                inputFormat.getLong(MediaFormat.KEY_DURATION)
            } else {
                0L
            }

            val initialInfo = DecodedStreamInfo(sampleRate, channelCount, pcmEncoding, durationUs)
            onStreamOpened(initialInfo)

            val maxFrames = if (maxDurationUs > 0L) {
                ((maxDurationUs / 1_000_000.0) * sampleRate).toLong().coerceAtLeast(1L)
            } else {
                Long.MAX_VALUE
            }

            // Fast path for raw uncompressed PCM (WAV/AIFF)
            if (mime.equals(MediaFormat.MIMETYPE_AUDIO_RAW, ignoreCase = true)) {
                val readBuf = ByteBuffer.allocateDirect(65_536).order(ByteOrder.LITTLE_ENDIAN)
                var floatScratch = FloatArray(16_384)
                var totalFrames = 0L
                while (!isCancelled() && totalFrames < maxFrames) {
                    readBuf.clear()
                    val readBytes = extractor.readSampleData(readBuf, 0)
                    if (readBytes <= 0) break
                    readBuf.limit(readBytes)
                    val frames = convertPcmBufferToFloat(readBuf, pcmEncoding, channelCount) { needed ->
                        if (floatScratch.size < needed) floatScratch = FloatArray(needed)
                        floatScratch
                    }
                    if (frames > 0) {
                        val takeFrames = minOf(frames.toLong(), maxFrames - totalFrames).toInt()
                        readBuf.rewind()
                        onChunk(floatScratch, takeFrames, sampleRate, channelCount, pcmEncoding, readBuf)
                        totalFrames += takeFrames
                    }
                    extractor.advance()
                }
                return initialInfo
            }

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(inputFormat, null, null, 0)
            codec.start()

            val bufferInfo = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var floatScratch = FloatArray(16_384)
            var totalFrames = 0L

            while (!outputDone && !isCancelled() && totalFrames < maxFrames) {
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(TIMEOUT_US)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)
                        if (inBuf != null) {
                            val sampleSize = extractor.readSampleData(inBuf, 0)
                            if (sampleSize < 0) {
                                codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                val pts = extractor.sampleTime.coerceAtLeast(0L)
                                codec.queueInputBuffer(inIdx, 0, sampleSize, pts, 0)
                                extractor.advance()
                            }
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(bufferInfo, TIMEOUT_US)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val outFmt = codec.outputFormat
                        if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            sampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        }
                        if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            channelCount = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 8)
                        }
                        if (outFmt.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                            pcmEncoding = outFmt.getInteger(MediaFormat.KEY_PCM_ENCODING)
                        }
                    }
                    outIdx >= 0 -> {
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && bufferInfo.size > 0) {
                            val slice = outBuf.duplicate().order(ByteOrder.LITTLE_ENDIAN)
                            slice.position(bufferInfo.offset)
                            slice.limit(bufferInfo.offset + bufferInfo.size)
                            val frames = convertPcmBufferToFloat(slice, pcmEncoding, channelCount) { needed ->
                                if (floatScratch.size < needed) floatScratch = FloatArray(needed)
                                floatScratch
                            }
                            if (frames > 0) {
                                val takeFrames = minOf(frames.toLong(), maxFrames - totalFrames).toInt()
                                slice.position(bufferInfo.offset)
                                onChunk(floatScratch, takeFrames, sampleRate, channelCount, pcmEncoding, slice)
                                totalFrames += takeFrames
                            }
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                }
            }
            return DecodedStreamInfo(sampleRate, channelCount, pcmEncoding, durationUs)
        } catch (t: Throwable) {
            Log.d(TAG, "Unable to decode audio for analysis (${filePath ?: contentUri}): ${t.message}")
            return null
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    private fun convertPcmBufferToFloat(
        buffer: ByteBuffer,
        pcmEncoding: Int,
        channelCount: Int,
        ensureScratch: (Int) -> FloatArray,
    ): Int {
        val remaining = buffer.remaining()
        if (remaining <= 0 || channelCount <= 0) return 0
        val bytesPerSample = when (pcmEncoding) {
            AudioFormat.ENCODING_PCM_FLOAT, AudioFormat.ENCODING_PCM_32BIT -> 4
            AudioFormat.ENCODING_PCM_24BIT_PACKED -> 3
            else -> 2
        }
        val frameSize = bytesPerSample * channelCount
        val frameCount = remaining / frameSize
        if (frameCount <= 0) return 0

        val sampleCount = frameCount * channelCount
        val out = ensureScratch(sampleCount)
        when (pcmEncoding) {
            AudioFormat.ENCODING_PCM_FLOAT -> {
                for (i in 0 until sampleCount) {
                    out[i] = buffer.float
                }
            }
            AudioFormat.ENCODING_PCM_32BIT -> {
                for (i in 0 until sampleCount) {
                    out[i] = (buffer.int / 2147483648.0).toFloat()
                }
            }
            AudioFormat.ENCODING_PCM_24BIT_PACKED -> {
                for (i in 0 until sampleCount) {
                    val b0 = buffer.get().toInt() and 0xFF
                    val b1 = buffer.get().toInt() and 0xFF
                    val b2 = buffer.get().toInt()
                    val v = b0 or (b1 shl 8) or (b2 shl 16)
                    out[i] = (v / 8388608.0).toFloat()
                }
            }
            else -> {
                for (i in 0 until sampleCount) {
                    out[i] = (buffer.short / 32768.0).toFloat()
                }
            }
        }
        return frameCount
    }
}
