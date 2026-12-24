package com.iscan.core.extraction

import java.util.Locale

/** Top-level domains accepted without `www.` or `http://`. Short words such as `de` or `es` are left out. */
private val bareTlds =
    (
        "fr com net org eu be ch lu mc re gp mq gf nc pf yt io co info biz pro app dev tech shop immo " +
            "coop paris bzh alsace corsica"
    ).split(' ').toSet()

private val genericTlds =
    bareTlds +
        (
            "uk asso mobi name online site store boutique agency design studio restaurant photography photo " +
                "club cat xyz live life group company services solutions expert consulting business center world " +
                "global events academy education school email digital media blog news art bio eco wine vin beer " +
                "coffee pizza food cafe bar hotel voyage travel house garden kitchen furniture construction " +
                "builders energy solar auto taxi fashion jewelry beauty hair salon spa fit health dental care " +
                "catering management tours engineering marketing insurance legal properties rentals clothing shoes " +
                "flowers community foundation training support systems technology software network partners " +
                "finance archi land love top cloud space link page team work museum gal eus swiss brussels " +
                "vlaanderen berlin london tokyo nyc"
        ).split(' ')

private val countryTlds = Locale.getISOCountries().map { it.lowercase() }.toSet()

/** Rejects endings that do not exist, such as `.corn`, a common OCR misreading of `.com`. */
internal fun hasKnownTld(host: String): Boolean =
    host.substringAfterLast('.').lowercase().let { it in genericTlds || it in countryTlds }

internal fun hasBareTld(host: String): Boolean = host.substringAfterLast('.').lowercase() in bareTlds

/** The number of parts is limited: without a limit, a very long text overflows the stack of the regex engine. */
internal const val HOST = "(?:[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?\\.){1,10}[A-Za-z]{2,24}"
