package cn.learn.quest

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.SoundPool

internal class GameAudio(context: Context) {
    private val pool = SoundPool.Builder().setMaxStreams(5).setAudioAttributes(
        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build()
    private val ready = mutableSetOf<Int>()
    private val samples: Map<Int,Int>
    private val theme = MediaPlayer.create(context,R.raw.meadow_theme)?.apply {
        isLooping = true
        setVolume(.32f,.32f)
    }
    private val starTheme=MediaPlayer.create(context,R.raw.star_theme)?.apply {isLooping=true;setVolume(.32f,.32f)}
    private var starActive=false
    private var musicEnabled=false
    fun star(active:Boolean){
        if(active==starActive)return
        starActive=active
        configure(musicEnabled,effects)
    }
    private var effects = false

    init {
        pool.setOnLoadCompleteListener { _,id,status -> if(status==0) ready.add(id) }
        samples = listOf(R.raw.jump_tone,R.raw.spark_shot,R.raw.item_chime,R.raw.hazard_tone,
            R.raw.toy_bell,R.raw.toy_flutter,R.raw.brick_knock).associateWith { pool.load(context,it,1) }
    }

    fun configure(music: Boolean, sounds: Boolean) {
        effects = sounds
        musicEnabled=music
        val current=if(starActive)starTheme else theme
        val previous=if(starActive)theme else starTheme
        if(previous?.isPlaying==true)previous.pause()
        if(music)current?.start() else if(current?.isPlaying==true)current.pause()
        if (!sounds) pool.autoPause()
    }

    fun play(resource: Int) {
        val id = samples[resource] ?: return
        if (effects && id in ready) pool.play(id,.65f,.65f,1,0,1f)
    }

    fun release() { starTheme?.release(); theme?.release(); pool.release() }
}
