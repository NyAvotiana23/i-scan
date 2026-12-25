package com.iscan.app

import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import com.iscan.app.theme.IScanTheme
import dagger.hilt.android.AndroidEntryPoint
import java.util.Locale

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    /** The texts are in French only: those of Android and Material, such as the calendar, must match them. */
    override fun attachBaseContext(newBase: Context) {
        val french =
            Configuration().apply {
                setLocale(Locale.FRENCH)
                // Zero keeps the font size chosen on the phone.
                fontScale = 0f
            }
        super.attachBaseContext(newBase.createConfigurationContext(french))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            IScanTheme {
                // In landscape, the camera of the phone must not hide anything: the lists do not know about it.
                Box(
                    Modifier
                        .background(MaterialTheme.colorScheme.surface)
                        .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)),
                ) { IScanNavHost() }
            }
        }
    }
}
