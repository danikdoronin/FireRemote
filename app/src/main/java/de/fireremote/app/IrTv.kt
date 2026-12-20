package de.fireremote.app

import android.content.Context
import android.hardware.ConsumerIrManager

/** Fernseher, die per Infrarot-Sender des Handys gesteuert werden. */
enum class TvBrand(val label: String, val codes: TvCodes) {
    SAMSUNG(
        "Samsung TV",
        // Samsung32-Protokoll, Gerätecode E0E0
        TvCodes(
            power = 0xE0E040BFL, source = 0xE0E0807FL, menu = 0xE0E058A7L, home = 0xE0E09E61L,
            back = 0xE0E01AE5L, exit = 0xE0E0B44BL,
            up = 0xE0E006F9L, down = 0xE0E08679L, left = 0xE0E0A659L, right = 0xE0E046B9L, ok = 0xE0E016E9L,
            volUp = 0xE0E0E01FL, volDown = 0xE0E0D02FL, mute = 0xE0E0F00FL,
            chUp = 0xE0E048B7L, chDown = 0xE0E008F7L
        )
    ),
    LG(
        "LG TV",
        // NEC-Protokoll, Gerätecode 20DF
        TvCodes(
            power = 0x20DF10EFL, source = 0x20DFD02FL, menu = 0x20DFC23DL, home = 0x20DF3EC1L,
            back = 0x20DF14EBL, exit = 0x20DFDA25L,
            up = 0x20DF02FDL, down = 0x20DF827DL, left = 0x20DFE01FL, right = 0x20DF609FL, ok = 0x20DF22DDL,
            volUp = 0x20DF40BFL, volDown = 0x20DFC03FL, mute = 0x20DF906FL,
            chUp = 0x20DF00FFL, chDown = 0x20DF807FL
        )
    )
}

data class TvCodes(
    val power: Long, val source: Long, val menu: Long, val home: Long,
    val back: Long, val exit: Long,
    val up: Long, val down: Long, val left: Long, val right: Long, val ok: Long,
    val volUp: Long, val volDown: Long, val mute: Long,
    val chUp: Long, val chDown: Long
)

class IrTv(context: Context) {

    private val ir = context.getSystemService(Context.CONSUMER_IR_SERVICE) as? ConsumerIrManager

    val available: Boolean
        get() = runCatching { ir?.hasIrEmitter() == true }.getOrDefault(false)

    /** Sendet einen 32-Bit-Code (38 kHz, MSB zuerst). Blockiert ca. 0,1 s. */
    fun send(brand: TvBrand, code: Long) {
        val m = ir ?: return
        if (!available) return
        val p = ArrayList<Int>(68)
        when (brand) {
            TvBrand.SAMSUNG -> { p += 4500; p += 4500 }   // Samsung-Startsignal
            TvBrand.LG -> { p += 9000; p += 4500 }        // NEC-Startsignal
        }
        for (i in 31 downTo 0) {
            p += 560
            p += if ((code shr i) and 1L == 1L) 1690 else 560
        }
        p += 560; p += 46000                              // Stopbit + Pause
        m.transmit(38000, p.toIntArray())
    }
}
