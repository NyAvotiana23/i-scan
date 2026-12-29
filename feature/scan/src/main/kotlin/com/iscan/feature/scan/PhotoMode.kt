package com.iscan.feature.scan

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.core.content.edit
import com.iscan.core.model.ScanLaunch
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import javax.inject.Inject

private const val PREFERENCES = "scan"
private const val IS_PHOTO = "isPhoto"
private const val PHOTOS = "photos"

/**
 * « Photo libre »: the camera of the phone, without the frame of the scanner. The user crops the image afterwards.
 *
 * Remembered on the phone, so that the choice is made once.
 */
interface PhotoMode {
    var isOn: Boolean

    /** Where the camera writes the next photo. The previous ones are already saved, or given up. */
    fun newPhoto(): Uri
}

class PhonePhotoMode
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
    ) : PhotoMode {
        private val preferences get() = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

        override var isOn: Boolean
            get() = preferences.getBoolean(IS_PHOTO, false)
            set(value) = preferences.edit { putBoolean(IS_PHOTO, value) }

        override fun newPhoto(): Uri {
            val folder = File(context.cacheDir, PHOTOS)
            folder.listFiles()?.forEach(File::delete)
            folder.mkdirs()
            val file = File(folder, "photo-${System.currentTimeMillis()}.jpg")
            return FileProvider.getUriForFile(context, "${context.packageName}.photos", file)
        }
    }

/** Opens the camera of the phone rather than the scanner. */
internal class PhotoLaunch(
    val uri: Uri,
) : ScanLaunch

/** Public so that interface tests can replace it. */
@Module
@InstallIn(SingletonComponent::class)
interface PhotoModeModule {
    @Binds
    fun photoMode(mode: PhonePhotoMode): PhotoMode
}

class PhotoFileProvider : FileProvider(R.xml.photo_paths)
