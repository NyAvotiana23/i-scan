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
        matches(text).map { text.substring(it.start(), it.end()) to util.format(it.number(), PhoneNumberFormat.E164) }

    override fun isValid(value: String): Boolean = wholeMatch(value) != null

    override fun format(value: String): String {
        val number = wholeMatch(value)?.number() ?: return value
        val style =
            if (number.countryCode == FRANCE) PhoneNumberFormat.NATIONAL else PhoneNumberFormat.INTERNATIONAL
        return util.format(number, style)
    }

    private fun wholeMatch(value: String): PhoneNumberMatch? =
        value.trim().let { text -> matches(text).singleOrNull { it.start() == 0 && it.end() == text.length } }

    private fun matches(text: String): List<PhoneNumberMatch> =
        util.findNumbers(readable(text), region, PhoneNumberUtil.Leniency.VALID, Long.MAX_VALUE).toList()

    /** Same length as [text], so that the positions stay right. */
    private fun readable(text: String): String = text.replace(dot, ".").replace(slash, "|")

    private companion object {
        const val FRANCE = 33

        /** Dots used as decoration, which the library does not know. */
        val dot = Regex("[·•∙‧]")

        /** « 01 23 45 67 89/06 12 34 56 78 »: the library would read a single number. */
        val slash =
            Regex("(?<=[0-9]{2}[ .·•-]{0,3}[0-9]{2}[ .·•-]{0,3}[0-9]{2}$SPACE{0,2})/(?=$SPACE{0,2}(?:0[1-9]|\\+))")
    }
}
