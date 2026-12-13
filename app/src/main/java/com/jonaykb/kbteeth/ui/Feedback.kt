package com.jonaykb.kbteeth.ui

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.jonaykb.kbteeth.data.Store

/** Vibración y sonido al registrar. */
object Feedback {
    fun success(context: Context) {
        vibrate(context, longArrayOf(0, 35, 70, 35, 70, 140), intArrayOf(0, 160, 0, 200, 0, 255))
        tone(context, ToneGenerator.TONE_PROP_ACK, 220)
    }

    fun reject(context: Context) {
        vibrate(context, longArrayOf(0, 260), intArrayOf(0, 200))
        tone(context, ToneGenerator.TONE_PROP_NACK, 260)
    }

    /** Cambio de zona durante el cepillado: dos golpes cortos y fuertes ("ta-ta"). */
    fun zoneChange(context: Context) {
        vibrate(context, longArrayOf(0, 70, 90, 70), intArrayOf(0, 255, 0, 255))
        tone(context, ToneGenerator.TONE_PROP_BEEP, 90)
    }

    /** Cambio de cara (fuera → masticar → dentro → lengua): dos cortos y uno largo ("ta-ta-taaa"). */
    fun surfaceChange(context: Context) {
        vibrate(context, longArrayOf(0, 60, 80, 60, 80, 260), intArrayOf(0, 200, 0, 200, 0, 255))
        tone(context, ToneGenerator.TONE_PROP_BEEP2, 200)
    }

    fun start(context: Context) {
        vibrate(context, longArrayOf(0, 60), intArrayOf(0, 220))
        tone(context, ToneGenerator.TONE_PROP_BEEP, 120)
    }

    private fun vibrate(context: Context, timings: LongArray, amplitudes: IntArray) {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java).defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Vibrator::class.java)
        }
        if (!vibrator.hasVibrator()) return
        val effect = if (vibrator.hasAmplitudeControl()) {
            VibrationEffect.createWaveform(timings, amplitudes, -1)
        } else {
            VibrationEffect.createWaveform(timings, -1)
        }
        vibrator.vibrate(effect)
    }

    private fun tone(context: Context, type: Int, ms: Int) {
        if (!Store(context).feedbackSound) return
        runCatching {
            val tg = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 70)
            tg.startTone(type, ms)
            Handler(Looper.getMainLooper()).postDelayed({ tg.release() }, ms + 200L)
        }
    }
}
