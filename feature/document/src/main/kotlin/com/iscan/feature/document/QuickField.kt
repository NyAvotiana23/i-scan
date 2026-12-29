package com.iscan.feature.document

import androidx.annotation.StringRes
import com.iscan.core.model.FieldType

/**
 * Networks and contacts often printed beside a logo: the logo is not read, the name beside it is.
 * The user tells which logo it was, and the value becomes a real address.
 */
internal enum class QuickField(
    @param:StringRes val label: Int,
    val type: FieldType,
    /** Put before the identifier, unless the text already holds the address. */
    private val prefix: String,
    private val host: String,
) {
    INSTAGRAM(R.string.document_quick_instagram, FieldType.SOCIAL, "instagram.com/", "instagram.com"),
    FACEBOOK(R.string.document_quick_facebook, FieldType.SOCIAL, "facebook.com/", "facebook.com"),
    TIKTOK(R.string.document_quick_tiktok, FieldType.SOCIAL, "tiktok.com/@", "tiktok.com"),
    LINKEDIN(R.string.document_quick_linkedin, FieldType.SOCIAL, "linkedin.com/in/", "linkedin.com"),
    WHATSAPP(R.string.document_quick_whatsapp, FieldType.SOCIAL, "wa.me/", "wa.me"),
    WEBSITE(R.string.document_quick_website, FieldType.WEBSITE, "", ""),
    EMAIL(R.string.document_quick_email, FieldType.EMAIL, "", ""),
    ;

    /** OCR puts spaces in the middle of identifiers and addresses: none of them has any. */
    fun valueOf(text: String): String {
        val compact = text.filterNot(Char::isWhitespace)
        return when {
            host.isNotEmpty() && compact.contains(host, ignoreCase = true) -> compact
            this == WHATSAPP -> prefix + compact.filter(Char::isDigit)
            else -> prefix + compact.removePrefix("@")
        }
    }
}
