package io.github.xyxio.xplayer.lyric

import androidx.core.text.HtmlCompat
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import kotlin.math.roundToLong

/**
 * LRC 解析器。移植自 APlayer（GPL-3.0）remix.myplayer.lyric.LrcParser。
 * 支持标准 LRC、多时间戳行、[offset:] 标签、增强逐字（word<time>）与逐字（word[time]）格式。
 */
object LrcParser {

    // 增强型LRC：<mm:ss.xx>
    private val ENHANCED_WORD_TIME_TAG_REGEX = """<(\d+:){1,2}\d+(\.\d*)?>""".toRegex()
    // 逐字LRC：[mm:ss.xx]
    private val VERBATIM_WORD_TIME_TAG_REGEX = """\[(\d+:){1,2}\d+(\.\d*)?]""".toRegex()
    private val EMPTY_LINE_WITH_TIME_REGEX = """(\[(\d+:){1,2}\d+(\.\d*)?])*""".toRegex()

    /**
     * 一般格式: `mm:ss.xx`, `mm:ss.xxx`
     * @param offset 正数表示更早，负数表示更晚
     * @return 毫秒；失败返回 null
     */
    private fun parseTime(timeStr: String, offset: Long): Long? = runCatching {
        val parts = timeStr.split(':')
        val minutes = when (parts.size) {
            2 -> parts[0].toLong()
            3 -> parts[0].toLong() * 60 + parts[1].toLong()
            else -> throw IllegalArgumentException("Unknown time format")
        }
        val seconds = minutes * 60 + parts.last().toDouble()
        (seconds * 1000).roundToLong() - offset
    }.getOrNull()

    /** 解析增强型逐字歌词（word<time>） */
    private fun parseEnhancedWords(time: Long, offset: Long, content: String): LyricLine {
        val words = ArrayList<Word>()
        var currentTime = time
        var lastStart = 0
        var match = ENHANCED_WORD_TIME_TAG_REGEX.find(content)
            ?: return SimpleLyricLine(time, decodeEntities(content))
        while (true) {
            words.add(Word(currentTime, decodeEntities(content.substring(lastStart, match.range.first))))
            parseTime(match.value.substring(1, match.value.lastIndex), offset)?.let {
                if (it > currentTime) currentTime = it
            }
            lastStart = match.range.last + 1
            match = match.next() ?: break
        }
        words.add(Word(currentTime, decodeEntities(content.substring(lastStart))))
        return PerWordLyricLine(time, words)
    }

    /** 解析逐字 LRC（word[time]），例如 `你[00:12.34]好[00:12.56]` */
    private fun parseVerbatimWords(time: Long, offset: Long, content: String): LyricLine {
        val words = ArrayList<Word>()
        var currentTime = time
        var lastStart = 0
        var match = VERBATIM_WORD_TIME_TAG_REGEX.find(content)
            ?: return SimpleLyricLine(time, decodeEntities(content))
        while (true) {
            val word = decodeEntities(content.substring(lastStart, match.range.first))
            if (word.isNotEmpty()) words.add(Word(currentTime, word))
            parseTime(match.value.substring(1, match.value.lastIndex), offset)?.let {
                if (it > currentTime) currentTime = it
            }
            lastStart = match.range.last + 1
            match = match.next() ?: break
        }
        val tail = decodeEntities(content.substring(lastStart))
        if (tail.isNotEmpty() || words.isEmpty()) words.add(Word(currentTime, tail))
        return PerWordLyricLine(time, words)
    }

    fun parse(data: ByteArray): List<LyricLine> = parse(decodeBytes(data))

    /** UTF-8（含 BOM）优先，失败回退 GBK —— 中文歌词文件最常见两种编码 */
    private fun decodeBytes(data: ByteArray): String {
        if (data.size >= 3 && data[0] == 0xEF.toByte() && data[1] == 0xBB.toByte() && data[2] == 0xBF.toByte()) {
            return String(data, 3, data.size - 3, StandardCharsets.UTF_8)
        }
        return runCatching {
            StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(java.nio.ByteBuffer.wrap(data)).toString()
        }.getOrElse {
            runCatching { String(data, Charset.forName("GBK")) }.getOrElse { String(data) }
        }
    }

    fun parse(data: String): List<LyricLine> {
        val lines = ArrayList<LyricLine>()
        var offset = 0L

        data.lines().forEach { line ->
            if (line.isBlank()) return@forEach
            if (!line.startsWith('[')) return@forEach // 忽略无时间戳行

            // [xxx] 标签行。仅当整行只有一个 [] 包裹时才按 tag 处理，
            // 避免误判 `词[00:12.34]` 这种逐字 LRC 行为 tag。
            if (line.endsWith(']')) {
                val firstClosing = line.indexOf(']')
                if (firstClosing == line.lastIndex) {
                    val tag = line.substring(1, line.lastIndex)
                    if (tag.startsWith("offset:")) {
                        offset = tag.substring(7).trim().toLongOrNull() ?: offset
                        return@forEach
                    }
                    if (!EMPTY_LINE_WITH_TIME_REGEX.matches(line)) return@forEach
                }
            }

            var index = 0
            val times = ArrayList<Long>()
            while (line.startsWith("[", index)) {
                val closing = line.indexOf(']', index)
                if (closing == -1) break
                parseTime(line.substring(index + 1, closing), offset)?.let { times.add(it) }
                index = closing + 1
            }

            val rawLineContent = line.substring(index)
            val lineContent = decodeEntities(rawLineContent)
            if (times.size == 1) {
                lines.add(
                    when {
                        ENHANCED_WORD_TIME_TAG_REGEX.containsMatchIn(rawLineContent) ->
                            parseEnhancedWords(times[0], offset, rawLineContent)
                        VERBATIM_WORD_TIME_TAG_REGEX.containsMatchIn(rawLineContent) ->
                            parseVerbatimWords(times[0], offset, rawLineContent)
                        else -> SimpleLyricLine(times[0], lineContent)
                    }
                )
            } else {
                times.forEach { lines.add(SimpleLyricLine(it, lineContent)) }
            }
        }
        return lines
    }

    /** 相同时间戳的两行，认为第二行是第一行的翻译 */
    fun mergeTranslations(lines: List<LyricLine>, translationEnabled: Boolean): List<LyricLine> {
        val combined = ArrayList<LyricLine>()
        lines.sortedBy { it.time }.forEach { line ->
            val last = combined.lastOrNull()
            if (last?.time == line.time) {
                if (translationEnabled && last.translation == null) {
                    combined[combined.lastIndex] = last.withTranslation(line.content)
                }
            } else {
                combined.add(line)
            }
        }
        return combined
    }

    /** 处理歌词中的 HTML 转义字符（如 &apos;） */
    private fun decodeEntities(text: String): String {
        if (!text.contains('&')) return text
        return HtmlCompat.fromHtml(text, HtmlCompat.FROM_HTML_MODE_LEGACY).toString()
    }
}
