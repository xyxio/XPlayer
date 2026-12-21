package io.github.xyxio.xplayer.video.asr

import android.content.Context
import io.github.xyxio.xplayer.ui.formatDuration
import java.io.File
import java.util.Locale

/** 一条识别出的字幕（毫秒） */
data class SubtitleCue(
    val startMs: Long,
    val endMs: Long,
    val text: String,
)

/** 生成的字幕文件（SRT / VTT），可交给 libmpv sub-add 加载 */
data class SubtitleFiles(
    val srt: File,
    val vtt: File,
    val cues: List<SubtitleCue>,
)

/** 语音转字幕进度 */
sealed interface AsrState {
    data object Idle : AsrState
    /** 解压/加载离线模型 */
    data object LoadingModel : AsrState
    /** 抽取音轨：progress 0f..1f */
    data class ExtractingAudio(val progress: Float = 0f) : AsrState
    /** 识别中：progress 0f..1f，partial 为当前临时文本 */
    data class Recognizing(val progress: Float, val partial: String = "") : AsrState
    data class Done(val cueCount: Int, val subtitle: SubtitleFiles) : AsrState
    data class Failed(val message: String) : AsrState
}

/**
 * 离线语音识别（视频 → 字幕），仿 B 站「AI 字幕」：
 * 1) 把内置的 Vosk 中文小模型从 assets 解压到 filesDir/asr-model（仅首次）
 * 2) 用 libmpv 的 ao=pcm 把视频音轨导出成 16kHz 单声道 s16le PCM（复用已内置的 FFmpeg 解码器，支持任意音轨格式）
 * 3) Vosk Recognizer 按 16k 采样率流式识别，取词级时间戳合并成行
 * 4) 生成 SRT / VTT 字幕文件缓存到 filesDir/subtitles/<视频id>/，同时写入同名 .srt 供本地播放器复用
 */
class AsrEngine(private val context: Context) {

    private val modelDir = File(context.filesDir, "asr-model")
    private val subtitleRoot = File(context.filesDir, "subtitles")

    /** 模型是否已就绪 */
    fun isModelReady(): Boolean = modelDir.isDirectory && File(modelDir, "am/final.mdl").isFile

    /** 解压内置 Vosk 模型（幂等，首次约需几秒） */
    @Synchronized
    fun ensureModel(onProgress: ((Int) -> Unit)? = null): File {
        if (isModelReady()) return modelDir
        val assets = context.assets
        val names = assets.list("")?.toList() ?: emptyList()
        val zipName = names.firstOrNull { it.startsWith("vosk-model") && it.endsWith(".zip") }
            ?: throw IllegalStateException("安装包内未找到 Vosk 中文模型（assets/vosk-model-*.zip）")
        val tmpZip = File(context.cacheDir, zipName)
        if (!tmpZip.isFile || tmpZip.length() <= 0) {
            assets.open(zipName).use { ins -> tmpZip.outputStream().use { out -> ins.copyTo(out) } }
        }
        val tmpDir = File(context.cacheDir, "asr-unzip")
        tmpDir.deleteRecursively()
        tmpDir.mkdirs()
        var count = 0
        java.util.zip.ZipInputStream(tmpZip.inputStream().buffered()).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                val target = File(tmpDir, entry.name)
                if (entry.isDirectory) {
                    target.mkdirs()
                } else {
                    target.parentFile?.mkdirs()
                    target.outputStream().use { out -> zis.copyTo(out) }
                    count++
                    if (count % 3 == 0) onProgress?.invoke(count)
                }
                zis.closeEntry()
            }
        }
        // zip 里有一层 vosk-model-small-cn-0.22/ 顶层目录，取出为 modelDir
        val root = tmpDir.listFiles()?.firstOrNull { it.isDirectory } ?: tmpDir
        if (modelDir.exists()) modelDir.deleteRecursively()
        if (!root.renameTo(modelDir)) {
            root.copyRecursively(modelDir, overwrite = true)
            root.deleteRecursively()
        }
        runCatching { tmpZip.delete() }
        return modelDir
    }

    /**
     * 用 libmpv 导出 16kHz 单声道 s16le PCM 到 [outFile]。
     * 走独立 mpv 实例（vo=null、ao=pcm、untimed、无窗口），不影响正在播放的视频。
     */
    fun extractPcm(mpvPath: String, outFile: File, onProgress: ((Float) -> Unit)? = null) {
        outFile.parentFile?.mkdirs()
        outFile.delete()
        val m = `is`.xyz.mpv.MPV(context)
        m.setConfigDir(context.filesDir.path)
        m.setCacheDir(context.cacheDir.path)
        try {
            m.setOptionString("vo", "null")
            m.setOptionString("vid", "no")
            m.setOptionString("ao", "pcm")
            m.setOptionString("ao-pcm-file", outFile.absolutePath)
            m.setOptionString("ao-pcm-waveheader", "no")
            m.setOptionString("audio-samplerate", "16000")
            m.setOptionString("audio-channels", "mono")
            // 注意：mpv 的 audio-format 合法值为 u8/s16/s32/float/double（s16 即小端 16 位）；写 s16le 会被忽略并回退为 float
            m.setOptionString("audio-format", "s16")
            m.setOptionString("untimed", "yes")
            m.setOptionString("pause", "no")
            m.setOptionString("msg-level", "all=error")
            m.setOptionString("cache", "no")
            m.setOptionString("demuxer-max-bytes", "8M")
            m.command("loadfile", mpvPath)
            // 轮询直到 eof 或超时（长视频上限 30 分钟）
            val deadline = System.currentTimeMillis() + 30 * 60_000L
            var lastSize = -1L
            var stable = 0
            while (System.currentTimeMillis() < deadline) {
                Thread.sleep(300)
                val eof = runCatching { m.getPropertyBoolean("eof-reached") ?: false }.getOrDefault(false)
                val size = outFile.length()
                val dur = runCatching { m.getPropertyDouble("duration") ?: 0.0 }.getOrDefault(0.0)
                val pos = runCatching { m.getPropertyDouble("time-pos") ?: 0.0 }.getOrDefault(0.0)
                if (dur > 0 && pos > 0) onProgress?.invoke((pos / dur).toFloat().coerceIn(0f, 1f))
                if (eof) break
                if (size == lastSize) { stable++; if (stable > 20) break } else { stable = 0; lastSize = size }
            }
        } finally {
            runCatching { m.close() }
        }
        if (!outFile.isFile || outFile.length() < 3200) {
            throw IllegalStateException("视频没有可识别的音轨（或音轨为空）")
        }
    }

    /**
     * 识别 PCM 并生成字幕。
     * @param onProgress 0f..1f
     * @param onPartial 临时识别文本
     */
    fun recognizeToSubtitles(
        pcmFile: File,
        outDir: File,
        baseName: String,
        onProgress: (Float) -> Unit = {},
        onPartial: (String) -> Unit = {},
        isCancelled: () -> Boolean = { false },
    ): SubtitleFiles {
        val modelPath = ensureModel().absolutePath
        outDir.mkdirs()
        val allWords = mutableListOf<TimedWord>()
        val model = org.vosk.Model(modelPath)
        try {
            val rec = org.vosk.Recognizer(model, 16000f)
            rec.setWords(true)
            rec.setEndpointerDelays(0.3f, 0.6f, 1.0f)
            // 若带 RIFF/WAVE 头则跳过，定位到 data 块
            val dataOffset = wavDataOffset(pcmFile)
            val totalBytes = (pcmFile.length() - dataOffset).coerceAtLeast(1)
            val chunk = 3200 // 100ms @16k mono s16
            val buf = ByteArray(chunk)
            var done = 0L
            pcmFile.inputStream().buffered().use { rawIns ->
                if (dataOffset > 0) rawIns.skipNBytes(dataOffset)
                val ins = rawIns
                while (true) {
                    if (isCancelled()) break
                    var n = 0
                    while (n < chunk) {
                        val r = ins.read(buf, n, chunk - n)
                        if (r < 0) break
                        n += r
                    }
                    if (n <= 0) break
                    done += n
                    val hasEnd = rec.acceptWaveForm(buf, n)
                    val p = (done.toFloat() / totalBytes).coerceIn(0f, 1f)
                    onProgress(p)
                    if (hasEnd) {
                        allWords += parseVoskWords(rec.result)
                        onPartial("")
                    } else {
                        val partial = runCatching { rec.partialResult }.getOrNull() ?: ""
                        val pt = extractText(partial)
                        if (pt.isNotBlank()) onPartial(pt)
                    }
                }
            }
            // 收尾：finalResult
            val finalRes = runCatching { rec.finalResult }.getOrNull() ?: ""
            allWords += parseVoskWords(finalRes)
            runCatching { rec.close() }
        } finally {
            runCatching { model.close() }
        }
        val cues = buildCues(allWords)
        return writeSubtitleFiles(cues, outDir, baseName)
    }

    /** 带起止时间的词 */
    private data class TimedWord(val startMs: Long, val endMs: Long, val word: String)

    /** 解析 Vosk JSON 的词级结果：[{start,end,word,conf},...] */
    private fun parseVoskWords(json: String): List<TimedWord> {
        if (json.isBlank()) return emptyList()
        return try {
            val o = org.json.JSONObject(json)
            val arr = o.optJSONArray("result") ?: return emptyList()
            val out = mutableListOf<TimedWord>()
            for (i in 0 until arr.length()) {
                val w = arr.optJSONObject(i) ?: continue
                val word = w.optString("word", "").trim()
                if (word.isEmpty()) continue
                val s = (w.optDouble("start", 0.0) * 1000).toLong()
                val e = (w.optDouble("end", s / 1000.0 + 0.3) * 1000).toLong()
                out += TimedWord(s, e.coerceAtLeast(s + 80), word)
            }
            out
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun extractText(json: String): String = try {
        org.json.JSONObject(json).optString("partial", "").trim()
    } catch (_: Exception) { "" }

    /**
     * 用词级时间戳构建字幕行（不重叠、按语义/停顿切分）：
     * - 一行最多约 18 个汉字或 6 秒；遇到句末标点（。！？）强制断行；
     * - 词间停顿 > 1.1 秒也断行；
     * - 每行 start=首词 start，end=末词 end + 0.25s 停留，并截断到下一行 start 之前（避免重叠）。
     */
    private fun buildCues(words: List<TimedWord>): List<SubtitleCue> {
        if (words.isEmpty()) return emptyList()
        val sorted = words.sortedBy { it.startMs }
        // 1) 先合并连续词成原始行
        data class Raw(val start: Long, var end: Long, val words: MutableList<TimedWord>)
        val raws = mutableListOf<Raw>()
        var cur = Raw(sorted.first().startMs, sorted.first().endMs, mutableListOf(sorted.first()))
        fun flush() {
            if (cur.words.isNotEmpty()) raws += Raw(cur.start, cur.end, cur.words.toMutableList())
            cur = Raw(0, 0, mutableListOf())
        }
        for (i in 1 until sorted.size) {
            val w = sorted[i]
            val gap = w.startMs - cur.end
            val nextLen = textLength(cur.words) + w.word.length
            val curDur = cur.end - cur.start
            val endsSentence = cur.words.lastOrNull()?.word?.lastOrNull()?.let { it in "。！？!?" } ?: false
            val shouldBreak = gap > 900 || endsSentence || curDur > 4000 || nextLen > 12
            if (shouldBreak) {
                flush()
                cur = Raw(w.startMs, w.endMs, mutableListOf(w))
            } else {
                cur.words += w
                cur.end = w.endMs
            }
        }
        flush()
        if (raws.isEmpty()) return emptyList()
        // 2) 计算不重叠的时间区间
        val out = mutableListOf<SubtitleCue>()
        for ((i, r) in raws.withIndex()) {
            val nextStart = raws.getOrNull(i + 1)?.start ?: Long.MAX_VALUE
            var end = r.end + 200
            // 行时长至少 0.8s（但不超过下一行起点）
            end = maxOf(end, r.start + 800)
            if (nextStart != Long.MAX_VALUE) {
                end = minOf(end, nextStart - 30)
            }
            if (end <= r.start) end = r.start + 300
            val text = joinWords(r.words.map { it.word })
            if (text.isNotBlank()) out += SubtitleCue(r.start, end, text)
        }
        return out
    }

    private fun textLength(words: List<TimedWord>): Int = words.sumOf { it.word.length }

    /**
     * 拼接词：中文（CJK）词之间不加空格，英文/数字之间保留空格，中英之间视情况加空格。
     */
    private fun joinWords(words: List<String>): String {
        val sb = StringBuilder()
        for (w in words) {
            if (sb.isEmpty()) { sb.append(w); continue }
            val prev = sb.last()
            val first = w.first()
            val prevCjk = isCjk(prev)
            val curCjk = isCjk(first)
            val needSpace = when {
                prevCjk && curCjk -> false
                !prevCjk && !curCjk -> true
                else -> false
            }
            if (needSpace) sb.append(' ')
            sb.append(w)
        }
        return sb.toString()
    }

    private fun isCjk(c: Char): Boolean {
        val code = c.code
        return code in 0x4E00..0x9FFF || code in 0x3400..0x4DBF || code in 0xF900..0xFAFF ||
            code in 0x3000..0x303F || code in 0xFF00..0xFFEF
    }

    private fun writeSubtitleFiles(cues: List<SubtitleCue>, outDir: File, baseName: String): SubtitleFiles {
        outDir.mkdirs()
        val safe = baseName.replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank { "subtitle" }
        val srt = File(outDir, "$safe.srt")
        val vtt = File(outDir, "$safe.vtt")
        srt.writeText(buildSrt(cues), Charsets.UTF_8)
        vtt.writeText(buildVtt(cues), Charsets.UTF_8)
        return SubtitleFiles(srt, vtt, cues)
    }

    private fun srtTime(ms: Long): String {
        val t = ms.coerceAtLeast(0)
        return String.format(Locale.US, "%02d:%02d:%02d,%03d", t / 3600000, (t % 3600000) / 60000, (t % 60000) / 1000, t % 1000)
    }

    private fun vttTime(ms: Long): String {
        val t = ms.coerceAtLeast(0)
        return String.format(Locale.US, "%02d:%02d:%02d.%03d", t / 3600000, (t % 3600000) / 60000, (t % 60000) / 1000, t % 1000)
    }

    private fun buildSrt(cues: List<SubtitleCue>): String = buildString {
        cues.forEachIndexed { i, c ->
            append(i + 1).append('\n')
            append(srtTime(c.startMs)).append(" --> ").append(srtTime(c.endMs)).append('\n')
            append(c.text).append('\n').append('\n')
        }
    }

    private fun buildVtt(cues: List<SubtitleCue>): String = buildString {
        append("WEBVTT\n\n")
        cues.forEachIndexed { i, c ->
            append(i + 1).append('\n')
            append(vttTime(c.startMs)).append(" --> ").append(vttTime(c.endMs)).append('\n')
            append(c.text).append('\n').append('\n')
        }
    }

    /** 字幕缓存目录：filesDir/subtitles/<videoId>/ */
    fun cacheDirFor(videoId: Long): File = File(subtitleRoot, videoId.toString())

    /** 读取已缓存字幕（SRT 解析成 cue 列表，用于再次打开视频时直接显示） */
    fun loadCached(videoId: Long): List<SubtitleCue>? {
        val dir = cacheDirFor(videoId)
        val srt = dir.listFiles()?.firstOrNull { it.name.endsWith(".srt") } ?: return null
        if (!srt.isFile) return null
        return parseSrt(srt.readText(Charsets.UTF_8)).takeIf { it.isNotEmpty() }
    }

    private fun parseSrt(text: String): List<SubtitleCue> {
        val out = mutableListOf<SubtitleCue>()
        val blocks = text.replace("\r\n", "\n").split(Regex("\n\\s*\n"))
        for (b in blocks) {
            val lines = b.trim().split('\n')
            if (lines.size < 2) continue
            val timeLine = lines.firstOrNull { it.contains("-->") } ?: continue
            val parts = timeLine.split("-->").map { it.trim() }
            if (parts.size != 2) continue
            val st = parseSrtTime(parts[0]) ?: continue
            val en = parseSrtTime(parts[1]) ?: continue
            val textLines = lines.dropWhile { it != timeLine }.drop(1).filter { it.isNotBlank() }
            if (textLines.isNotEmpty()) out += SubtitleCue(st, en, textLines.joinToString(" "))
        }
        return out
    }

    private fun parseSrtTime(s: String): Long? {
        val m = Regex("(\\d+):(\\d+):(\\d+)[,.](\\d+)").find(s) ?: return null
        val (h, mi, se, ms) = m.destructured
        return h.toLong() * 3600000 + mi.toLong() * 60000 + se.toLong() * 1000 + ms.padEnd(3, '0').take(3).toLong()
    }

    /** 若文件以 RIFF 开头则返回 data 块起点，否则 0（纯 PCM） */
    private fun wavDataOffset(file: File): Long {
        return try {
            file.inputStream().use { ins ->
                val head = ByteArray(12)
                if (ins.read(head) < 12) return 0
                if (!(head[0] == 'R'.code.toByte() && head[1] == 'I'.code.toByte() &&
                            head[2] == 'F'.code.toByte() && head[3] == 'F'.code.toByte())) return 0
                var pos = 12L
                val chunkHdr = ByteArray(8)
                while (ins.read(chunkHdr) == 8) {
                    val id = String(chunkHdr, 0, 4, Charsets.US_ASCII)
                    val size = (chunkHdr[4].toLong() and 0xFF) or
                        ((chunkHdr[5].toLong() and 0xFF) shl 8) or
                        ((chunkHdr[6].toLong() and 0xFF) shl 16) or
                        ((chunkHdr[7].toLong() and 0xFF) shl 24)
                    pos += 8
                    if (id == "data") return pos
                    val skip = size + (size and 1)
                    val skipped = ins.skip(skip)
                    if (skipped < skip) return 0
                    pos += skipped
                }
                0
            }
        } catch (_: Exception) {
            0
        }
    }
}
