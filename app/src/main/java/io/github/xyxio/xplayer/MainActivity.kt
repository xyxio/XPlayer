package io.github.xyxio.xplayer

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import io.github.xyxio.xplayer.data.repo.MediaRepository
import io.github.xyxio.xplayer.ui.library.LibraryScreen
import io.github.xyxio.xplayer.ui.library.LibraryViewModel
import io.github.xyxio.xplayer.ui.theme.XPlayerTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            XPlayerTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    XPlayerApp()
                }
            }
        }
    }
}

private fun requiredPermissions(): Array<String> = when {
    Build.VERSION.SDK_INT >= 33 ->
        arrayOf(Manifest.permission.READ_MEDIA_AUDIO, Manifest.permission.READ_MEDIA_VIDEO)
    else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
}

@Composable
fun XPlayerApp() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val repo = remember { MediaRepository.get(context) }
    val viewModel = remember { LibraryViewModel(repo) }

    var granted by remember {
        mutableStateOf(
            requiredPermissions().all {
                ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
            }
        )
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        granted = requiredPermissions().all {
            ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
        }
    }
    LaunchedEffect(Unit) {
        if (!granted) launcher.launch(requiredPermissions())
    }
    LaunchedEffect(granted) {
        if (granted) repo.scan()
    }

    if (granted) {
        LibraryScreen(viewModel)
    } else {
        androidx.compose.foundation.layout.Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = androidx.compose.ui.Alignment.Center,
        ) {
            androidx.compose.material3.Text("需要媒体读取权限，请允许后重进")
        }
    }
}
