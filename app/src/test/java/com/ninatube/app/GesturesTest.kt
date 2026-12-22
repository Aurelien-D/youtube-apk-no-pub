package com.ninatube.app

import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.ninatube.app.playback.GestureActions
import com.ninatube.app.playback.PlayerGestures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class GesturesTest {
    private val calls = mutableListOf<String>()
    private var volume = 0f
    private val view = View(ApplicationProvider.getApplicationContext()).apply { layout(0, 0, 900, 500) }
    private val gestures = PlayerGestures(view.context, object : GestureActions {
        override fun toggleControls() { calls += "boutons" }
        override fun togglePlay() { calls += "pause" }
        override fun jump(forward: Boolean) { calls += if (forward) "avance" else "recule" }
        override fun fast(enabled: Boolean) { calls += if (enabled) "vite" else "normal" }
        override fun volume(change: Float) { volume += change }
        override fun fill(enabled: Boolean) { calls += if (enabled) "remplir" else "entière" }
        override fun brightness(change: Float) { calls += "luminosité" }
    })
    private var downAt = 0L

    private fun send(action: Int, x: Float, y: Float = 250f) {
        if (action == MotionEvent.ACTION_DOWN) downAt = SystemClock.uptimeMillis()
        val event = MotionEvent.obtain(downAt, SystemClock.uptimeMillis(), action, x, y, 0)
        gestures.onTouch(view, event)
        event.recycle()
    }

    private fun idle(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    private fun tap(x: Float) {
        send(MotionEvent.ACTION_DOWN, x)
        idle(30)
        send(MotionEvent.ACTION_UP, x)
        idle(60)
    }

    @Test
    fun `touches simples, doubles et longues`() {
        tap(450f)
        idle(500)
        listOf(100f, 450f, 800f).forEach { x ->
            repeat(2) { tap(x) }
            idle(500)
        }
        send(MotionEvent.ACTION_DOWN, 450f)
        idle(1000)
        send(MotionEvent.ACTION_UP, 450f)
        idle(500)
        assertEquals(listOf("boutons", "recule", "pause", "avance", "vite", "normal"), calls)
    }

    @Test
    fun `glisser vers le haut a droite monte le volume, en plein ecran seulement`() {
        fun slide() {
            send(MotionEvent.ACTION_DOWN, 800f, 400f)
            (1..10).forEach { idle(20); send(MotionEvent.ACTION_MOVE, 800f, 400f - it * 20) }
            send(MotionEvent.ACTION_UP, 800f, 200f)
            idle(500)
        }
        slide()
        assertEquals(0f, volume)
        gestures.fullscreen = true
        slide()
        assertTrue("$volume", volume in 0.3f..0.45f)
        assertEquals(emptyList<String>(), calls)
    }

    /** Deux doigts, écartés de [from] puis de [to] pixels. */
    private fun pinch(from: Float, to: Float) {
        fun send(action: Int, spread: Float, pointers: Int = 2) {
            if (action == MotionEvent.ACTION_DOWN) downAt = SystemClock.uptimeMillis()
            val properties = Array(pointers) { MotionEvent.PointerProperties().apply { id = it; toolType = MotionEvent.TOOL_TYPE_FINGER } }
            val coords = Array(pointers) {
                MotionEvent.PointerCoords().apply { x = 450f + if (it == 0) -spread / 2 else spread / 2; y = 250f; pressure = 1f; size = 1f }
            }
            val event = MotionEvent.obtain(
                downAt, SystemClock.uptimeMillis(), action, pointers, properties, coords, 0, 0, 1f, 1f, 0, 0,
                InputDevice.SOURCE_TOUCHSCREEN, 0,
            )
            gestures.onTouch(view, event)
            event.recycle()
            idle(20)
        }
        val second = 1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT
        send(MotionEvent.ACTION_DOWN, from, pointers = 1)
        send(MotionEvent.ACTION_POINTER_DOWN or second, from)
        (1..10).forEach { send(MotionEvent.ACTION_MOVE, from + (to - from) * it / 10) }
        send(MotionEvent.ACTION_POINTER_UP or second, to)
        send(MotionEvent.ACTION_UP, to, pointers = 1)
        idle(500)
    }

    @Test
    fun `ecarter deux doigts remplit l'ecran, les rapprocher montre l'image entiere`() {
        pinch(200f, 700f)
        assertEquals("hors plein écran, sans effet", emptyList<String>(), calls)
        gestures.fullscreen = true
        pinch(200f, 700f)
        pinch(700f, 200f)
        assertEquals(listOf("remplir", "entière"), calls)
        assertEquals(0f, volume)
    }
}
