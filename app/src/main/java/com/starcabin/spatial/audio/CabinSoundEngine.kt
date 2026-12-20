package com.starcabin.spatial.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.SoundPool
import android.os.SystemClock
import android.os.Handler
import android.os.HandlerThread
import kotlinx.coroutines.android.asCoroutineDispatcher
import android.util.Log
import com.starcabin.spatial.model.StarCabinStore
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

private const val TAG = "CabinSoundEngine"

enum class CabinSfx(val asset: String, val volume: Float, val cooldown: Long = 400) {
    AWAKE_REQUEST("audio/wake_request.wav", .57f, 5000),
    AWAKE_CAPTAIN("audio/wake_captain.wav", .62f, 9000),
    TRANSMIT("audio/phase.wav", .45f, 1600),
    SWITCH_FLIP("audio/sfx_brass_switch_flip.wav", .25f),
    RADIO_CLICK("audio/sfx_radio_dial_click.wav", .20f, 550),
    PROP_TACTILE("audio/sfx_prop_tactile.wav", .23f),
    STAR_CATCH("audio/sfx_star_catch_chime.wav", .38f, 1000),
    SIGNAL_CHIME("audio/sfx_event_signal_chime.wav", .24f, 1200),
    ROOM_MORPH("audio/sfx_room_morph_wave.wav", .26f, 1400),
    WARP_JUMP("audio/sfx_warp_jump_full.wav", .36f, 1600)
}

object CabinSoundEngine {
    // MediaPlayer.setDataSource can block in MediaStore for several seconds.
    // Keep construction, callbacks and release on one process-lifetime Looper.
    private val audioThread=HandlerThread("StarCabin.Audio").apply{start()}
    private val audioDispatcher=Handler(audioThread.looper).asCoroutineDispatcher("StarCabin.Audio")
    private val scope=CoroutineScope(SupervisorJob()+audioDispatcher.immediate)
    private lateinit var ctx: Context
    private val levels = MutableStateFlow(Mix())
    val mix = levels.asStateFlow()
    @Volatile private var paused = false
    val suspended get()=paused
    private var pool: SoundPool? = null
    private val samples = mutableMapOf<CabinSfx,Int>()
    private val last = mutableMapOf<CabinSfx,Long>()
    private val streams = mutableMapOf<CabinSfx,Int>()
    private val voyageTrack=MutableStateFlow<String?>(null)
    fun score(file:String?){voyageTrack.value=file}
    private val music = Layer(.24f)
    private val room = Layer(.14f)
    private val prefs get() = ctx.getSharedPreferences("sound", Context.MODE_PRIVATE)

    fun init(context: Context) {
        if (::ctx.isInitialized) return
        ctx = context.applicationContext
        scope.launch { prepareAudio() }
    }

    private fun prepareAudio(){
        check(android.os.Looper.myLooper()===audioThread.looper)
        Log.i(TAG,"AUDIO_READY thread="+Thread.currentThread().name)
        levels.value = with(prefs) { Mix(getBoolean("music",true),getBoolean("ambience",true),
            getBoolean("effects",true),getBoolean("muted",false)) }
        val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        pool = SoundPool.Builder().setMaxStreams(3).setAudioAttributes(attrs).build().also { sp ->
            for (fx in CabinSfx.entries) runCatching {
                ctx.assets.openFd(fx.asset).use { samples[fx] = sp.load(it,1) }
            }.onFailure { Log.w(TAG,"Missing effect $fx",it) }
        }
        scope.launch {
            combine(StarCabinStore.state,levels,voyageTrack) { st,m,track ->
                val tracks=m.tracks(st)
                if(track!=null&&m.music&&!m.muted)tracks.copy(music="audio/$track.ogg") else tracks
            }
                .distinctUntilChanged().collect {
                    Log.i(TAG,"Mix music=${it.music} room=${it.ambience}")
                    music.switch(it.music)
                    room.switch(it.ambience)
                }
        }
    }

    fun change(transform: (Mix) -> Mix) {
        scope.launch {
            if (!::ctx.isInitialized) return@launch
            val m = transform(levels.value)
            if (m.muted || !m.effects) stopEffects()
            levels.value = m
            prefs.edit().putBoolean("music",m.music).putBoolean("ambience",m.ambience)
                .putBoolean("effects",m.effects).putBoolean("muted",m.muted).apply()
            Log.i(TAG,"Settings $m")
        }
    }

    // One owner per layer, including while prepareAsync is pending.
    private class Layer(val gain: Float) {
        private var path: String? = null
        private var player: MediaPlayer? = null
        private var ready = false
        private var ramp: Job? = null
        fun switch(next: String?) {
            if (path==next) return
            release()
            if (next==null) return
            path=next
            runCatching {
                val p=MediaPlayer()
                player=p
                p.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                ctx.assets.openFd(next).use { p.setDataSource(it.fileDescriptor,it.startOffset,it.length) }
                p.isLooping=true
                p.setOnPreparedListener {
                    if (player===it) {
                        ready=true
                        if (!paused) resume()
                    }
                }
                p.setOnErrorListener { bad,what,extra ->
                    Log.w(TAG,"Playback error $next $what $extra")
                    if (bad===player) release()
                    true
                }
                p.prepareAsync()
            }.onFailure { release(); Log.w(TAG,"Cannot load $next",it) }
        }
        fun release() {
            ramp?.cancel()
            val old=player
            player=null
            ready=false
            path=null
            old?.release()
        }
        fun pause() {
            ramp?.cancel()
            if (ready) player?.pause()
        }
        fun resume() {
            val p=player ?: return
            if (!ready || p.isPlaying) return
            p.setVolume(0f,0f)
            p.start()
            Log.i(TAG,"Playing $path")
            ramp=scope.launch {
                for(i in 1..32) {
                    delay(30)
                    if (p!==player || paused) break
                    val volume=gain*i/32f
                    p.setVolume(volume,volume)
                }
            }
        }
    }

    private var narration: MediaPlayer? = null
    @Volatile private var cue: String? = null
    fun speaking(id:String?) = id!=null && cue==id
    private fun silence() {
        val old = narration
        narration = null
        cue = null
        old?.release()
    }

    fun narrate(id: String?) {
        scope.launch {
            silence()
            if (id == null || !::ctx.isInitialized || paused || levels.value.muted || !levels.value.effects) return@launch
            runCatching {
                val p = MediaPlayer()
                narration = p
                cue = id
                p.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                ctx.assets.openFd("audio/libtv/$id.ogg").use { p.setDataSource(it.fileDescriptor,it.startOffset,it.length) }
                p.setOnPreparedListener {
                    if (it === narration && !paused) { it.setVolume(.78f,.78f); it.start();Log.i(TAG,"VOICE_START $id") }
                }
                p.setOnCompletionListener { if (it === narration) { Log.i(TAG,"VOICE_END $id");silence() } }
                p.setOnErrorListener { bad,_,_ -> if (bad === narration) silence(); true }
                p.prepareAsync()
            }.onFailure { silence(); Log.w(TAG,"Voice $id unavailable",it) }
        }
    }

    fun play(sfx: CabinSfx, pitch: Float = 1f) {
        scope.launch {
            if (paused || levels.value.muted || !levels.value.effects) return@launch
            if (sfx == CabinSfx.AWAKE_REQUEST || sfx == CabinSfx.AWAKE_CAPTAIN) {
                narrate(if (sfx == CabinSfx.AWAKE_REQUEST) "wakeTip" else "wakeVoice")
                return@launch
            }
            val sp=pool ?: return@launch
            val id=samples[sfx] ?: return@launch
            val now=SystemClock.elapsedRealtime()
            if (now-(last[sfx] ?: -10000L)<sfx.cooldown) return@launch
            last[sfx]=now
            streams[sfx]?.let(sp::stop)
            streams[sfx]=sp.play(id,sfx.volume,sfx.volume,1,0,pitch.coerceIn(.75f,1.35f))
        }
    }
    fun stopWakeRequest() { scope.launch { if (cue == "wakeTip") silence() } }
    private fun stopEffects() {
        silence()
        streams.values.forEach { pool?.stop(it) }
        streams.clear()
    }
    fun pauseBgm() {
        paused=true
        scope.launch {
            stopEffects()
            music.pause()
            room.pause()
        }
    }
    fun resumeBgm() {
        paused=false
        scope.launch {
            if(!paused){
                music.resume()
                room.resume()
            }
        }
    }
}
