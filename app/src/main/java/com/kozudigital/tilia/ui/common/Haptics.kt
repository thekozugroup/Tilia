package com.kozudigital.tilia.ui.common

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import kotlin.math.roundToInt

/**
 * Tab-switch haptic trigger, ported 1:1 from Project Subzero's
 * `MainActivity.triggerTabSwitchHaptic`.
 *
 * `intensityPercent` is 0..100 — 0 means off. The mapping turns that into a
 * short (8–20 ms) one-shot vibration with amplitude 24..184. Short taps beat
 * `VibrationEffect.EFFECT_TICK` here because `EFFECT_TICK` is a fixed primitive
 * the OEM may tune beyond recognition; a calibrated one-shot lets us keep the
 * slider's 0..100 feel linear and predictable.
 */
fun triggerTabSwitchHaptic(context: Context, intensityPercent: Int) {
    val clamped = intensityPercent.coerceIn(0, 100)
    if (clamped <= 0) return
    val durationMs = (8f + (clamped * 0.12f)).roundToInt().toLong().coerceIn(8L, 20L)
    val amplitude = (24f + (clamped * 1.6f)).roundToInt().coerceIn(1, 255)

    val effect = VibrationEffect.createOneShot(durationMs, amplitude)

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val vm = context.getSystemService(VibratorManager::class.java)
        vm?.defaultVibrator?.vibrate(effect)
    } else {
        @Suppress("DEPRECATION")
        val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        vibrator?.vibrate(effect)
    }
}
