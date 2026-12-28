package dev.watchtracker.domain.social

import java.security.MessageDigest

/** Username rules, the same as the server's, so the app can say what's wrong while typing. */
object Usernames {
    private val reserved = setOf(
        "admin", "administrator", "root", "system", "support", "help", "openwatch", "atom", "official",
        "moderator", "mod", "staff", "team", "security", "privacy", "null", "undefined", "me", "you",
        "friends", "settings", "invite", "api", "www",
    )

    fun normalize(raw: String): String = raw.trim().trimStart('@').lowercase()

    /** Null when valid; otherwise the server's problem code. */
    fun problem(name: String): String? = when {
        name.length < 3 -> "too_short"
        name.length > 20 -> "too_long"
        !name.all { it in 'a'..'z' || it in '0'..'9' || it == '.' || it == '_' } -> "bad_chars"
        !(name[0] in 'a'..'z' || name[0] in '0'..'9') -> "bad_start"
        name.endsWith('.') -> "bad_end"
        ".." in name -> "double_dot"
        name in reserved -> "reserved"
        else -> null
    }

    /** One short line for a problem code. */
    fun explain(problem: String?): String? = when (problem) {
        null -> null
        "too_short" -> "At least 3 characters"
        "too_long" -> "20 characters at most"
        "bad_chars" -> "Letters, numbers, dots and underscores only"
        "bad_start" -> "Start with a letter or number"
        "bad_end" -> "Can't end with a dot"
        "double_dot" -> "No two dots in a row"
        "reserved" -> "That one is reserved"
        "taken" -> "Already taken"
        else -> "Try another username"
    }
}

/**
 * Contact matching without uploading contacts: emails and phone numbers are normalized and hashed
 * on the phone with a salt from the server, and only the hashes are sent. Mirrors rules.js.
 */
object ContactHash {
    /** Lowercased; Gmail addresses lose dots and +tags. Null if it isn't an email. */
    fun normalizeEmail(raw: String): String? {
        val e = raw.trim().lowercase()
        val at = e.lastIndexOf('@')
        if (at < 1 || at == e.length - 1 || '.' !in e.substring(at + 1) || e.any { it.isWhitespace() }) return null
        var local = e.substring(0, at)
        var domain = e.substring(at + 1)
        if (domain == "gmail.com" || domain == "googlemail.com") {
            local = local.substringBefore('+').replace(".", "")
            domain = "gmail.com"
        }
        return if (local.isEmpty()) null else "$local@$domain"
    }

    /** The last 10 digits (all of them when shorter), so numbers match with or without a country code. */
    fun normalizePhone(raw: String): String? {
        val digits = raw.filter { it in '0'..'9' }
        if (digits.length < 7) return null
        return if (digits.length > 10) digits.takeLast(10) else digits
    }

    fun hash(salt: String, kind: String, normalized: String): String =
        MessageDigest.getInstance("SHA-256").digest("$salt|$kind|$normalized".toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

    /** Distinct hashes for a list of raw emails and phone numbers. */
    fun hashAll(salt: String, emails: Collection<String>, phones: Collection<String>): Set<String> =
        (emails.mapNotNull(::normalizeEmail).map { hash(salt, "email", it) } + phones.mapNotNull(::normalizePhone).map { hash(salt, "phone", it) }).toSet()
}
