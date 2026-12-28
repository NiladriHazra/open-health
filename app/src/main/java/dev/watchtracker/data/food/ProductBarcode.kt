package dev.watchtracker.data.food

/** Keep leading zeroes and reject unrelated scanner results (e.g. QR URLs). */
internal object ProductBarcode {
    fun digits(text: String) = text.filterNot { it == '-' || it.isWhitespace() }

    fun valid(text: String): Boolean {
        val code = digits(text)
        if (code.length !in setOf(8, 12, 13, 14) || code.any { it !in '0'..'9' } || code.all { it == '0' }) return false
        return checksum(code) || (code.length == 8 && code.first() in "01" && checksum(expandUpcE(code)))
    }

    private fun checksum(code: String): Boolean =
        code.reversed().mapIndexed { index, c -> (c - '0') * if (index % 2 == 0) 1 else 3 }.sum() % 10 == 0

    // The check digit on a compact UPC-E is calculated on its expanded UPC-A.
    private fun expandUpcE(code: String): String = when (code[6]) {
        '0', '1', '2' -> code.take(3) + code[6] + "0000" + code.substring(3, 6)
        '3' -> code.take(4) + "00000" + code.substring(4, 6)
        '4' -> code.take(5) + "00000" + code[5]
        else -> code.take(6) + "0000" + code[6]
    } + code.last()
}
