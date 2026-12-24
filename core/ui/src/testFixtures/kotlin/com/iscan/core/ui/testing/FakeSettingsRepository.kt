package com.iscan.core.ui.testing

import com.iscan.core.model.ReadingSettings
import com.iscan.core.model.SettingsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

class FakeSettingsRepository : SettingsRepository {
    override val reading = MutableStateFlow(ReadingSettings())

    override suspend fun setPhoneRegion(region: String) = reading.update { it.copy(phoneRegion = region) }

    override suspend fun setLabelLength(length: Int) = reading.update { it.copy(labelLength = length) }
}
