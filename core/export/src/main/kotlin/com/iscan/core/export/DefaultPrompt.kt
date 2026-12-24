package com.iscan.core.export

import android.content.res.Resources

/** The research prompt shipped with the application, which "Rétablir l'original" brings back. */
fun Resources.defaultResearchPrompt(): String =
    openRawResource(R.raw.export_default_prompt).bufferedReader().use { it.readText() }.trimEnd()
