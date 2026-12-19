package de.fireremote.app

import android.content.Context
import android.hardware.ConsumerIrManager

/**
 * Samsung-TV über den Infrarot-Sender des Handys (z. B. Xiaomi).
 * Protokoll "Samsung32": 38 kHz, 32 Bit, MSB zuerst.
 */
class SamsungIr(context: Context) {

    private val ir = context.getSystemService(Context.CONSUMER_IR_SERVICE) as? ConsumerIrManager

    val available: Boolean
        get() = runCatching { ir?.hasIrEmitter() == true }.getOrDefault(false)

    /** Blockiert ca. 0,1 s – nicht im UI-Thread aufrufen. */
    fun send(code: Long) {
        val m = ir ?: return
        if (!available) return
        val p = ArrayList<Int>(68)
        p += 4500; p += 4500                      // Startsignal
        for (i in 31 downTo 0) {
            p += 560
            p += if ((code shr i) and 1L == 1L) 1690 else 560
        }
        p += 560; p += 46000                      // Stopbit + Pause
        m.transmit(38000, p.toIntArray())
    }

    object Codes {
        const val POWER = 0xE0E040BFL
        const val SOURCE = 0xE0E0807FL
        const val MENU = 0xE0E058A7L
        const val HOME = 0xE0E09E61L      // Smart Hub
        const val RETURN = 0xE0E01AE5L
        const val EXIT = 0xE0E0B44BL
        const val UP = 0xE0E006F9L
        const val DOWN = 0xE0E08679L
        const val LEFT = 0xE0E0A659L
        const val RIGHT = 0xE0E046B9L
        const val OK = 0xE0E016E9L
        const val VOL_UP = 0xE0E0E01FL
        const val VOL_DOWN = 0xE0E0D02FL
        const val MUTE = 0xE0E0F00FL
        const val CH_UP = 0xE0E048B7L
        const val CH_DOWN = 0xE0E008F7L
    }
}
