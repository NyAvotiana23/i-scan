package com.iscan.core.model

import kotlinx.coroutines.flow.Flow

data class ReadingSettings(
    /** ISO code of the country of the phone numbers written without a prefix. */
    val phoneRegion: String = DEFAULT_PHONE_REGION,
    /** Longest label in the exported names. */
    val labelLength: Int = DEFAULT_LABEL_LENGTH,
) {
    companion object {
        const val DEFAULT_PHONE_REGION = "FR"
        const val DEFAULT_LABEL_LENGTH = 40
        val LABEL_LENGTHS = 20..60
    }
}

interface SettingsRepository {
    val reading: Flow<ReadingSettings>

    /** Existing documents keep their numbers until [FieldRepository.reapplyToDocuments]. */
    suspend fun setPhoneRegion(region: String)

    /** Keeps [length] within [ReadingSettings.LABEL_LENGTHS]. */
    suspend fun setLabelLength(length: Int)
}
