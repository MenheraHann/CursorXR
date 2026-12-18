package com.wultonhan.cursorxr

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.AssetManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.k2fsa.sherpa.onnx.EndpointConfig
import com.k2fsa.sherpa.onnx.EndpointRule
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineRecognizer
import com.k2fsa.sherpa.onnx.OnlineRecognizerConfig
import com.k2fsa.sherpa.onnx.OnlineZipformer2CtcModelConfig
import java.util.concurrent.Executors

private const val RATE = 16_000
private const val MAX_MS = 10_000L
private const val NO_SPEECH = "没有听清，请再说一次"
private const val MIC_ERROR = "麦克风不可用，请检查权限后重试"
private const val MODEL_ERROR = "离线语音识别不可用，请重试"

/**
 * All controls and callbacks are on the main thread. An empty first partial
 * signals that recording has started. In continuous mode a nonempty final
 * result is followed by an empty partial for the next utterance. No callbacks
 * are emitted as silence continues. Only final results should trigger actions.
 */
class Voice(
    context: Context,
    private val onPartial: (String) -> Unit,
    private val onResult: (String) -> Unit,
    private val onError: (String) -> Unit
) : AutoCloseable {
    private val app = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "cursor-voice") }
    private class Take(val continuous: Boolean) {
        @Volatile var finish = false
        val meter = VoiceMeter(RATE)
        @Volatile var settling = false
    }
    @Volatile private var current: Take? = null
    /** Poll on the render thread. A cancelled worker can only update its own meter. */
    val level: Float
        get() {
            val take = current ?: return 0f
            val reading = take.meter.read(SystemClock.elapsedRealtime())
            return if (current === take && !take.finish) reading else 0f
        }
    val settling: Boolean get() = current?.settling == true
    private var closed = false
    // The worker owns the JNI objects and serializes microphone handover.
    private var engine: OnlineRecognizer? = null
    private var continuousModel = false

    fun start() = begin(continuous = false)

    /** Keep the same recorder open through all utterances until finish/cancel. */
    fun startContinuous() = begin(continuous = true)

    private fun begin(continuous: Boolean) {
        if (closed || current != null) return
        val take = Take(continuous)
        current = take
        worker.execute {
            if (current !== take) return@execute
            try {
                val text = listen(take)
                if (!take.continuous && text.isBlank()) complete(take, error = NO_SPEECH)
                else complete(take, result = text)
            } catch (_: SecurityException) {
                complete(take, error = "请先允许使用麦克风")
            } catch (_: LinkageError) {
                complete(take, error = MODEL_ERROR)
            } catch (_: ModelFailure) {
                complete(take, error = MODEL_ERROR)
            } catch (_: Exception) {
                complete(take, error = MIC_ERROR)
            }
        }
    }

    /** Stop listening and finalize the current utterance, if any. */
    fun finish() { current?.finish = true }

    /** Invalidate pending results too, even if recognition has already ended. */
    fun cancel() { current = null }

    override fun close() {
        if (closed) return
        closed = true
        cancel()
        worker.execute {
            engine?.release()
            engine = null
        }
        worker.shutdown()
    }

    private fun complete(take: Take, result: String = "", error: String? = null) {
        main.post {
            if (current !== take) return@post
            current = null
            if (error != null) onError(error)
            else if (result.isNotBlank()) onResult(result)
        }
    }

    private fun partial(take: Take, text: String) {
        main.post { if (current === take && !take.finish) onPartial(text) }
    }

    private fun segment(take: Take, text: String) {
        if (text.isBlank()) return
        main.post {
            if (current !== take) return@post
            onResult(text)
            if (current === take && !take.finish) onPartial("")
        }
    }

    private class ModelFailure(cause: Exception) : Exception(cause)

    private fun newStream(continuous: Boolean): MandarinStream {
        if (continuousModel != continuous) {
            engine?.release()
            engine = null
            continuousModel = continuous
        }
        val model = engine ?: mandarinModel(app.assets, continuous).also { engine = it }
        return MandarinStream(model, continuous)
    }

    private fun listen(take: Take): String {
        if (app.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
            throw SecurityException()
        if (take.finish || current !== take) return ""
        val channel = AudioFormat.CHANNEL_IN_MONO
        val encoding = AudioFormat.ENCODING_PCM_16BIT
        val minimum = AudioRecord.getMinBufferSize(RATE, channel, encoding)
        check(minimum > 0)
        // Keep the first syllables in the recorder buffer during cold model load.
        val mic = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION,
            RATE, channel, encoding, maxOf(minimum, RATE * 2 * 3))
        var decoder: MandarinStream? = null
        try {
            try {
                check(mic.state == AudioRecord.STATE_INITIALIZED)
                if (take.finish || current !== take) return ""
                mic.startRecording()
                check(mic.recordingState == AudioRecord.RECORDSTATE_RECORDING)
                val start = SystemClock.elapsedRealtime()
                partial(take, "")
                val stream = try {
                    newStream(take.continuous).also { decoder = it }
                } catch (e: Exception) {
                    throw ModelFailure(e)
                }
                val block = ShortArray(RATE / 50)
                var lastData = SystemClock.elapsedRealtime()
                var previous = ""
                var draining = 0
                while (current === take &&
                    (take.continuous || SystemClock.elapsedRealtime() - start < MAX_MS)) {
                    val n = mic.read(block, 0, block.size, AudioRecord.READ_NON_BLOCKING)
                    check(n >= 0)
                    if (n == 0) {
                        if (take.finish) break
                        check(SystemClock.elapsedRealtime() - lastData < 2_000L)
                        Thread.sleep(20)
                        continue
                    }
                    lastData = SystemClock.elapsedRealtime()
                    val energy = pcmEnergy(block, n)
                    take.meter.update(energy, n, lastData)
                    stream.accept(block, n, energy)
                    take.settling = stream.settling && !stream.ended
                    if (stream.text.isNotBlank() && stream.text != previous) {
                        previous = stream.text
                        partial(take, previous)
                    }
                    if (stream.ended) {
                        if (!take.continuous || take.finish) break
                        segment(take, stream.text)
                        stream.reset()
                        previous = ""
                    }
                    // Bound draining even if the recorder is producing audio
                    // faster than this device can decode it.
                    if (take.finish && (n < block.size || ++draining >= 10)) break
                }
            } finally {
                take.meter.clear()
                runCatching { mic.stop() }
                mic.release()
            }
            return if (current === take) decoder?.finish().orEmpty() else ""
        } finally {
            decoder?.close()
        }
    }
}

// sherpa's "online" recognizer is a streaming decoder, operating entirely offline.
private fun mandarinModel(assets: AssetManager?, continuous: Boolean) = OnlineRecognizer(
    assets, OnlineRecognizerConfig(
        modelConfig = OnlineModelConfig(
            zipformer2Ctc = OnlineZipformer2CtcModelConfig(model = "voice/model.int8.onnx"),
            tokens = "voice/tokens.txt", numThreads = 2, provider = "cpu"
        ),
        enableEndpoint = true,
        endpointConfig = EndpointConfig(
            rule1 = EndpointRule(false, 5f, 0f),
            rule2 = EndpointRule(true, if (continuous) 0.60f else 0.9f, 0f),
            rule3 = EndpointRule(false, 0f, if (continuous) 12f else MAX_MS / 1000f)
        )
    )
)

private class MandarinStream(
    private val model: OnlineRecognizer,
    private val continuous: Boolean
) : AutoCloseable {
    private var stream = model.createStream()
    private var peakPower = 0L
    private var samples = 0
    private var quietSamples = 0
    private var flushed = false
    var text = ""
        private set
    // The decoder is resolving a real partial utterance during the endpoint window.
    val settling get() = continuous && text.isNotBlank() && quietSamples >= RATE / 4
    var ended = false
        private set

    fun accept(pcm: ShortArray, count: Int, energy: Long) {
        if (continuous) {
            // A quiet tail can end between Zipformer decode chunks. In a noisy
            // room leave endpointing to the model's blank-token detector.
            if (samples == 0 && energy < 10L * 10 * count) return
            // About 24 dB below this utterance's strongest frame, bounded
            // so a brief loud noise won't silence the next soft syllables.
            peakPower = maxOf(peakPower, energy / count)
            val threshold = (peakPower / 256).coerceIn(48L * 48, 224L * 224)
            quietSamples = if (energy < threshold * count) quietSamples + count else 0
        }
        samples += count
        stream.acceptWaveform(FloatArray(count) { pcm[it] / 32768f }, RATE)
        decode()
        if (!ended && quietSamples >= RATE * 60 / 100 && samples > quietSamples) {
            finish()
            ended = true
        }
    }

    fun reset() {
        if (flushed) {
            // inputFinished closes a stream. Keep the recorder and model warm.
            val next = model.createStream()
            stream.release()
            stream = next
        } else {
            // The native reset preserves unprocessed frames from the next word.
            model.reset(stream)
        }
        samples = 0
        peakPower = 0L
        quietSamples = 0
        flushed = false
        text = ""
        ended = false
    }

    private fun decode() {
        while (model.isReady(stream)) {
            model.decode(stream)
            text = model.getResult(stream).text.trim()
            ended = model.isEndpoint(stream)
        }
    }

    fun finish(): String {
        if (!ended && !flushed && samples != 0) {
            // Flush the acoustic model's remaining right context on manual stop.
            stream.acceptWaveform(FloatArray(RATE * 4 / 5), RATE)
            stream.inputFinished()
            flushed = true
            decode()
        }
        return text
    }

    override fun close() = stream.release()
}
