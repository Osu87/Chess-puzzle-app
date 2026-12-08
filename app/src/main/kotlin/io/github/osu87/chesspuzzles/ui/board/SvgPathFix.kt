package io.github.osu87.chesspuzzles.ui.board

import java.math.BigDecimal
import java.math.RoundingMode

/*
 * A workaround for a fault in AndroidSVG 1.4, the newest release there is.
 *
 * In SVG path data a "smooth" curve (S, s, T, t) leaves out its first control point. After a curve
 * of the same kind, that point mirrors the last control point of the curve before; after anything
 * else, it is the point the path has reached. AndroidSVG gets the second case wrong after a
 * horizontal or vertical line (H, h, V, v): it mirrors a control point left over from some earlier
 * curve, and the outline bulges where it should not. Six of the piece files have such a path
 * (cburnett wK, bK, wN, bN; fantasy wP, bP).
 *
 * So before a file is given to the library, every smooth curve that does not follow a curve of its
 * own kind is written out in full, with the control point the standard says it has. That includes
 * the ones after other segments, which the library draws correctly (eight more files have those):
 * written out they mean the same, and the rule stays simple. Nothing else in the file is touched.
 * Plain Kotlin, so it is tested on the JVM.
 */

/** [svg], the text of an SVG file, with the smooth curves in every path's `d` attribute written out in full. */
internal fun expandSmoothCurvesInSvg(svg: String): String =
    PathDataAttribute.replace(svg) { match ->
        val (prefix, quote, data) = match.destructured
        prefix + quote + (expandSmoothCurves(data) ?: data) + quote
    }

private val PathDataAttribute = Regex("""(\sd\s*=\s*)(["'])(.*?)\2""", RegexOption.DOT_MATCHES_ALL)

/**
 * The path data [d] with every smooth curve that does not follow a curve of its own kind written
 * as a full curve: `s` becomes `c`, `t` becomes `q`, with the reached point as the control point
 * that was left out. Everything else is copied as it is. Null if [d] is not well-formed path data.
 */
internal fun expandSmoothCurves(d: String): String? {
    val out = StringBuilder(d.length + 16)
    var copied = 0 // d up to here has been written to out
    var position = 0
    var command = ' ' // the command the next numbers belong to
    var previous = ' ' // the kind of the segment before, in lower case
    var restate = false // the segment before was rewritten, so its command letter no longer stands for this one
    var x = 0.0
    var y = 0.0
    var startX = 0.0
    var startY = 0.0
    val numbers = DoubleArray(7)

    while (true) {
        position = skipSeparators(d, position)
        if (position >= d.length) break

        val segmentStart = position
        val explicit = d[position].isLetter()
        if (explicit) {
            command = d[position]
            position++
        }
        val count = numbersTaken(command)
        // An unknown letter, numbers before any command, or numbers after "z".
        if (count < 0 || (!explicit && count == 0)) return null

        var numbersStart = -1
        for (index in 0 until count) {
            position = skipSeparators(d, position)
            if (index == 0) numbersStart = position
            val isFlag = command.lowercaseChar() == 'a' && (index == 3 || index == 4)
            val end = if (isFlag) flagEnd(d, position) else numberEnd(d, position)
            if (end < 0) return null
            numbers[index] = d.substring(position, end).toDouble()
            position = end
        }

        val kind = command.lowercaseChar()
        val relative = command.isLowerCase()
        val expand = (kind == 's' && previous != 'c' && previous != 's') || (kind == 't' && previous != 'q' && previous != 't')
        if (expand) {
            // Such a segment always has its letter: without one it would follow a segment of its own kind.
            out.append(d, copied, segmentStart)
            val full = if (kind == 's') 'c' else 'q'
            if (relative) {
                out.append(full).append("0 0 ")
            } else {
                out.append(full.uppercaseChar()).append(plain(x)).append(' ').append(plain(y)).append(' ')
            }
            copied = numbersStart
        } else if (restate && !explicit) {
            out.append(d, copied, segmentStart).append(command)
            copied = segmentStart
        }
        restate = expand

        // Where the path has got to.
        val baseX = if (relative) x else 0.0
        val baseY = if (relative) y else 0.0
        when (kind) {
            'm' -> {
                x = baseX + numbers[0]
                y = baseY + numbers[1]
                startX = x
                startY = y
            }
            'l', 't' -> {
                x = baseX + numbers[0]
                y = baseY + numbers[1]
            }
            'h' -> x = baseX + numbers[0]
            'v' -> y = baseY + numbers[0]
            'c' -> {
                x = baseX + numbers[4]
                y = baseY + numbers[5]
            }
            's', 'q' -> {
                x = baseX + numbers[2]
                y = baseY + numbers[3]
            }
            'a' -> {
                x = baseX + numbers[5]
                y = baseY + numbers[6]
            }
            'z' -> {
                x = startX
                y = startY
            }
        }
        previous = kind

        // More numbers after a "move to" are "line to"s.
        if (command == 'M') command = 'L' else if (command == 'm') command = 'l'
    }

    out.append(d, copied, d.length)
    return out.toString()
}

/** How many numbers the path command [command] takes, or -1 if there is no such command. */
private fun numbersTaken(command: Char): Int = when (command.lowercaseChar()) {
    'z' -> 0
    'h', 'v' -> 1
    'm', 'l', 't' -> 2
    's', 'q' -> 4
    'c' -> 6
    'a' -> 7
    else -> -1
}

private fun skipSeparators(d: String, from: Int): Int {
    var position = from
    while (position < d.length && (d[position].isWhitespace() || d[position] == ',')) position++
    return position
}

/** The end of the arc flag at [from], a single 0 or 1 that may run straight into the next number, or -1. */
private fun flagEnd(d: String, from: Int): Int =
    if (from < d.length && (d[from] == '0' || d[from] == '1')) from + 1 else -1

/** The end of the number at [from], or -1 if there is none. "1.5.5" is two numbers, as is "1-2". */
private fun numberEnd(d: String, from: Int): Int {
    var position = from
    if (position < d.length && (d[position] == '+' || d[position] == '-')) position++
    val digitsStart = position
    while (position < d.length && d[position] in '0'..'9') position++
    var digits = position - digitsStart
    if (position < d.length && d[position] == '.') {
        position++
        val fractionStart = position
        while (position < d.length && d[position] in '0'..'9') position++
        digits += position - fractionStart
    }
    if (digits == 0) return -1
    if (position < d.length && (d[position] == 'e' || d[position] == 'E')) {
        var exponent = position + 1
        if (exponent < d.length && (d[exponent] == '+' || d[exponent] == '-')) exponent++
        val exponentStart = exponent
        while (exponent < d.length && d[exponent] in '0'..'9') exponent++
        if (exponent > exponentStart) position = exponent
    }
    return position
}

/** [value] as path data takes it: no exponent, no more decimals than matter. */
private fun plain(value: Double): String {
    val rounded = BigDecimal(value).setScale(4, RoundingMode.HALF_UP).stripTrailingZeros()
    return if (rounded.signum() == 0) "0" else rounded.toPlainString()
}
