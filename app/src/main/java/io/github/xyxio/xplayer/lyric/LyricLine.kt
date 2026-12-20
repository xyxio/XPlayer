package io.github.xyxio.xplayer.lyric

/**
 * 歌词行模型。移植自 APlayer（GPL-3.0）remix.myplayer.lyric 包，
 * 去掉序列化与字符串资源依赖，适配 Compose 渲染。
 */
sealed class LyricLine {
    /** 这行歌词的开始时间（ms） */
    abstract val time: Long

    /** 整行歌词内容（纯文本） */
    abstract val content: String

    abstract val translation: String?

    abstract fun withTranslation(newTranslation: String?): LyricLine
}

data class SimpleLyricLine(
    override val time: Long,
    override val content: String,
    override val translation: String? = null,
) : LyricLine() {
    override fun withTranslation(newTranslation: String?) =
        SimpleLyricLine(time, content, newTranslation)
}

data class Word(
    val time: Long, // ms
    val content: String,
)

data class PerWordLyricLine(
    override val time: Long,
    val words: List<Word>,
    override val translation: String? = null,
) : LyricLine() {
    init {
        require(words.isNotEmpty() && time <= words[0].time)
    }

    override val content by lazy { words.joinToString("") { it.content } }

    override fun withTranslation(newTranslation: String?) =
        PerWordLyricLine(time, words, newTranslation)

    /**
     * @return 0..words.size 的进度值（可带小数，表示词内进度）
     */
    fun getProgress(time: Long, endTime: Long): Double {
        var index = words.binarySearchBy(time) { it.time }
        if (index >= 0) return index.toDouble()
        index = -(index + 1)
        if (index == 0) return 0.0
        val start = words[index - 1].time
        val end = if (index == words.size) endTime else words[index].time
        if (end <= start) return index.toDouble()
        return index - 1 + (time - start).toDouble() / (end - start)
    }
}
