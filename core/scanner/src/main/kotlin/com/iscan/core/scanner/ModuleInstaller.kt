package com.iscan.core.scanner

import com.google.android.gms.common.api.OptionalModuleApi
import com.google.android.gms.common.moduleinstall.InstallStatusListener
import com.google.android.gms.common.moduleinstall.ModuleInstallClient
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.android.gms.common.moduleinstall.ModuleInstallStatusUpdate
import com.google.android.gms.common.moduleinstall.ModuleInstallStatusUpdate.InstallState
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

private const val PERCENT = 100

/** [errorCode] is one of `ModuleInstallStatusCodes`. */
internal class ModuleDownloadException(
    val errorCode: Int,
) : Exception("Google Play services could not download the scanner")

/** Downloads [module], emits the progress in percent (null while unknown), then completes or fails. */
internal fun ModuleInstallClient.download(module: OptionalModuleApi): Flow<Int?> =
    callbackFlow {
        val listener =
            InstallStatusListener { update ->
                when (update.installState) {
                    InstallState.STATE_COMPLETED -> {
                        close()
                    }

                    InstallState.STATE_CANCELED, InstallState.STATE_FAILED -> {
                        close(
                            ModuleDownloadException(update.errorCode),
                        )
                    }

                    else -> {
                        trySend(update.percent())
                    }
                }
            }
        trySend(null)
        val request =
            ModuleInstallRequest
                .newBuilder()
                .addApi(module)
                .setListener(listener)
                .build()
        // The listener is not called when the module was installed in the meantime.
        if (installModules(request).await().areModulesAlreadyInstalled()) close()
        awaitClose { unregisterListener(listener) }
    }

private fun ModuleInstallStatusUpdate.percent(): Int? =
    progressInfo
        ?.takeIf { it.totalBytesToDownload > 0 }
        ?.let { (it.bytesDownloaded * PERCENT / it.totalBytesToDownload).toInt() }
