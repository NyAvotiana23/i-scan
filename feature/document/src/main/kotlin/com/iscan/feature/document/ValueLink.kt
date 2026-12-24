package com.iscan.feature.document

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.net.toUri
import com.iscan.core.model.FieldRef
import com.iscan.core.model.FieldType
import com.iscan.core.ui.R as UiR

/** Another application that can use a value. None of them needs a permission. */
internal data class ValueLink(
    val kind: Kind,
    val address: String,
) {
    enum class Kind(
        val icon: Int,
        val label: Int,
    ) {
        /** Opens the dialer with the number: the user starts the call. */
        CALL(UiR.drawable.ui_call, R.string.document_call),
        WRITE(UiR.drawable.ui_mail, R.string.document_write),
        OPEN(UiR.drawable.ui_open_in_new, R.string.document_open),
    }

    fun toIntent(): Intent =
        when (kind) {
            Kind.CALL -> Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", address, null))

            Kind.WRITE -> Intent(Intent.ACTION_SENDTO, Uri.fromParts("mailto", address, null))

            // Browsers only declare « https », in lower case.
            Kind.OPEN -> Intent(Intent.ACTION_VIEW, address.toUri().normalizeScheme())
        }
}

/** Returns what can be done with [value], or null when it can only be copied. */
internal fun linkOf(
    field: FieldRef,
    value: String,
): ValueLink? =
    when ((field as? FieldRef.BuiltIn)?.type) {
        FieldType.PHONE -> ValueLink(ValueLink.Kind.CALL, value)
        FieldType.EMAIL -> ValueLink(ValueLink.Kind.WRITE, value)
        FieldType.WEBSITE, FieldType.SOCIAL -> webAddress(value)?.let { ValueLink(ValueLink.Kind.OPEN, it) }
        else -> null
    }

private val webScheme = Regex("^https?://\\S+$", RegexOption.IGNORE_CASE)

// An identifier such as « @nom » does not tell which site to open.
private val bareAddress = Regex("^[\\p{L}0-9-]+(\\.[\\p{L}0-9-]+)+(/\\S*)?$")

/** Address a browser can open: only web pages, whatever a QR code contains. */
internal fun webAddress(value: String): String? =
    when {
        webScheme.matches(value) -> value
        bareAddress.matches(value) -> "https://$value"
        else -> null
    }

/** Returns false when no application can open the link. */
internal fun Context.open(link: ValueLink): Boolean =
    try {
        startActivity(link.toIntent())
        true
    } catch (_: ActivityNotFoundException) {
        false
    }
