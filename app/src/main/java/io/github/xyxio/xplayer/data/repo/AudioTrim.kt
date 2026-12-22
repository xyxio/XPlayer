package io.github.xyxio.xplayer.data.repo

import android.content.Context
import `is`.xyz.mpv.MPV
import java.io.File

/**
 * 音频裁剪：用独立 libmpv 实例把 [srcPath] 的 [startMs]–[endMs] 段落
 * 以 44.1kHz 立体声 s16 PCM 导出，再补 WAV 头成可播放的 .wav 文件。
 * 复用 AsrEngine 同款 ao=pcm 通道（支持任意源格式：mp3/flac/m4a…）。
 */
object AudioTrim {

    fun trimToWav(context: Context, srcPath: String, startMs: Long, endMs: Long, outFile: File,
                  onProgress: (Float) -> Unit = {}) {
        outFile.parentFile?.mkdirs()
        outFile.delete()
        val lengthSec = ((endMs - startMs).coerceAtLeast(500)) / 1000.0
        val expectedBytes = (44100L * 2 * 2 * lengthSec).toLong()
        val m = MPV(context)
        m.setConfigDir(context.filesDir.path)
        m.setCacheDir(context.cacheDir.path)
        try {
            m.setOptionString("vo", "null")
            m.setOptionString("vid", "no")
            m.setOptionString("ao", "pcm")
            m.setOptionString("ao-pcm-file", outFile.absolutePath)
            m.setOptionString("ao-pcm-waveheader", "no")
            m.setOptionString("audio-samplerate", "44100")
            m.setOptionString("audio-channels", "stereo")
            // 注意：合法值是 s16（s16le 会被忽略回退 float）
            m.setOptionString("audio-format", "s16")
            m.setOptionString("untimed", "yes")
            m.setOptionString("pause", "no")
            m.setOptionString("msg-level", "all=error")
            m.setOptionString("cache", "no")
            m.setOptionString("demuxer-max-bytes", "8M")
            m.setOptionString("start", (startMs / 1000.0).toString())
            m.setOptionString("length", lengthSec.toString())
            m.command("loadfile", srcPath)
            val deadline = System.currentTimeMillis() + 10 * 60_000L
            var lastSize = -1L
            var stable = 0
            while (System.currentTimeMillis() < deadline) {
                Thread.sleep(200)
                val eof = runCatching { m.getPropertyBoolean("eof-reached") ?: false }.getOrDefault(false)
                val size = outFile.length()
                onProgress((size.toFloat() / expectedBytes).coerceIn(0f, 1f))
                if (eof) break
                if (size == lastSize) { stable++; if (stable > 25) break } else { stable = 0; lastSize = size }
            }
        } finally {
            runCatching { m.close() }
        }
        val pcm = File(outFile.parentFile, outFile.name)
        if (!pcm.isFile || pcm.length() < 3200) {
            throw IllegalStateException("裁剪失败：未能导出音频数据")
        }
        writeWavHeader(pcm, 44100, 2, 16)
    }

    /** 在裸 PCM 文件头前补 44 字节标准 WAV 头 */
    private fun writeWavHeader(pcm: File, sampleRate: Int, channels: Int, bits: Int) {
        val data = pcm.readBytes()
        val dataLen = data.size
        val byteRate = sampleRate * channels * bits / 8
        val blockAlign = channels * bits / 8
        val header = java.io.ByteArrayOutputStream(44).apply {
            val w = { b: Int -> write(b); write(b shr 8); write(b shr 16); write(b shr 24) }
            val w16 = { b: Int -> write(b); write(b shr 8) }
            write('R'.code); write('I'.code); write('F'.code); write('F'.code)
            w(36 + dataLen)
            write('W'.code); write('A'.code); write('V'.code); write('E'.code)
            write('f'.code); write('m'.code); write('t'.code); write(' '.code)
            w(16); w16(1); w16(channels); w(sampleRate); w(byteRate); w16(blockAlign); w16(bits)
            write('d'.code); write('a'.code); write('t'.code); write('a'.code)
            w(dataLen)
        }.toByteArray()
        java.io.RandomAccessFile(pcm, "rw").use { raf ->
            raf.setLength(0)
            raf.write(header)
            raf.write(data)
        }
    }
}
