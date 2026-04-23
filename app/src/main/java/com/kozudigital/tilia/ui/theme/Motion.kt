package com.kozudigital.tilia.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MotionScheme

/**
 * Paion expressive motion.
 * Uses MotionScheme.expressive() as the base with overridden easings that
 * lean snappier on enter and softer on exit — tuned for biometric reveals.
 */

val PaionEmphasizedEnter: Easing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)
val PaionEmphasizedExit: Easing = CubicBezierEasing(0.3f, 0.0f, 0.8f, 0.15f)
val PaionStandardDecel: Easing = CubicBezierEasing(0.0f, 0.0f, 0.2f, 1.0f)
val PaionStandardAccel: Easing = CubicBezierEasing(0.3f, 0.0f, 1.0f, 1.0f)

/**
 * Default expressive motion scheme used across the app.
 * Components that opt into M3 Expressive will pick this up via LocalMotionScheme.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
val PaionMotionScheme: MotionScheme = MotionScheme.expressive()
