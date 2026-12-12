package io.valefor.data

import android.os.SystemClock
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.random.Random

/**
 * Espacia las peticiones a Instagram con pausa mínima + azar, para parecer una persona y no un bot.
 * La primera petición tras un rato sin actividad sale sin esperar. [await] admite una pausa más corta
 * para lotes de la misma vista (pasar historias de una cuenta).
 */
class Throttle(private val minMs: () -> Long) {
    private val mutex = Mutex()
    private var last = 0L

    suspend fun await(overrideMs: Long? = null) = mutex.withLock {
        val base = overrideMs ?: minMs()
        val wait = base + Random.nextLong(0, base / 2 + 1)
        val elapsed = SystemClock.elapsedRealtime() - last
        if (last != 0L && elapsed < wait) delay(wait - elapsed)
        last = SystemClock.elapsedRealtime()
    }
}
