package com.iscan.app

import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
                IScanNavHost()
            }
        }
    }
}
