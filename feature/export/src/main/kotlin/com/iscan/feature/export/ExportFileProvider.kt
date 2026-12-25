package com.iscan.feature.export

import androidx.core.content.FileProvider

/** Gives access to the exports only. Its own class, so that another module can declare a provider too. */
class ExportFileProvider : FileProvider(R.xml.export_paths)
