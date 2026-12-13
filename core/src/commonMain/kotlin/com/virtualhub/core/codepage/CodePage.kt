package com.virtualhub.core.codepage

import com.virtualhub.core.ast.Codepage

/**
 * High-performance, zero-allocation codepage decoder for ESC/POS character streams.
 * Maps extended ASCII octets (0x80..0xFF) to UTF-16 characters according to the active table.
 */
object CodePageEngine {

    /**
     * Decode a single byte [b] using the selected [codepage].
     */
    fun decodeByte(b: Byte, codepage: Codepage): Char {
        val u = b.toInt() and 0xFF
        if (u < 0x80) {
            return u.toChar()
        }
        val idx = u - 0x80
        return when (codepage) {
            Codepage.PC437 -> PC437_TABLE[idx]
            Codepage.WPC1252 -> WPC1252_TABLE[idx]
            Codepage.PC858 -> PC858_TABLE[idx]
            Codepage.WINDOWS_1258 -> WIN1258_TABLE[idx]
            Codepage.TCVN3 -> TCVN3_TABLE[idx]
            else -> WPC1252_TABLE[idx]
        }
    }

    /**
     * Decodes a byte buffer into a UTF-16 String using the selected [codepage].
     */
    fun decode(bytes: ByteArray, offset: Int = 0, length: Int = bytes.size, codepage: Codepage): String {
        val sb = StringBuilder(length)
        for (i in offset until (offset + length)) {
            sb.append(decodeByte(bytes[i], codepage))
        }
        return sb.toString()
    }

    /**
     * Encodes a single Unicode [c] into a byte according to the active [codepage].
     * Returns ASCII bytes for 0x00..0x7F, mapped extended bytes for 0x80..0xFF, or '?' (0x3F) if unmapped.
     */
    fun encodeChar(c: Char, codepage: Codepage): Byte {
        val code = c.code
        if (code < 0x80) {
            return code.toByte()
        }
        val map = REVERSE_MAPS[codepage] ?: REVERSE_MAPS[Codepage.WPC1252]!!
        return map[c] ?: '?'.code.toByte()
    }

    /**
     * Encodes a UTF-16 String into a [ByteArray] according to the specified [codepage].
     */
    fun encode(text: String, codepage: Codepage): ByteArray {
        val out = ByteArray(text.length)
        for (i in text.indices) {
            out[i] = encodeChar(text[i], codepage)
        }
        return out
    }

    // Extended ASCII mapping for PC437 (Code page 437 - standard US/OEM)
    private val PC437_TABLE = charArrayOf(
        'Ç', 'ü', 'é', 'â', 'ä', 'à', 'å', 'ç', 'ê', 'ë', 'è', 'ï', 'î', 'ì', 'Ä', 'Å',
        'É', 'æ', 'Æ', 'ô', 'ö', 'ò', 'û', 'ù', 'ÿ', 'Ö', 'Ü', '¢', '£', '¥', '₧', 'ƒ',
        'á', 'í', 'ó', 'ú', 'ñ', 'Ñ', 'ª', 'º', '¿', '⌐', '¬', '½', '¼', '¡', '«', '»',
        '░', '▒', '▓', '│', '┤', '╡', '╢', '╖', '╕', '╣', '║', '╗', '╝', '╜', '╛', '┐',
        '└', '┴', '┬', '├', '─', '┼', '╞', '╟', '╚', '╔', '╩', '╦', '╠', '═', '╬', '╧',
        '╨', '╤', '╥', '╙', '╘', '╒', '╓', '╫', '╪', '┘', '┌', '█', '▄', '▌', '▐', '▀',
        'α', 'ß', 'Γ', 'π', 'Σ', 'σ', 'µ', 'τ', 'Φ', 'Θ', 'Ω', 'δ', '∞', 'φ', 'ε', '∩',
        '≡', '±', '≥', '≤', '⌠', '⌡', '÷', '≈', '°', '∙', '·', '√', 'ⁿ', '²', '■', ' '
    )

    // Extended ASCII mapping for WPC1252 (Windows-1252 Latin-1)
    private val WPC1252_TABLE = charArrayOf(
        '€', '\uFFFD', '‚', 'ƒ', '„', '…', '†', '‡', 'ˆ', '‰', 'Š', '‹', 'Œ', '\uFFFD', 'Ž', '\uFFFD',
        '\uFFFD', '‘', '’', '“', '”', '•', '–', '—', '˜', '™', 'š', '›', 'œ', '\uFFFD', 'ž', 'Ÿ',
        ' ', '¡', '¢', '£', '¤', '¥', '¦', '§', '¨', '©', 'ª', '«', '¬', '\u00AD', '®', '¯',
        '°', '±', '²', '³', '´', 'µ', '¶', '·', '¸', '¹', 'º', '»', '¼', '½', '¾', '¿',
        'À', 'Á', 'Â', 'Ã', 'Ä', 'Å', 'Æ', 'Ç', 'È', 'É', 'Ê', 'Ë', 'Ì', 'Í', 'Î', 'Ï',
        'Ð', 'Ñ', 'Ò', 'Ó', 'Ô', 'Õ', 'Ö', '×', 'Ø', 'Ù', 'Ú', 'Û', 'Ü', 'Ý', 'Þ', 'ß',
        'à', 'á', 'â', 'ã', 'ä', 'å', 'æ', 'ç', 'è', 'é', 'ê', 'ë', 'ì', 'í', 'î', 'ï',
        'ð', 'ñ', 'ò', 'ó', 'ô', 'õ', 'ö', '÷', 'ø', 'ù', 'ú', 'û', 'ü', 'ý', 'þ', 'ÿ'
    )

    // Extended ASCII mapping for PC858 (PC850 with Euro symbol at 0xD5)
    private val PC858_TABLE = charArrayOf(
        'Ç', 'ü', 'é', 'â', 'ä', 'à', 'å', 'ç', 'ê', 'ë', 'è', 'ï', 'î', 'ì', 'Ä', 'Å',
        'É', 'æ', 'Æ', 'ô', 'ö', 'ò', 'û', 'ù', 'ÿ', 'Ö', 'Ü', 'ø', '£', 'Ø', '×', 'ƒ',
        'á', 'í', 'ó', 'ú', 'ñ', 'Ñ', 'ª', 'º', '¿', '®', '¬', '½', '¼', '¡', '«', '»',
        '░', '▒', '▓', '│', '┤', 'Á', 'Â', 'À', '©', '╣', '║', '╗', '╝', '¢', '¥', '┐',
        '└', '┴', '┬', '├', '─', '┼', 'ã', 'Ã', '╚', '╔', '╩', '╦', '╠', '═', '╬', '¤',
        'ð', 'Ð', 'Ê', 'Ë', 'È', '€', 'Í', 'Î', 'Ï', '┘', '┌', '█', '▄', '¦', 'Ì', '▀',
        'Ó', 'ß', 'Ô', 'Ò', 'õ', 'Õ', 'µ', 'þ', 'Þ', 'Ú', 'Û', 'Ù', 'ý', 'Ý', '¯', '´',
        '\u00AD', '±', '‗', '¾', '¶', '§', '÷', '¸', '°', '¨', '·', '¹', '³', '²', '■', ' '
    )

    // Windows-1258 (Vietnamese with combining diacritics / tone marks)
    private val WIN1258_TABLE = charArrayOf(
        '€', '\uFFFD', '‚', 'ƒ', '„', '…', '†', '‡', 'ˆ', '‰', '\uFFFD', '‹', 'Œ', '\uFFFD', '\uFFFD', '\uFFFD',
        '\uFFFD', '‘', '’', '“', '”', '•', '–', '—', '˜', '™', '\uFFFD', '›', 'œ', '\uFFFD', '\uFFFD', 'Ÿ',
        ' ', '¡', '¢', '£', '¤', '¥', '¦', '§', '¨', '©', 'ª', '«', '¬', '\u00AD', '®', '¯',
        '°', '±', '²', '³', '´', 'µ', '¶', '·', '¸', '¹', 'º', '»', '¼', '½', '¾', '¿',
        'À', 'Á', 'Â', 'Ă', 'Ä', 'Å', 'Æ', 'Ç', 'È', 'É', 'Ê', 'Ë', '\u0300', 'Í', 'Î', 'Ï',
        'Đ', 'Ñ', '\u0309', 'Ó', 'Ô', 'Ơ', 'Ö', '×', 'Ø', 'Ù', 'Ú', 'Û', 'Ü', 'Ư', 'Þ', 'ß',
        'à', 'á', 'â', 'ă', 'ä', 'å', 'æ', 'ç', 'è', 'é', 'ê', 'ë', '\u0301', 'í', 'î', 'ï',
        'đ', 'ñ', '\u0303', 'ó', 'ô', 'ơ', 'ö', '÷', 'ø', 'ù', 'ú', 'û', 'ü', 'ư', '₫', 'ÿ'
    )

    // TCVN-3 (ABC) Legacy 1-byte Vietnamese charset
    private val TCVN3_TABLE = charArrayOf(
        'à', 'ả', 'ã', 'á', 'ạ', 'ă', 'ằ', 'ẳ', 'ẵ', 'ắ', 'ặ', 'â', 'ầ', 'ẩ', 'ẫ', 'ấ',
        'ậ', 'è', 'ẻ', 'ẽ', 'é', 'ẹ', 'ê', 'ề', 'ể', 'ễ', 'ế', 'ệ', 'ì', 'ỉ', 'ĩ', 'í',
        'ị', 'ò', 'ỏ', 'õ', 'ó', 'ọ', 'ô', 'ồ', 'ổ', 'ỗ', 'ố', 'ộ', 'ơ', 'ờ', 'ở', 'ỡ',
        'ớ', 'ợ', 'ù', 'ủ', 'ũ', 'ú', 'ụ', 'ư', 'ừ', 'ử', 'ữ', 'ứ', 'ự', 'ỳ', 'ỷ', 'ỹ',
        'ý', 'ỵ', 'đ', '§', '£', '¤', '¥', '¦', '©', '®', '«', '»', 'À', 'Ả', 'Ã', 'Á',
        'Ạ', 'Ă', 'Ằ', 'Ẳ', 'Ẵ', 'Ắ', 'Ặ', 'Â', 'Ầ', 'Ẩ', 'Ẫ', 'Ấ', 'Ậ', 'È', 'Ẻ', 'Ẽ',
        'É', 'Ẹ', 'Ê', 'Ề', 'Ể', 'Ễ', 'Ế', 'Ệ', 'Ì', 'Ỉ', 'Ĩ', 'Í', 'Ị', 'Ò', 'Ỏ', 'Õ',
        'Ó', 'Ọ', 'Ô', 'Ồ', 'Ổ', 'Ỗ', 'Ố', 'Ộ', 'Ơ', 'Ờ', 'Ở', 'Ỡ', 'Ớ', 'Ợ', 'Ù', ' '
    )

    private fun buildReverseMap(table: CharArray): Map<Char, Byte> {
        val map = HashMap<Char, Byte>(table.size)
        for (i in table.indices) {
            val ch = table[i]
            if (ch != '\uFFFD' && !map.containsKey(ch)) {
                map[ch] = (0x80 + i).toByte()
            }
        }
        return map
    }

    private val REVERSE_MAPS: Map<Codepage, Map<Char, Byte>> by lazy {
        mapOf(
            Codepage.PC437 to buildReverseMap(PC437_TABLE),
            Codepage.WPC1252 to buildReverseMap(WPC1252_TABLE),
            Codepage.PC858 to buildReverseMap(PC858_TABLE),
            Codepage.WINDOWS_1258 to buildReverseMap(WIN1258_TABLE),
            Codepage.TCVN3 to buildReverseMap(TCVN3_TABLE)
        )
    }
}
