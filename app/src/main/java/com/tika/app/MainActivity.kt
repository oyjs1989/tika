package com.tika.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.tika.app.ui.AppRoot
import com.tika.app.ui.theme.TikaTheme

class MainActivity : ComponentActivity() {
    private var pendingImportUris by mutableStateOf<List<Uri>>(emptyList())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) {
            handleIncomingIntent(intent)
        }
        setContent {
            TikaTheme {
                AppRoot(
                    externalImportUris = pendingImportUris,
                    onExternalImportConsumed = { pendingImportUris = emptyList() }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    /**
     * 支持三种外部文件入口：
     * - ACTION_VIEW：文件管理器 / 微信「用其他应用打开」
     * - ACTION_SEND：分享单个文件给题卡
     * - ACTION_SEND_MULTIPLE：分享多个文件给题卡
     */
    @Suppress("DEPRECATION")
    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        val action = intent.action
        if (action != Intent.ACTION_VIEW &&
            action != Intent.ACTION_SEND &&
            action != Intent.ACTION_SEND_MULTIPLE
        ) {
            return
        }

        val uris = LinkedHashSet<Uri>()
        intent.data?.let { uris += it }
        when (val stream = intent.extras?.get(Intent.EXTRA_STREAM)) {
            is Uri -> uris += stream
            is Iterable<*> -> stream.filterIsInstance<Uri>().forEach { uris += it }
            is Array<*> -> stream.filterIsInstance<Uri>().forEach { uris += it }
        }
        intent.clipData?.let { clipData ->
            for (index in 0 until clipData.itemCount) {
                clipData.getItemAt(index).uri?.let { uris += it }
            }
        }

        if (uris.isNotEmpty()) {
            pendingImportUris = uris.toList()
        }
    }
}
