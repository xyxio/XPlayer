package io.github.xyxio.xplayer.video.asr

import android.content.Context
import android.os.SystemClock
import android.util.Log
import java.io.File
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.sqrt

private const val ASR_TAG = "AsrEngine"

/** 字幕缓存版本标记：识别引擎/参数有实质改进时递增，旧版生成的缓存（质量差）在读取时自动作废并清除，需重新识别 */
private const val CACHE_MARKER = ".engine-2"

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

    /** 常驻的 Vosk 模型实例：Model 只读、线程安全，可被多个 Recognizer 共享；避免每次识别都重新加载 66MB 模型 */
    @Volatile
    private var cachedModel: org.vosk.Model? = null

    @Synchronized
    private fun getModel(): org.vosk.Model {
        cachedModel?.let { return it }
        val m = org.vosk.Model(ensureModel().absolutePath)
        cachedModel = m
        return m
    }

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
     *
     * @param isCancelled 取消检查（每 300ms 轮询一次）
     */
    fun extractPcm(
        mpvPath: String,
        outFile: File,
        onProgress: ((Float) -> Unit)? = null,
        isCancelled: () -> Boolean = { false },
        expectedDurationMs: Long = 0L,
    ) {
        val t0 = SystemClock.elapsedRealtime()
        outFile.parentFile?.mkdirs()
        outFile.delete()
        val m = `is`.xyz.mpv.MPV(context)
        m.setConfigDir(context.filesDir.path)
        m.setCacheDir(context.cacheDir.path)
        var endReason = "timeout"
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
            // 轮询直到 eof / 已解出接近完整时长 / 超时（长视频上限 30 分钟）
            val deadline = System.currentTimeMillis() + 30 * 60_000L
            var lastSize = -1L
            var stable = 0
            var tick = 0
            while (System.currentTimeMillis() < deadline) {
                if (isCancelled()) { endReason = "cancelled"; break }
                Thread.sleep(300)
                val eof = runCatching { m.getPropertyBoolean("eof-reached") ?: false }.getOrDefault(false)
                val size = outFile.length()
                val dur = runCatching { m.getPropertyDouble("duration") ?: 0.0 }.getOrDefault(0.0)
                val pos = runCatching { m.getPropertyDouble("time-pos") ?: 0.0 }.getOrDefault(0.0)
                if (tick++ % 4 == 0) Log.i(ASR_TAG, "extract poll t=${SystemClock.elapsedRealtime() - t0}ms eof=$eof dur=$dur pos=$pos size=$size expectedByDur=${(dur * 32000).toLong()} expectedByTrack=${expectedDurationMs * 32}")
                if (dur > 0 && pos > 0) onProgress?.invoke((pos / dur).toFloat().coerceIn(0f, 1f))
                if (eof) { endReason = "eof"; break }
                // 16k 单声道 s16 = 32000 字节/秒（32 字节/毫秒）：已写出接近完整时长（差 < 0.1s）即可结束轮询，
                // 不必等 mpv 收尾刷新（实测收尾阶段会白等 5~18 秒才把最后几十毫秒写出并置 eof）。
                // 时长优先用曲目元数据（MediaStore/导入时记录的 durationMs），mpv 的 duration 属性作后备。
                val expectByTrack = expectedDurationMs * 32L
                val expectByDur = (dur * 32000.0).toLong()
                val expected = if (expectByTrack > 3200) expectByTrack else expectByDur
                // 裕量 0.5s（16000 字节）：MediaStore 的时长可能略大于实际音轨，mpv 尾部也会暂留最后约 0.1s 才刷盘。
                // 对字幕识别来说少最后 ≤0.5s 尾音无影响（通常为静音），却能把导出耗时从 ~19s 降到 <1s。
                if (expected > 3200 && size >= expected - 16000) {
                    endReason = "size-near-expected"
                    break
                }
                if (size == lastSize) { stable++; if (stable > 60) { endReason = "stall"; break } } else { stable = 0; lastSize = size }
            }
        } finally {
            runCatching { m.close() }
        }
        Log.i(ASR_TAG, "extractPcm end=$endReason elapsed=${SystemClock.elapsedRealtime() - t0}ms size=${outFile.length()}")
        if (isCancelled()) return
        if (!outFile.isFile || outFile.length() < 3200) {
            throw IllegalStateException("视频没有可识别的音轨（或音轨为空）")
        }
    }

    /**
     * 识别 PCM 并生成字幕。
     * 提速 / 提质要点：
     * - 复用常驻的 Vosk Model（不每次重新加载）；
     * - 使用 Vosk 默认断点参数（不调用 setEndpointerDelays：之前传入 0.3/0.6/1.0 会导致断句过早、漏字/多字/同音错字）；
     * - 先做一次轻量人声检测：静音或持续稳定的提示音/纯音（如彩条测试视频）直接给出明确原因，不白跑识别；
     * - 较长且有人声停顿的音频，在停顿处切段并用多个 Recognizer 共享 Model 并行识别，再按时间合并（只切在 ≥80ms 的静音处，不丢词）。
     * @param onProgress 0f..1f
     * @param onPartial 临时识别文本（仅单段模式实时回调）
     */
    fun recognizeToSubtitles(
        pcmFile: File,
        outDir: File,
        baseName: String,
        onProgress: (Float) -> Unit = {},
        onPartial: (String) -> Unit = {},
        isCancelled: () -> Boolean = { false },
    ): SubtitleFiles {
        val t0 = SystemClock.elapsedRealtime()
        val model = getModel()
        val tModel = SystemClock.elapsedRealtime()
        outDir.mkdirs()
        val dataOffset = wavDataOffset(pcmFile)
        val dataBytes = (pcmFile.length() - dataOffset).coerceAtLeast(0L)
        if (dataBytes < 3200) throw IllegalStateException("视频没有可识别的音轨（或音轨为空）")
        val totalSamples = (dataBytes / 2).toInt()
        val profile = analyzeVoiceProfile(pcmFile, dataOffset, totalSamples)
        if (!profile.hasSpeech) throw IllegalStateException(profile.reason)
        val tCheck = SystemClock.elapsedRealtime()

        val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        val durSec = totalSamples / 16000.0
        val wanted = ceil(durSec / 6.0).toInt().coerceAtLeast(1)
        val planned = if (durSec < 10.0) 1 else minOf(wanted, cores, 4)
        val bounds = if (planned <= 1) listOf(0, totalSamples) else chooseSplitSamples(profile.frameRms, totalSamples, planned)
        val actualSegments = bounds.size - 1

        val doneBytes = AtomicLong(0)
        val totalForProgress = totalSamples.toLong() * 2
        fun reportProgress() { onProgress((doneBytes.get().toFloat() / totalForProgress).coerceIn(0f, 1f)) }
        onProgress(0f)

        val workers: List<List<TimedWord>> = if (actualSegments <= 1) {
            listOf(
                recognizeRange(
                    model = model, pcmFile = pcmFile, dataOffset = dataOffset,
                    startSample = 0, endSample = totalSamples,
                    isCancelled = isCancelled,
                    onBytes = { n -> doneBytes.addAndGet(n); reportProgress() },
                    onPartial = onPartial,
                ),
            )
        } else {
            val pool = Executors.newFixedThreadPool(actualSegments) { r ->
                Thread(r, "xplayer-asr").apply { isDaemon = true }
            }
            try {
                val futures = bounds.zipWithNext().map { (start, end) ->
                    pool.submit<List<TimedWord>> {
                        recognizeRange(
                            model = model, pcmFile = pcmFile, dataOffset = dataOffset,
                            startSample = start, endSample = end,
                            isCancelled = isCancelled,
                            onBytes = { n -> doneBytes.addAndGet(n); reportProgress() },
                            onPartial = null,
                        )
                    }
                }
                futures.map { it.get() }
            } finally {
                pool.shutdownNow()
            }
        }
        val allWords = mutableListOf<TimedWord>()
        workers.forEach { allWords += it }
        val cancelled = isCancelled()
        val tRec = SystemClock.elapsedRealtime()
        val cues = if (cancelled) emptyList() else buildCues(allWords)
        val stat = "segments=$actualSegments bounds=${bounds.toList()} words=${allWords.size} cues=${cues.size} modelMs=${tModel - t0} voiceMs=${tCheck - tModel} recognizeMs=${tRec - tCheck} totalMs=${SystemClock.elapsedRealtime() - t0}"
        Log.i(ASR_TAG, "recognize done $stat")
        if (cancelled) {
            return SubtitleFiles(File(outDir, "$baseName.srt"), File(outDir, "$baseName.vtt"), emptyList())
        }
        if (cues.isEmpty()) {
            throw IllegalStateException("没有识别到语音内容（可能没有人声，或语音太轻/太短）")
        }
        return writeSubtitleFiles(cues, outDir, baseName)
    }

    /** 音频能量画像：帧级 RMS（20ms 一帧）与人声判断结果 */
    private class VoiceProfile(val hasSpeech: Boolean, val reason: String, val frameRms: FloatArray)

    /**
     * 轻量人声检测（只读一遍 PCM，几毫秒）：
     * - 几乎静音 → 直接判定无人声；
     * - 能量几乎恒定、没有停顿起伏（持续提示音/纯音，如彩条测试视频的 440Hz 音）→ 判定非人声；
     * - 正常语音/音乐（有停顿、有强弱变化）→ 继续交给 Vosk 识别（人声很轻也不误杀，宁可多跑一次识别）。
     */
    private fun analyzeVoiceProfile(file: File, dataOffset: Long, totalSamples: Int): VoiceProfile {
        val frameSamples = 320
        val buf = ByteArray(frameSamples * 2)
        val rmsList = ArrayList<Float>((totalSamples / frameSamples) + 1)
        var peak = 0f
        file.inputStream().buffered().use { ins ->
            if (dataOffset > 0) ins.skipNBytes(dataOffset)
            var remaining = totalSamples.toLong() * 2
            while (remaining >= buf.size) {
                var n = 0
                while (n < buf.size) {
                    val r = ins.read(buf, n, buf.size - n)
                    if (r < 0) break
                    n += r
                }
                if (n < buf.size) break
                remaining -= n
                var sum = 0.0
                var i = 0
                while (i < n) {
                    val s = ((buf[i].toInt() and 0xFF) or (buf[i + 1].toInt() shl 8)).toShort().toInt()
                    sum += s.toDouble() * s
                    i += 2
                }
                val rms = sqrt(sum / frameSamples).toFloat()
                rmsList += rms
                if (rms > peak) peak = rms
            }
        }
        val arr = rmsList.toFloatArray()
        if (arr.size < 4 || peak < 120f) return VoiceProfile(false, "音轨几乎是静音，没有检测到人声", arr)
        val thr = maxOf(80f, peak * 0.06f)
        var active = 0
        var actSum = 0.0
        var actSq = 0.0
        for (r in arr) if (r >= thr) { active++; actSum += r; actSq += r.toDouble() * r }
        if (active < 3) return VoiceProfile(false, "没有检测到人声（音轨里只有很小的背景声）", arr)
        val mean = actSum / active
        val cv = sqrt((actSq / active - mean * mean).coerceAtLeast(0.0)) / mean
        if (active.toDouble() / arr.size > 0.97 && cv < 0.12) {
            return VoiceProfile(false, "没有检测到人声（音轨只有持续的提示音/纯音）", arr)
        }
        return VoiceProfile(true, "", arr)
    }

    /**
     * 为并行识别挑选切分点（采样下标）：只在 ≥300ms 的句间停顿中心切，绝不切断词语。
     * 先在各段理想分界点 ±25% 段长内找最近停顿，找不到再放宽到 ±45%；仍然没有停顿就减少段数（该处不切）。
     */
    private fun chooseSplitSamples(frameRms: FloatArray, totalSamples: Int, segments: Int): List<Int> {
        val frameSamples = 320
        if (segments <= 1 || frameRms.isEmpty()) return listOf(0, totalSamples)
        val peak = frameRms.maxOrNull() ?: 0f
        if (peak <= 0f) return listOf(0, totalSamples)
        val quietThr = maxOf(60f, peak * 0.05f)
        val minRun = 15 // ≥300ms 才算句间停顿；词语内部的短暂弱音（≤200ms）不能作切点
        val pauses = ArrayList<Int>()
        var runStart = -1
        for (i in 0..frameRms.size) {
            val quiet = i < frameRms.size && frameRms[i] < quietThr
            if (quiet) {
                if (runStart < 0) runStart = i
            } else if (runStart >= 0) {
                if (i - runStart >= minRun) {
                    val center = ((runStart + i) / 2) * frameSamples
                    if (center > frameSamples * 8 && center < totalSamples - frameSamples * 8) pauses += center
                }
                runStart = -1
            }
        }
        if (pauses.isEmpty()) return listOf(0, totalSamples)
        val segLen = (totalSamples / segments).coerceAtLeast(1)
        val minSeg = maxOf(frameSamples * 20, segLen / 3)
        val bounds = mutableListOf(0)
        for (i in 1 until segments) {
            val ideal = totalSamples.toLong() * i / segments
            val prev = bounds.last()
            fun nearest(window: Double): Int {
                var best = -1
                var bestDist = Long.MAX_VALUE
                for (p in pauses) {
                    if (p <= prev + minSeg) continue
                    if (p >= totalSamples - minSeg / 2) continue
                    if (p in bounds) continue
                    val d = abs(p - ideal)
                    if (d <= segLen * window && d < bestDist) { bestDist = d; best = p }
                }
                return best
            }
            var cut = nearest(0.25)
            if (cut < 0) cut = nearest(0.45)
            if (cut > 0) bounds += cut
        }
        bounds += totalSamples
        return bounds
    }

    /**
     * 识别一段 PCM（采样区间 [startSample, endSample)）：返回词级时间戳（已换算为相对整段音频的毫秒）。
     * 使用 Vosk 默认断点参数；每 100ms 喂一次；支持取消。
     */
    private fun recognizeRange(
        model: org.vosk.Model,
        pcmFile: File,
        dataOffset: Long,
        startSample: Int,
        endSample: Int,
        isCancelled: () -> Boolean,
        onBytes: (Long) -> Unit,
        onPartial: ((String) -> Unit)?,
    ): List<TimedWord> {
        val out = mutableListOf<TimedWord>()
        // 上下文重叠：除第一段外，每段实际多读切点前 2.5s 的音频做“前文热身”，只保留时间戳 >= 切点的词。
        // Vosk 在小段开头缺少上下文时同音词容易判错（实测“字幕”会被识别成“侧目”），带 2~4s 前文后结果稳定正确。
        val readStart = if (startSample > 0) maxOf(0, startSample - 16000 * 5 / 2) else 0
        val baseMs = readStart * 1000L / 16000L
        val keepFromMs = startSample * 1000L / 16000L
        val skipBytes = (startSample - readStart) * 2L
        var readSoFar = 0L
        val rec = org.vosk.Recognizer(model, 16000f)
        rec.setWords(true)
        val chunk = 3200 // 100ms @16k mono s16
        val buf = ByteArray(chunk)
        fun addWords(json: String) {
            for (w in parseVoskWords(json)) {
                val ws = w.startMs + baseMs
                if (ws >= keepFromMs - 20) out += TimedWord(ws, w.endMs + baseMs, w.word)
            }
        }
        try {
            java.io.RandomAccessFile(pcmFile, "r").use { raf ->
                raf.seek(dataOffset + readStart * 2L)
                var remaining = (endSample - readStart) * 2L
                while (remaining > 0 && !isCancelled()) {
                    val toRead = minOf(chunk.toLong(), remaining).toInt()
                    var n = 0
                    while (n < toRead) {
                        val r = raf.read(buf, n, toRead - n)
                        if (r < 0) break
                        n += r
                    }
                    if (n <= 0) break
                    remaining -= n
                    // 进度只统计“目标区段”内的字节（不含前面多读的上下文）
                    val counted = when {
                        readSoFar + n <= skipBytes -> 0L
                        readSoFar >= skipBytes -> n.toLong()
                        else -> readSoFar + n - skipBytes
                    }
                    readSoFar += n
                    if (counted > 0) onBytes(counted)
                    if (rec.acceptWaveForm(buf, n)) {
                        addWords(rec.result)
                        onPartial?.invoke("")
                    } else if (onPartial != null) {
                        val pt = extractText(runCatching { rec.partialResult }.getOrNull() ?: "")
                        if (pt.isNotBlank()) onPartial(pt)
                    }
                }
            }
            addWords(rec.finalResult)
        } finally {
            runCatching { rec.close() }
        }
        return out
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
     * - 一行最多 16 个字符、时长不超过约 5.2 秒；遇到句末标点强制断行；
     * - 词间停顿 ≥ 600ms 视为句子结束并断行；停顿 ≥ 300ms 且当前行已有 10 字以上也断行（句间停顿更自然）；
     * - 每行 start=首词 start，end=末词 end + 0.2s 停留（至少 0.8s），并截断到下一行 start 之前（避免重叠）。
     */
    private fun buildCues(words: List<TimedWord>): List<SubtitleCue> {
        if (words.isEmpty()) return emptyList()
        val sorted = words.sortedBy { it.startMs }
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
            val curLen = textLength(cur.words)
            val nextLen = curLen + w.word.length
            val newDur = w.endMs - cur.start
            val endsSentence = cur.words.lastOrNull()?.word?.lastOrNull()?.let { it in "。！？!?" } ?: false
            val shouldBreak = gap >= 600 || (gap >= 300 && curLen >= 10) || endsSentence ||
                (nextLen > 16 && curLen >= 4) || (newDur > 5200 && curLen >= 4)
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
        val out = mutableListOf<SubtitleCue>()
        for ((i, r) in raws.withIndex()) {
            val nextStart = raws.getOrNull(i + 1)?.start ?: Long.MAX_VALUE
            var end = r.end + 200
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
        // 标记为当前引擎版本生成（M42 起：默认断点参数 + 并行分段 + 优化断行）
        runCatching { File(outDir, CACHE_MARKER).writeText("2", Charsets.UTF_8) }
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

    /**
     * 读取已缓存字幕（SRT 解析成 cue 列表，用于再次打开视频时直接显示）。
     * 旧版引擎（M41 及以前）生成的缓存没有 [CACHE_MARKER] 标记：质量差（断句错误/漏字/多字），
     * 读取时直接作废并删除，用户重新点「AI 识别字幕」即可得到改进后的结果。
     */
    fun loadCached(videoId: Long): List<SubtitleCue>? {
        val dir = cacheDirFor(videoId)
        if (!dir.isDirectory) return null
        if (!File(dir, CACHE_MARKER).isFile) {
            runCatching { dir.deleteRecursively() }
            Log.i(ASR_TAG, "loadCached invalidate legacy cache video=$videoId")
            return null
        }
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
