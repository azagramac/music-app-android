package dev.azagra.music.audio

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.abs

/**
 * Stereo L/R balance processor for Media3 ExoPlayer.
 * When balance is centered (0.5f), [onConfigure] returns [AudioProcessor.AudioFormat.NOT_SET]
 * so the processor is completely bypassed and bit-perfect / 32-bit float samples pass untouched.
 */
@OptIn(UnstableApi::class)
class BalanceAudioProcessor(
    initialBalance: Float = 0.5f,
) : BaseAudioProcessor() {
    @Volatile
    private var leftGain: Float = 1.0f

    @Volatile
    private var rightGain: Float = 1.0f

    @Volatile
    private var balanceCentered: Boolean = true

    init {
        setBalance(initialBalance)
    }

    /**
     * Updates stereo balance and returns `true` if the bypass state (centered vs. off-center) changed.
     */
    fun setBalance(balance: Float): Boolean {
        val clamped = balance.coerceIn(0f, 1f)
        val (l, r) = BalanceEffect.volumesForBalance(clamped)
        leftGain = l
        rightGain = r
        val nowCentered = abs(clamped - 0.5f) < 0.005f
        val changedBypass = nowCentered != balanceCentered
        balanceCentered = nowCentered
        return changedBypass
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (balanceCentered || inputAudioFormat.channelCount != 2) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        return when (inputAudioFormat.encoding) {
            C.ENCODING_PCM_FLOAT,
            C.ENCODING_PCM_32BIT,
            C.ENCODING_PCM_24BIT,
            C.ENCODING_PCM_16BIT -> inputAudioFormat
            else -> AudioProcessor.AudioFormat.NOT_SET
        }
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val outputBuffer = replaceOutputBuffer(remaining)
        if (balanceCentered) {
            outputBuffer.put(inputBuffer)
            outputBuffer.flip()
            return
        }

        val l = leftGain
        val r = rightGain

        when (inputAudioFormat.encoding) {
            C.ENCODING_PCM_FLOAT -> {
                while (inputBuffer.remaining() >= 8) {
                    outputBuffer.putFloat(inputBuffer.float * l)
                    outputBuffer.putFloat(inputBuffer.float * r)
                }
            }
            C.ENCODING_PCM_32BIT -> {
                while (inputBuffer.remaining() >= 8) {
                    val leftSample = (inputBuffer.int.toDouble() * l)
                        .coerceIn(-2147483648.0, 2147483647.0).toInt()
                    val rightSample = (inputBuffer.int.toDouble() * r)
                        .coerceIn(-2147483648.0, 2147483647.0).toInt()
                    outputBuffer.putInt(leftSample)
                    outputBuffer.putInt(rightSample)
                }
            }
            C.ENCODING_PCM_24BIT -> {
                while (inputBuffer.remaining() >= 6) {
                    val b0L = inputBuffer.get().toInt() and 0xFF
                    val b1L = inputBuffer.get().toInt() and 0xFF
                    val b2L = inputBuffer.get().toInt()
                    val rawL = b0L or (b1L shl 8) or (b2L shl 16)
                    val b0R = inputBuffer.get().toInt() and 0xFF
                    val b1R = inputBuffer.get().toInt() and 0xFF
                    val b2R = inputBuffer.get().toInt()
                    val rawR = b0R or (b1R shl 8) or (b2R shl 16)

                    val outL = (rawL.toDouble() * l).coerceIn(-8388608.0, 8388607.0).toInt()
                    val outR = (rawR.toDouble() * r).coerceIn(-8388608.0, 8388607.0).toInt()
                    outputBuffer.put((outL and 0xFF).toByte())
                    outputBuffer.put(((outL ushr 8) and 0xFF).toByte())
                    outputBuffer.put(((outL ushr 16) and 0xFF).toByte())
                    outputBuffer.put((outR and 0xFF).toByte())
                    outputBuffer.put(((outR ushr 8) and 0xFF).toByte())
                    outputBuffer.put(((outR ushr 16) and 0xFF).toByte())
                }
            }
            C.ENCODING_PCM_16BIT -> {
                while (inputBuffer.remaining() >= 4) {
                    val leftSample = (inputBuffer.short * l).toInt()
                        .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                        .toShort()
                    val rightSample = (inputBuffer.short * r).toInt()
                        .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                        .toShort()
                    outputBuffer.putShort(leftSample)
                    outputBuffer.putShort(rightSample)
                }
            }
            else -> outputBuffer.put(inputBuffer)
        }
        outputBuffer.flip()
    }
}
