package net.kristopherjohnson.droner.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Process
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import net.kristopherjohnson.droner.model.DroneState
import net.kristopherjohnson.droner.model.DroneStateStore
import net.kristopherjohnson.droner.model.MusicalPitch
import net.kristopherjohnson.droner.model.NoteName
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.max

/** Playback lifecycle state reflected in the UI. */
enum class DronePlaybackState(val statusLabel: String) {
    STOPPED("Stopped"),
    FADING_IN("Fading In…"),
    PLAYING("Droning"),
    FADING_OUT("Fading Out…")
}

/** Immutable UI snapshot observed by Compose screens and the foreground notification. */
data class DroneUiState(
    val note: NoteName = DroneState.DEFAULT.note,
    val octave: Int = DroneState.DEFAULT.octave,
    val volume: Double = DroneState.DEFAULT.volume,
    val lowPassNormalized: Double = DroneState.DEFAULT.lowPassNormalized,
    val reverbLevel: Double = DroneState.DEFAULT.reverbLevel,
    val chorusLevel: Double = DroneState.DEFAULT.chorusLevel,
    val chorusSpeedNormalized: Double = DroneState.DEFAULT.chorusSpeedNormalized,
    val isPlayingTarget: Boolean = false,
    val envelopeLevel: Double = 0.0,
    val audioErrorMessage: String? = null
) {
    val pitch: MusicalPitch
        get() = MusicalPitch(note, octave)

    val lowPassCutoffHz: Double
        get() = ParameterMapping.normalizedToCutoffHz(lowPassNormalized)

    val chorusSpeedHz: Double
        get() = ParameterMapping.normalizedToChorusSpeedHz(chorusSpeedNormalized)

    val playbackState: DronePlaybackState
        get() = if (isPlayingTarget) {
            if (envelopeLevel >= 0.99) DronePlaybackState.PLAYING else DronePlaybackState.FADING_IN
        } else {
            if (envelopeLevel > 0.002) DronePlaybackState.FADING_OUT else DronePlaybackState.STOPPED
        }

    fun toDroneState(): DroneState = DroneState(
        note = note,
        octave = octave,
        volume = volume,
        lowPassNormalized = lowPassNormalized,
        reverbLevel = reverbLevel,
        chorusLevel = chorusLevel,
        chorusSpeedNormalized = chorusSpeedNormalized
    ).clamped()
}

/** Platform audio output & foreground service hook (abstracted for JVM unit testing). */
interface DroneAudioBackend {
    fun startAudio(parameters: AtomicDroneParameters, initialState: DroneState): String?
    fun stopAudio()
    fun updateNotification(pitch: MusicalPitch)
}

/** Production Android backend driving a high-priority [AudioTrack] thread and foreground service. */
class AndroidAudioTrackBackend(
    private val context: Context,
    private val onAudioFocusLostPermanently: () -> Unit
) : DroneAudioBackend {

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val threadRunning = AtomicBoolean(false)
    private var audioThread: Thread? = null
    @Volatile
    private var activeTrack: AudioTrack? = null
    private var focusRequest: AudioFocusRequest? = null

    private val focusListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                onAudioFocusLostPermanently()
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                activeTrack?.let { track ->
                    if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                        try {
                            track.pause()
                        } catch (_: IllegalStateException) {
                        }
                    }
                }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                activeTrack?.setVolume(0.25f)
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                activeTrack?.let { track ->
                    track.setVolume(1.0f)
                    if (track.playState != AudioTrack.PLAYSTATE_PLAYING && threadRunning.get()) {
                        try {
                            track.play()
                        } catch (_: IllegalStateException) {
                        }
                    }
                }
            }
        }
    }

    @Synchronized
    override fun startAudio(parameters: AtomicDroneParameters, initialState: DroneState): String? {
        DroneForegroundService.start(context)

        if (threadRunning.get()) {
            activeTrack?.let { track ->
                track.setVolume(1.0f)
                if (track.playState != AudioTrack.PLAYSTATE_PLAYING) {
                    try {
                        track.play()
                    } catch (_: IllegalStateException) {
                    }
                }
            }
            return null
        }

        requestAudioFocus()

        val nativeRate = AudioTrack.getNativeOutputSampleRate(AudioManager.STREAM_MUSIC)
        val sampleRate = if (nativeRate in 22_050..192_000) nativeRate else 48_000

        val channelMask = AudioFormat.CHANNEL_OUT_STEREO
        val encoding = AudioFormat.ENCODING_PCM_FLOAT
        val minBufBytes = AudioTrack.getMinBufferSize(sampleRate, channelMask, encoding)
        if (minBufBytes <= 0) {
            DroneForegroundService.stop(context)
            return "Audio hardware reported invalid buffer size ($minBufBytes)."
        }

        val framesPerChunk = 512
        val chunkBytes = framesPerChunk * 2 * Float.SIZE_BYTES
        val bufferBytes = max(minBufBytes, chunkBytes * 3)

        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()

        val format = AudioFormat.Builder()
            .setSampleRate(sampleRate)
            .setChannelMask(channelMask)
            .setEncoding(encoding)
            .build()

        val track = try {
            AudioTrack.Builder()
                .setAudioAttributes(attributes)
                .setAudioFormat(format)
                .setBufferSizeInBytes(bufferBytes)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                .build()
        } catch (e: Exception) {
            DroneForegroundService.stop(context)
            return "Unable to initialize AudioTrack: ${e.message}"
        }

        val dsp = CelloDroneDSP(
            sampleRate = sampleRate.toDouble(),
            initialFrequencyHz = MusicalPitch(initialState.note, initialState.octave).frequencyHz,
            initialVolume = initialState.volume,
            initialCutoffHz = ParameterMapping.normalizedToCutoffHz(initialState.lowPassNormalized),
            initialReverbLevel = initialState.reverbLevel,
            initialChorusLevel = initialState.chorusLevel,
            initialChorusSpeedHz = ParameterMapping.normalizedToChorusSpeedHz(initialState.chorusSpeedNormalized)
        )

        activeTrack = track
        threadRunning.set(true)

        val renderThread = Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            val interleaved = FloatArray(framesPerChunk * 2)
            try {
                track.play()
                while (threadRunning.get()) {
                    dsp.renderInterleaved(interleaved, framesPerChunk, parameters)
                    val written = track.write(
                        interleaved,
                        0,
                        interleaved.size,
                        AudioTrack.WRITE_BLOCKING
                    )
                    if (written < 0) {
                        break
                    }
                }
            } catch (_: IllegalStateException) {
                // Track released while stopping
            } finally {
                parameters.currentEnvelope = 0.0f
                try {
                    if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                        track.stop()
                    }
                } catch (_: IllegalStateException) {
                }
                track.release()
                if (activeTrack === track) {
                    activeTrack = null
                }
            }
        }, "DronerAudioThread")

        renderThread.isDaemon = true
        audioThread = renderThread
        renderThread.start()
        return null
    }

    @Synchronized
    override fun stopAudio() {
        threadRunning.set(false)
        val thread = audioThread
        audioThread = null
        activeTrack?.let { track ->
            try {
                track.pause()
                track.flush()
            } catch (_: IllegalStateException) {
            }
        }
        if (thread != null && thread !== Thread.currentThread()) {
            try {
                thread.join(500)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }
        }
        abandonAudioFocus()
        DroneForegroundService.stop(context)
    }

    override fun updateNotification(pitch: MusicalPitch) {
        if (threadRunning.get()) {
            DroneForegroundService.updateNotification(context, pitch)
        }
    }

    private fun requestAudioFocus() {
        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(attributes)
            .setAcceptsDelayedFocusGain(false)
            .setWillPauseWhenDucked(false)
            .setOnAudioFocusChangeListener(focusListener)
            .build()
        focusRequest = request
        audioManager.requestAudioFocus(request)
    }

    private fun abandonAudioFocus() {
        focusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
        focusRequest = null
    }
}

/**
 * Central state & audio controller shared by [net.kristopherjohnson.droner.MainActivity]
 * and [DroneForegroundService].
 */
class DroneAudioEngine(
    private val stateStore: DroneStateStore,
    private val backend: DroneAudioBackend,
    dispatcher: CoroutineDispatcher = Dispatchers.Main.immediate
) {
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val parameters = AtomicDroneParameters()

    private val _uiState: MutableStateFlow<DroneUiState>
    val uiState: StateFlow<DroneUiState>

    private var saveDebounceJob: Job? = null
    private var tailShutdownJob: Job? = null
    private var meterJob: Job? = null

    init {
        val restored = stateStore.load() ?: DroneState.DEFAULT
        val initialUi = DroneUiState(
            note = restored.note,
            octave = restored.octave,
            volume = restored.volume,
            lowPassNormalized = restored.lowPassNormalized,
            reverbLevel = restored.reverbLevel,
            chorusLevel = restored.chorusLevel,
            chorusSpeedNormalized = restored.chorusSpeedNormalized
        )
        _uiState = MutableStateFlow(initialUi)
        uiState = _uiState.asStateFlow()
        syncAllParameters(initialUi)
        startMeteringLoop()
    }

    // MARK: - Control Mutators

    fun setNote(note: NoteName) {
        updateControls { it.copy(note = note) }
        backend.updateNotification(_uiState.value.pitch)
    }

    fun setOctave(octave: Int) {
        val clamped = octave.coerceIn(MusicalPitch.VALID_OCTAVES)
        updateControls { it.copy(octave = clamped) }
        backend.updateNotification(_uiState.value.pitch)
    }

    fun setVolume(volume: Double) {
        updateControls { it.copy(volume = volume.coerceIn(0.0, 1.0)) }
    }

    fun setLowPassNormalized(normalized: Double) {
        updateControls { it.copy(lowPassNormalized = normalized.coerceIn(0.0, 1.0)) }
    }

    fun setReverbLevel(level: Double) {
        updateControls { it.copy(reverbLevel = level.coerceIn(0.0, 1.0)) }
    }

    fun setChorusLevel(level: Double) {
        updateControls { it.copy(chorusLevel = level.coerceIn(0.0, 1.0)) }
    }

    fun setChorusSpeedNormalized(normalized: Double) {
        updateControls { it.copy(chorusSpeedNormalized = normalized.coerceIn(0.0, 1.0)) }
    }

    // MARK: - Transport Actions

    fun start() {
        tailShutdownJob?.cancel()
        tailShutdownJob = null

        val current = _uiState.value
        parameters.isPlaying = true
        _uiState.update { it.copy(isPlayingTarget = true, audioErrorMessage = null) }

        val error = backend.startAudio(parameters, current.toDroneState())
        if (error != null) {
            parameters.isPlaying = false
            _uiState.update { it.copy(isPlayingTarget = false, audioErrorMessage = error) }
        }
    }

    fun stop() {
        parameters.isPlaying = false
        _uiState.update { it.copy(isPlayingTarget = false) }

        // Keep audio running through the 2.5s fade-out + 3.5s cathedral reverb tail
        // so the reverb decays naturally into silence before stopping the foreground service.
        tailShutdownJob?.cancel()
        tailShutdownJob = scope.launch {
            val tailDelayMs = ((CelloDroneDSP.FADE_DURATION_SECONDS + CelloDroneDSP.REVERB_TAIL_SECONDS) * 1000.0).toLong()
            delay(tailDelayMs)
            if (!_uiState.value.isPlayingTarget) {
                backend.stopAudio()
                _uiState.update { it.copy(envelopeLevel = 0.0) }
            }
        }
    }

    // MARK: - Persistence

    fun saveStateSync() {
        saveDebounceJob?.cancel()
        saveDebounceJob = null
        stateStore.save(_uiState.value.toDroneState(), synchronous = true)
    }

    fun shutdown() {
        saveStateSync()
        tailShutdownJob?.cancel()
        meterJob?.cancel()
        backend.stopAudio()
        scope.cancel()
    }

    private fun updateControls(transform: (DroneUiState) -> DroneUiState) {
        var updated: DroneUiState? = null
        _uiState.update { current ->
            val next = transform(current)
            updated = next
            next
        }
        updated?.let {
            syncAllParameters(it)
            scheduleSave()
        }
    }

    private fun syncAllParameters(state: DroneUiState) {
        parameters.isPlaying = state.isPlayingTarget
        parameters.frequencyHz = state.pitch.frequencyHz.toFloat()
        parameters.volume = state.volume.toFloat()
        parameters.lowPassCutoffHz = state.lowPassCutoffHz.toFloat()
        parameters.reverbLevel = state.reverbLevel.toFloat()
        parameters.chorusLevel = state.chorusLevel.toFloat()
        parameters.chorusSpeedHz = state.chorusSpeedHz.toFloat()
    }

    private fun scheduleSave() {
        saveDebounceJob?.cancel()
        saveDebounceJob = scope.launch {
            delay(150L)
            stateStore.save(_uiState.value.toDroneState(), synchronous = false)
        }
    }

    private fun startMeteringLoop() {
        meterJob = scope.launch {
            while (isActive) {
                delay(50L)
                val level = parameters.currentEnvelope.toDouble().coerceIn(0.0, 1.0)
                if (abs(_uiState.value.envelopeLevel - level) > 0.001) {
                    _uiState.update { it.copy(envelopeLevel = level) }
                }
            }
        }
    }
}
