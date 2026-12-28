package com.pixel.player.data.equalizer

import android.os.SystemClock
import androidx.media3.common.C
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Lock-free, zero-allocation PCM spectrum bridge from [EqualizerAudioSink] to the UI visualizer.
 *
 * - Costs zero CPU and zero heap allocations when no visualizer UI is attached ([isActive] == false).
 * - Requires zero `RECORD_AUDIO` permission and triggers no OS microphone privacy indicator.
 * - Computes a 256-point radix-2 FFT binned into [BAND_COUNT] perceptual logarithmic bands.
 */
object AudioVisualizerBus {
    const val BAND_COUNT = 24
    private const val FFT_SIZE = 256
    private const val HALF_FFT = FFT_SIZE / 2
    private const val MIN_UPDATE_INTERVAL_MS = 20L
    private const val STALE_TIMEOUT_MS = 350L

    private val listenerCount = AtomicInteger(0)

    @Volatile
    var isActive: Boolean = false
        private set

    @Volatile
    var onActiveChanged: ((Boolean) -> Unit)? = null

    private val latestFrame = AtomicReference(FloatArray(BAND_COUNT))

    @Volatile
    private var lastOfferRealtimeMs: Long = 0L

    // Audio-thread scratch arrays (accessed only on ExoPlayer's playback thread inside offerPcm).
    private val real = FloatArray(FFT_SIZE)
    private val imag = FloatArray(FFT_SIZE)
    private val hannWindow = FloatArray(FFT_SIZE) { i ->
        (0.5f * (1f - cos(2.0 * PI * i / (FFT_SIZE - 1)))).toFloat()
    }
    private val bitReversed = IntArray(FFT_SIZE) { i ->
        var x = i
        var rev = 0
        repeat(8) {
            rev = (rev shl 1) or (x and 1)
            x = x ushr 1
        }
        rev
    }
    private val cosTable = FloatArray(HALF_FFT) { k -> cos(-2.0 * PI * k / FFT_SIZE).toFloat() }
    private val sinTable = FloatArray(HALF_FFT) { k -> sin(-2.0 * PI * k / FFT_SIZE).toFloat() }

    // Double-buffered output so the audio thread never allocates per frame.
    private val outBufferA = FloatArray(BAND_COUNT)
    private val outBufferB = FloatArray(BAND_COUNT)
    private var writeToA = true

    // Logarithmically spaced bin edges across 1..127 (skip DC bin 0).
    private val bandEdges = IntArray(BAND_COUNT + 1) { band ->
        val t = band.toDouble() / BAND_COUNT.toDouble()
        val bin = Math.pow(HALF_FFT.toDouble(), t).toInt().coerceIn(1, HALF_FFT)
        bin
    }.apply {
        this[0] = 1
        this[BAND_COUNT] = HALF_FFT
        for (i in 1 until BAND_COUNT) {
            if (this[i] <= this[i - 1]) this[i] = (this[i - 1] + 1).coerceAtMost(HALF_FFT - (BAND_COUNT - i))
        }
    }

    fun acquire() {
        val count = listenerCount.incrementAndGet()
        if (count == 1) {
            isActive = true
            onActiveChanged?.invoke(true)
        }
    }

    fun release() {
        val count = listenerCount.decrementAndGet().coerceAtLeast(0)
        if (count == 0) {
            listenerCount.set(0)
            isActive = false
            clear()
            onActiveChanged?.invoke(false)
        }
    }

    fun clear() {
        lastOfferRealtimeMs = 0L
        outBufferA.fill(0f)
        outBufferB.fill(0f)
        latestFrame.set(outBufferA)
    }

    /** Copies the latest 24 normalized spectrum magnitudes (0f..1f) into [destination]. */
    fun readBands(destination: FloatArray) {
        val n = minOf(destination.size, BAND_COUNT)
        val now = SystemClock.elapsedRealtime()
        if (!isActive || lastOfferRealtimeMs == 0L || now - lastOfferRealtimeMs > STALE_TIMEOUT_MS) {
            for (i in 0 until n) destination[i] = 0f
            return
        }
        val frame = latestFrame.get()
        for (i in 0 until n) {
            destination[i] = frame[i]
        }
    }

    /**
     * Taps decoded PCM samples on ExoPlayer's audio thread without modifying [buffer]'s position
     * or allocating heap objects.
     */
    fun offerPcm(buffer: ByteBuffer, encoding: Int, channelCount: Int) {
        if (!isActive || channelCount <= 0) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastOfferRealtimeMs < MIN_UPDATE_INTERVAL_MS) return

        val sampleBytes = when (encoding) {
            C.ENCODING_PCM_8BIT -> 1
            C.ENCODING_PCM_16BIT, C.ENCODING_PCM_16BIT_BIG_ENDIAN -> 2
            C.ENCODING_PCM_24BIT, C.ENCODING_PCM_24BIT_BIG_ENDIAN -> 3
            C.ENCODING_PCM_32BIT, C.ENCODING_PCM_32BIT_BIG_ENDIAN, C.ENCODING_PCM_FLOAT -> 4
            else -> return
        }
        val frameBytes = sampleBytes * channelCount
        val remaining = buffer.remaining()
        val availableFrames = remaining / frameBytes
        if (availableFrames < 32) return

        val base = buffer.position()
        val stride = (availableFrames.toFloat() / FFT_SIZE.toFloat()).coerceAtLeast(1f)
        val bigEndian = encoding == C.ENCODING_PCM_16BIT_BIG_ENDIAN ||
            encoding == C.ENCODING_PCM_24BIT_BIG_ENDIAN ||
            encoding == C.ENCODING_PCM_32BIT_BIG_ENDIAN
        val order = if (bigEndian) ByteOrder.BIG_ENDIAN else ByteOrder.LITTLE_ENDIAN
        val prevOrder = buffer.order()
        val restoreOrder = prevOrder != order
        if (restoreOrder) buffer.order(order)

        try {
            for (i in 0 until FFT_SIZE) {
                val frameIdx = (i * stride).toInt().coerceAtMost(availableFrames - 1)
                val offset = base + frameIdx * frameBytes
                val mono = readMonoSample(buffer, offset, encoding, channelCount, sampleBytes, bigEndian)
                real[i] = mono * hannWindow[i]
                imag[i] = 0f
            }
        } finally {
            if (restoreOrder) buffer.order(prevOrder)
        }

        computeInPlaceFft()

        val target = if (writeToA) outBufferA else outBufferB
        writeToA = !writeToA
        for (band in 0 until BAND_COUNT) {
            val startBin = bandEdges[band]
            val endBin = bandEdges[band + 1].coerceAtLeast(startBin + 1)
            var peakMag = 0f
            for (bin in startBin until endBin) {
                val re = real[bin]
                val im = imag[bin]
                val mag = sqrt(re * re + im * im) / (FFT_SIZE / 2f)
                if (mag > peakMag) peakMag = mag
            }
            // Gentle perceptual tilt + log compression so quiet highs and loud bass both look lively.
            val trebleBoost = 1f + (band.toFloat() / BAND_COUNT.toFloat()) * 1.4f
            val scaled = (ln(1f + peakMag * 28f * trebleBoost) / 3.4f).coerceIn(0f, 1f)
            target[band] = scaled
        }

        latestFrame.set(target)
        lastOfferRealtimeMs = now
    }

    private fun readMonoSample(
        buffer: ByteBuffer,
        offset: Int,
        encoding: Int,
        channelCount: Int,
        sampleBytes: Int,
        bigEndian: Boolean
    ): Float {
        // Average first two channels for stereo/surround mono mix.
        val channelsToRead = minOf(channelCount, 2)
        var sum = 0f
        for (ch in 0 until channelsToRead) {
            val pos = offset + ch * sampleBytes
            val sample = when (encoding) {
                C.ENCODING_PCM_8BIT -> ((buffer.get(pos).toInt() and 0xFF) - 128) / 128f
                C.ENCODING_PCM_16BIT, C.ENCODING_PCM_16BIT_BIG_ENDIAN ->
                    buffer.getShort(pos) / 32_768f
                C.ENCODING_PCM_24BIT, C.ENCODING_PCM_24BIT_BIG_ENDIAN -> {
                    val b0 = buffer.get(pos).toInt()
                    val b1 = buffer.get(pos + 1).toInt()
                    val b2 = buffer.get(pos + 2).toInt()
                    val raw = if (bigEndian) {
                        (b0 shl 16) or ((b1 and 0xFF) shl 8) or (b2 and 0xFF)
                    } else {
                        (b2 shl 16) or ((b1 and 0xFF) shl 8) or (b0 and 0xFF)
                    }
                    raw / 8_388_608f
                }
                C.ENCODING_PCM_32BIT, C.ENCODING_PCM_32BIT_BIG_ENDIAN ->
                    (buffer.getInt(pos) / 2_147_483_648.0).toFloat()
                C.ENCODING_PCM_FLOAT ->
                    buffer.getFloat(pos).let { if (it.isFinite()) it.coerceIn(-1f, 1f) else 0f }
                else -> 0f
            }
            sum += sample
        }
        return sum / channelsToRead
    }

    private fun computeInPlaceFft() {
        for (i in 0 until FFT_SIZE) {
            val j = bitReversed[i]
            if (j > i) {
                val tr = real[i]
                real[i] = real[j]
                real[j] = tr
                val ti = imag[i]
                imag[i] = imag[j]
                imag[j] = ti
            }
        }
        var halfSize = 1
        while (halfSize < FFT_SIZE) {
            val step = halfSize shl 1
            val tableStep = FFT_SIZE / step
            var groupStart = 0
            while (groupStart < FFT_SIZE) {
                var tableIdx = 0
                for (pair in 0 until halfSize) {
                    val i = groupStart + pair
                    val j = i + halfSize
                    val wr = cosTable[tableIdx]
                    val wi = sinTable[tableIdx]
                    val tr = wr * real[j] - wi * imag[j]
                    val ti = wr * imag[j] + wi * real[j]
                    real[j] = real[i] - tr
                    imag[j] = imag[i] - ti
                    real[i] = real[i] + tr
                    imag[i] = imag[i] + ti
                    tableIdx += tableStep
                }
                groupStart += step
            }
            halfSize = step
        }
    }
}
