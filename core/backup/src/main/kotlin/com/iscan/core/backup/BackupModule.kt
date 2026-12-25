package com.iscan.core.backup

import android.content.Context
import android.content.Intent
import com.iscan.core.model.BackupService
import com.iscan.core.model.RestoredLibrary
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

internal fun interface AppRestarter {
    /** Closes the application and opens it again. */
    fun restart()
}

/** The only way to be sure that nothing keeps a file, a database or a setting of the former library. */
internal class ProcessRestarter
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
    ) : AppRestarter {
        override fun restart() {
            val launcher = context.packageManager.getLaunchIntentForPackage(context.packageName)?.component
            // Without a window, Android can refuse to open it: the user will.
            if (launcher != null) context.startActivity(Intent.makeRestartActivityTask(launcher))
            Runtime.getRuntime().exit(0)
        }
    }

/** Temporary files and facts about the application. */
internal class BackupWorkspace(
    private val context: Context,
) {
    val folder = File(context.filesDir, "backup")

    val appVersion: String
        get() =
            context.packageManager
                .getPackageInfo(context.packageName, 0)
                .versionName
                .orEmpty()

    fun databaseBytes(): Long = context.getDatabasePath(DATABASE_ENTRY).length()
}

@Module
@InstallIn(SingletonComponent::class)
internal interface BackupRestartModule {
    @Binds
    fun restarter(restarter: ProcessRestarter): AppRestarter

    @Binds
    fun restoredLibrary(opening: RestoredLibraryOpening): RestoredLibrary
}

/** Apart from the rest, so that a test can replace it. */
@Module
@InstallIn(SingletonComponent::class)
object BackupServiceModule {
    @Provides
    fun service(service: WorkManagerBackupService): BackupService = service
}

@Module
@InstallIn(SingletonComponent::class)
internal object BackupModule {
    @Provides
    @Singleton
    fun journal(
        @ApplicationContext context: Context,
    ): BackupJournal = BackupJournal(File(context.filesDir, "backup.json"))

    @Provides
    @Singleton
    fun swap(
        @ApplicationContext context: Context,
    ): LibrarySwap = LibrarySwap.of(context)

    @Provides
    fun workspace(
        @ApplicationContext context: Context,
    ): BackupWorkspace = BackupWorkspace(context)
}
