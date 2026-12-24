package com.iscan.core.extraction

import com.iscan.core.model.FieldType

// Mainland, Corsica and overseas. 980 is Monaco; 96 and 99 are not used for towns.
private const val POSTAL_CODE = "(?:0[1-9]|[1-8][0-9]|9[0-5])[0-9]{3}|97[1-8][0-9]{2}|98[678][0-9]{2}"
private const val PARTICLE = "(?:de|du|des|d|la|le|les|l|sur|sous|en|et|lès|lez|aux|au|à|près)"
private const val NAME = "(?:Ste?\\.|\\p{Lu}[\\p{L}'’]*(?:-[\\p{L}'’]+){0,8})"
private const val BEFORE_TOWN = "(?:$SPACE{1,2}|$SPACE?,$SPACE?|$SPACE-$SPACE)"

// « F- » is the only country prefix accepted: « D-70173 Stuttgart » is German.
private val addressRegex =
    Regex(
        "(?<![\\p{L}0-9])(?<![0-9][.,])(?<!(?<!F|FR)-)($POSTAL_CODE)$BEFORE_TOWN" +
            "($NAME(?:$SPACE(?:$PARTICLE$SPACE){0,3}$NAME){0,6})(?:$SPACE[0-9]{1,2}(?![0-9]|[ .][0-9]))?",
    )

/** What announces another number than a postal code: « BP 12345 », « Prix 15000 », « Réf. 45210 ». */
private val otherNumber =
    Regex(
        "(?<!\\p{L})(?:B\\.?P\\.?|C\\.?S\\.?|n°|prix|tarif|r[ée]f(?:[ée]rence)?|code|article|art|lot|mod[èe]le)" +
            "[ \\t\\u00A0\\u202F.:]{0,5}$",
        RegexOption.IGNORE_CASE,
    )
private const val LABEL_LENGTH = 30
private val word = Regex("[^ \\t\\u00A0\\u202F]+")

/** What follows a five-digit quantity on a flyer: « 12000 VISITEURS ». */
private val quantityWords =
    (
        "visiteurs visiteur exposants exposant euros euro eur personnes clients client articles references produits " +
            "exemplaires ex habitants entreprises entreprise pieces points followers abonnes participants " +
            "professionnels adherents membres logements projets modeles ans km kg watts kwh ht ttc " +
            "emploi emplois salaries lumens lumen metres tonnes litres heures jours"
    ).split(' ').toSet()

/** What follows a town on the same line of a card. */
private val endWords =
    quantityWords +
        (
            "tel telephone tph mobile portable port fax gsm mail email e-mail courriel web site www http https " +
                "france siret siren rcs tva ape naf sarl sas sasu eurl sa ouvert ouverte ferme horaires " +
                "rendez-vous rdv metro parking contact metropole expo"
        ).split(' ')

private const val CEDEX = "cedex"
private const val MIN_TOWN_LETTERS = 2
private const val MIN_CAPITALS = 3

class AddressExtractor : FieldExtractor {
    override val field = FieldType.ADDRESS

    override fun extract(source: SourceText): List<ExtractedValue> =
        withoutSirets(source.text)
            .lines()
            .flatMap { line -> addressRegex.findAll(line).mapNotNull { toMatch(it, line) } }
            .toValues(field, source)

    /** The last five digits of a SIRET look like a postal code: « SIRET 552 100 554 01234 PARIS ». */
    private fun withoutSirets(text: String): String =
        text.replace(siretRegex) { if (isSiret(it.value.digits())) " ".repeat(it.value.length) else it.value }

    private fun toMatch(
        match: MatchResult,
        line: String,
    ): Match? {
        val (postalCode, name) = match.destructured
        val words = word.findAll(name).toList()
        // Only a quantity rules out the first word: « Port » and « Site » can start the name of a town.
        val kept =
            (words.take(1).filter { key(it) !in quantityWords } + words.drop(1).takeWhile { key(it) !in endWords })
                .withoutRegion()
        val town = kept.takeWhile { key(it) != CEDEX }.dropLastWhile { it.value.first().isLowerCase() }
        val isTown =
            kept.firstOrNull() == words.first() && town.sumOf { it.value.count(Char::isLetter) } >= MIN_TOWN_LETTERS
        if (!isTown || isOtherNumber(line, match.range.first)) return null
        val address = "$postalCode ${town.joinToString(" ") { it.value }}"
        return Match(rawAddress(match.value, name, kept, town), fold(address))
    }

    private fun isOtherNumber(
        line: String,
        start: Int,
    ): Boolean = otherNumber.containsMatchIn(line.substring((start - LABEL_LENGTH).coerceAtLeast(0), start))

    /** « 35000 RENNES Bretagne »: after a town in capitals, a word that is not belongs to something else. */
    private fun List<MatchResult>.withoutRegion(): List<MatchResult> {
        val first = firstOrNull()?.value.orEmpty()
        // « LE Havre » and « ST Étienne » start with a short word.
        if (first.count(Char::isLetter) < MIN_CAPITALS || !first.isInCapitals()) return this
        return takeWhile { it.value.isInCapitals() || it.value.first().isLowerCase() || key(it) == CEDEX }
    }

    private fun String.isInCapitals() = none(Char::isLowerCase)

    /** Keeps « Cedex 08 », which belongs to the address as printed but not to the name of the town. */
    private fun rawAddress(
        address: String,
        name: String,
        kept: List<MatchResult>,
        town: List<MatchResult>,
    ): String {
        val cedex = kept.getOrNull(town.size)?.takeIf { key(it) == CEDEX }
        val end = (cedex ?: town.last()).range.last + 1
        return if (cedex != null && end == name.length) address else address.take(address.indexOf(name) + end)
    }

    private fun key(word: MatchResult): String = fold(word.value).trimEnd('.')
}
