package com.iscan.app

import android.app.Application
import android.content.Context
import androidx.test.runner.AndroidJUnitRunner
import dagger.hilt.android.testing.HiltTestApplication

/** Runs the tests in an application whose Hilt modules can be replaced. */
class HiltTestRunner : AndroidJUnitRunner() {
    override fun newApplication(
        loader: ClassLoader,
        className: String,
        context: Context,
    ): Application = super.newApplication(loader, HiltTestApplication::class.java.name, context)
}
