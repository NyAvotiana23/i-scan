package com.iscan.app

import android.app.Application
import com.iscan.core.model.OrphanCleaner
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class IScanApplication : Application() {
    @Inject
    lateinit var orphanCleaner: OrphanCleaner

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        scope.launch { orphanCleaner.removeOrphanFiles() }
    }
}
