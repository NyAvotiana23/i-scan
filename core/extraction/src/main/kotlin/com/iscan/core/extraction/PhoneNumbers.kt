package com.iscan.core.extraction

import com.google.i18n.phonenumbers.PhoneNumberMatch
import com.google.i18n.phonenumbers.PhoneNumberUtil
import com.google.i18n.phonenumbers.PhoneNumberUtil.PhoneNumberFormat

/** Phone number rules, so that the rest of the module does not depend on libphonenumber. */
interface PhoneNumbers {
    /** Valid numbers of [text]: as written, then in E.164 form. */
    fun find(text: String): List<Pair<String, String>>

    fun isValid(value: String): Boolean

    /** French numbers in national form with spaces, others in international form. Unknown values are unchanged. */
    fun format(value: String): String
}

/** @param region ISO code of the country of numbers written without a prefix. */
class LibPhoneNumbers(
    private val region: String = "FR",
) : PhoneNumbers {
    private val util = PhoneNumberUtil.getInstance()

    override fun find(text: String): List<Pair<String, String>> =
        matches(text).map { it.rawString() to util.format(it.number(), PhoneNumberFormat.E164) }

    override fun isValid(value: String): Boolean = wholeMatch(value) != null

    override fun format(value: String): String {
        val number = wholeMatch(value)?.number() ?: return value
        val style =
            if (number.countryCode == FRANCE) PhoneNumberFormat.NATIONAL else PhoneNumberFormat.INTERNATIONAL
        return util.format(number, style)
    }

    private fun wholeMatch(value: String): PhoneNumberMatch? =
        value.trim().let { text -> matches(text).singleOrNull { it.rawString() == text } }

    private fun matches(text: String): List<PhoneNumberMatch> =
        util.findNumbers(text, region, PhoneNumberUtil.Leniency.VALID, Long.MAX_VALUE).toList()

    private companion object {
        const val FRANCE = 33
    }
}
