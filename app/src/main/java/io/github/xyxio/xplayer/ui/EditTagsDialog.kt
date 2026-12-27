package io.github.xyxio.xplayer.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * 编辑歌曲标签弹窗：**歌名（必填）+ 歌手**。
 *
 * M60 起只保留歌名、歌手两项，**不再编辑专辑**（保存时不改动数据库/播放元数据里的专辑字段，保持原值）。
 *
 * 两处入口共用同一套界面与校验（M59 起）：
 * - 歌单详情 ⋮ 菜单 →「编辑标签」（LibraryScreen，保存后写库、列表即时刷新）；
 * - 播放页右下角「编辑标签」按钮（PlayerScreen，保存后写库并同步刷新播放器元数据 → 播放页/迷你条/通知栏/锁屏标题跟着变）。
 *
 * @param initialTitle 当前歌名（必填，为空时「保存」禁用）
 * @param initialArtist 当前歌手（可空）
 * @param onConfirm 点「保存」回调（原始输入，调用方负责 trim 与写库）
 */
@Composable
fun EditTagsDialog(
    initialTitle: String,
    initialArtist: String?,
    onDismiss: () -> Unit,
    onConfirm: (title: String, artist: String?) -> Unit,
) {
    var title by remember(initialTitle, initialArtist) { mutableStateOf(initialTitle) }
    var artist by remember(initialTitle, initialArtist) { mutableStateOf(initialArtist ?: "") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("编辑标签") },
        text = {
            Column {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    singleLine = true,
                    label = { Text("歌名") },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = artist,
                    onValueChange = { artist = it },
                    singleLine = true,
                    label = { Text("歌手") },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(title, artist) },
                enabled = title.isNotBlank(),
            ) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}
