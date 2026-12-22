package com.ninatube.app.playback

import android.content.Context
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs

/** Gestes sur l'image, en plus des boutons du lecteur. */
interface GestureActions {
    fun toggleControls()
    fun togglePlay()
    /** @param forward vrai pour avancer. */
    fun jump(forward: Boolean)
    /** Lecture accélérée tant que le doigt reste posé. */
    fun fast(enabled: Boolean)
    /** @param change part de la hauteur de l'écran parcourue, positive vers le haut. */
    fun volume(change: Float)
    fun brightness(change: Float)
}

class PlayerGestures(context: Context, private val actions: GestureActions) : View.OnTouchListener {
    /** Le glissement vertical ne règle volume et luminosité qu'en plein écran : ailleurs, il sert à défiler. */
    var slideEnabled = false

    private var width = 0
    private var height = 0
    private var fast = false

    private val detector = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(event: MotionEvent) = true

        override fun onSingleTapConfirmed(event: MotionEvent): Boolean {
            actions.toggleControls()
            return true
        }

        override fun onDoubleTap(event: MotionEvent): Boolean {
            when {
                event.x < width / 3f -> actions.jump(forward = false)
                event.x > width * 2 / 3f -> actions.jump(forward = true)
                else -> actions.togglePlay()
            }
            return true
        }

        override fun onLongPress(event: MotionEvent) {
            fast = true
            actions.fast(true)
        }

        override fun onScroll(start: MotionEvent?, event: MotionEvent, dx: Float, dy: Float): Boolean {
            if (!slideEnabled || start == null || height == 0 || abs(dy) < abs(dx)) return false
            // Les bords servent à faire apparaître les barres du système.
            if (start.y < height * 0.1f || start.y > height * 0.9f) return false
            if (start.x < width / 2f) actions.brightness(dy / height) else actions.volume(dy / height)
            return true
        }
    })

    override fun onTouch(view: View, event: MotionEvent): Boolean {
        width = view.width
        height = view.height
        detector.onTouchEvent(event)
        if (fast && (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL)) {
            fast = false
            actions.fast(false)
        }
        return true
    }
}
