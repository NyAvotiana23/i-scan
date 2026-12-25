package com.iscan.feature.export

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.iscan.core.model.ExportContent
import com.iscan.core.model.ExportResult
import com.iscan.core.model.ExportService
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

internal val ExportContent.mimeType: String
    get() =
        when (this) {
            ExportContent.FULL_ZIP, ExportContent.ZIP_WITHOUT_IMAGES -> "application/zip"
            ExportContent.CSV -> "text/csv"
            ExportContent.TXT -> "text/plain"
        }

internal val ExportContent.isZip: Boolean
    get() = this == ExportContent.FULL_ZIP || this == ExportContent.ZIP_WITHOUT_IMAGES

/** Opens the share sheet. The chosen application can read these files only, and only for a while. */
internal fun Context.shareIntent(result: ExportResult): Intent {
    val uris = result.files.map { FileProvider.getUriForFile(this, "$packageName.exports", it) }
    val send = if (uris.size == 1) sendOne(uris.single()) else sendAll(uris)
    send.type = result.content.mimeType
    send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    // The permission covers the addresses of the clip data.
    send.clipData =
        ClipData.newRawUri(null, uris.first()).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
    val receiver = Intent(this, ShareReceiver::class.java)
    val chosen = PendingIntent.getBroadcast(this, 0, receiver, PendingIntent.FLAG_IMMUTABLE)
    return Intent.createChooser(send, null, chosen.intentSender)
}

/** Told by Android that the user chose an application. Closing the share sheet without choosing shares nothing. */
internal class ShareReceiver : BroadcastReceiver() {
    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Dependencies {
        fun exportServiceToShare(): ExportService
    }

    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val service =
            EntryPointAccessors.fromApplication<Dependencies>(context.applicationContext).exportServiceToShare()
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                service.markShared()
            } finally {
                pending.finish()
            }
        }
    }
}

private fun sendOne(uri: Uri) = Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uri)

private fun sendAll(uris: List<Uri>) =
    Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
