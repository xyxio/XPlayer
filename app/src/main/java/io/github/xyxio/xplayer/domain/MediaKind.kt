package io.github.xyxio.xplayer.domain

/** 媒体类型：与 MediaTrack.kind 存储值对应 */
enum class MediaKind(val value: Int) {
    AUDIO(1),
    VIDEO(2),
    ;

    companion object {
        fun of(value: Int): MediaKind = entries.firstOrNull { it.value == value } ?: AUDIO
    }
}
