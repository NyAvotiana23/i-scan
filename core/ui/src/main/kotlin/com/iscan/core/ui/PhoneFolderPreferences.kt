package com.iscan.core.ui

import android.content.Context
import androidx.core.content.edit
import com.iscan.core.model.FolderPreferences
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject

private const val PREFERENCES = "folders"
private const val CURRENT = "current"
private const val OFFERED = "filingOffered"

class PhoneFolderPreferences
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
    ) : FolderPreferences {
        private val preferences get() = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

        override var current: Long?
            get() = preferences.getLong(CURRENT, 0L).takeIf { it > 0 }
            set(value) = preferences.edit { putLong(CURRENT, value ?: 0L) }

        override var wasFilingOffered: Boolean
            get() = preferences.getBoolean(OFFERED, false)
            set(value) = preferences.edit { putBoolean(OFFERED, value) }
    }

@Module
@InstallIn(SingletonComponent::class)
interface FolderPreferencesModule {
    @Binds
    fun folderPreferences(preferences: PhoneFolderPreferences): FolderPreferences
}
