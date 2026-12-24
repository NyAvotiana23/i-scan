package com.iscan.core.extraction

import com.iscan.core.model.FieldType

/**
 * @property labels names printed before an identifier.
 * @property profile address of a profile, up to its identifier.
 */
internal enum class SocialNetwork(
    val hosts: Set<String>,
    val labels: String,
    val profile: String,
) {
    FACEBOOK(setOf("facebook.com", "fb.com", "fb.me"), "facebook|fb", "facebook.com/"),
    INSTAGRAM(setOf("instagram.com", "instagr.am"), "instagram|insta|ig", "instagram.com/"),
    LINKEDIN(setOf("linkedin.com", "lnkd.in"), "linkedin", "linkedin.com/in/"),
    X(setOf("x.com", "twitter.com"), "twitter|x", "x.com/"),
    YOUTUBE(setOf("youtube.com", "youtu.be"), "youtube", "youtube.com/@"),
    TIKTOK(setOf("tiktok.com"), "tik ?tok", "tiktok.com/@"),
    PINTEREST(setOf("pinterest.com", "pinterest.fr", "pin.it"), "pinterest", "pinterest.com/"),
    SNAPCHAT(setOf("snapchat.com"), "snapchat|snap", "snapchat.com/add/"),
    THREADS(setOf("threads.net", "threads.com"), "threads", "threads.com/@"),
    TELEGRAM(setOf("t.me"), "telegram", "t.me/"),
    WHATSAPP(setOf("wa.me"), "whatsapp", "wa.me/"),
}

internal fun socialNetworkOf(host: String): SocialNetwork? =
    SocialNetwork.entries.firstOrNull { network -> network.hosts.any { host == it || host.endsWith(".$it") } }

private const val HANDLE = "[A-Za-z0-9_](?:[A-Za-z0-9._-]{1,48}[A-Za-z0-9_-])"
private const val HANDLE_END = "(?![\\p{L}0-9@_]|[.-][\\p{L}0-9])"
private const val HANDLE_START = "(?<![\\p{L}0-9@._/%+-])"

private val anyLabel = SocialNetwork.entries.joinToString("|") { "(${it.labels})" }

// « Instagram : @nom », or « Instagram : nom » alone at the end of the line.
private val labelledHandle =
    Regex(
        "$HANDLE_START(?:$anyLabel)$SPACE{0,3}" +
            "(?:[–:-]?$SPACE{0,3}@($HANDLE)$HANDLE_END|:$SPACE{0,3}($HANDLE)$SPACE{0,3}$)",
        setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE),
    )
private val bareHandle = Regex("$HANDLE_START@($HANDLE)$HANDLE_END")

class SocialExtractor : FieldExtractor {
    override val field = FieldType.SOCIAL

    override fun extract(source: SourceText): List<ExtractedValue> {
        val links = findLinks(source.text).filter(::isProfile).map { Match(it.raw, it.normalized.lowercase()) }
        val labelled = labelledHandle.findAll(source.text).mapNotNull(::labelledMatch).toList()
        // An identifier already tied to its network is not repeated alone.
        val bare =
            bareHandle
                .findAll(source.text.blank(labelledHandle))
                .filter { isHandle(it.groupValues[1]) }
                .map { Match(it.value, it.value.lowercase()) }
        return (links + labelled + bare).toValues(field, source)
    }

    private fun labelledMatch(match: MatchResult): Match? {
        val networks = SocialNetwork.entries
        val network = networks.first { match.groupValues[it.ordinal + 1].isNotEmpty() }
        val withAt = match.groupValues[networks.size + 1]
        val handle = withAt.ifEmpty { match.groupValues[networks.size + 2] }
        // « Facebook : Martin » gives the name of a page, not its address.
        val explicit = withAt.isNotEmpty() || network !in namedPages
        return if (explicit && isHandle(handle)) {
            Match(match.value.trim(), network.profile + handle.lowercase())
        } else {
            null
        }
    }

    private companion object {
        val namedPages =
            setOf(
                SocialNetwork.FACEBOOK,
                SocialNetwork.LINKEDIN,
                SocialNetwork.YOUTUBE,
                SocialNetwork.X,
                SocialNetwork.WHATSAPP,
            )
    }
}

/** A link to the home page of a network says nothing about the company. */
internal fun isProfile(link: Link): Boolean = socialNetworkOf(link.host) != null && link.path.any(Char::isLetterOrDigit)

/** « contact @exemple.fr » is a broken e-mail address, not an identifier. */
private fun isHandle(handle: String): Boolean =
    handle.any(Char::isLetter) && !('.' in handle && hasKnownTld(handle)) && ".." !in handle
