package com.studybrowser.secure.security

import com.studybrowser.secure.config.BlockedDomains

/**
 * Social-media recognition layer: exact/subdomain host matching plus a
 * normalized, boundary-aware keyword check over the full URL.
 *
 * This is a SECOND defense layer. The default-deny allowlist
 * ([DomainAllowlist]) is authoritative: a host that is not allowlisted is
 * blocked even if no keyword matches, and an allowlisted page that embeds a
 * social-media reference in its URL is blocked by this layer.
 *
 * Keyword matching deliberately avoids naive substring search:
 * - the URL is lowercased and percent-decoded (repeatedly, to catch double
 *   encoding such as `%2569nstagram`);
 * - it is split into alphanumeric tokens so `exchange` does NOT match `x`
 *   and `snapdragon` does NOT match `snap`;
 * - single- and two-letter identifiers (`x`, `qq`, `vk`) are excluded from
 *   token matching entirely — they are enforced via exact host rules only.
 */
object SocialMediaBlocklist {

    /**
     * Platform identifiers matched as whole tokens. Minimum length 3 by
     * construction: short identifiers live only in [BlockedDomains].
     */
    val KEYWORDS: Set<String> = setOf(
        "facebook", "instagram", "threads", "thread",
        "twitter", "tweet",
        "snapchat", "snap",
        "telegram",
        "whatsapp",
        "tiktok",
        "reddit",
        "pinterest",
        "discord",
        "tumblr",
        "linkedin",
        "mastodon",
        "bluesky", "bsky",
        "twitch",
        "youtube", "youtu",
        "vimeo",
        "likee",
        "wechat", "weixin",
        "sharechat",
        "clubhouse",
        "koo", "moj", "josh",
    )

    /** Host-level check. Returns the platform name, or null when not a social host. */
    fun matchHost(normalizedHost: String): String? =
        BlockedDomains.matchPlatform(normalizedHost)

    fun isBlockedHost(normalizedHost: String): Boolean =
        BlockedDomains.isBlocked(normalizedHost)

    /**
     * Scans hostname + path + query for a platform identifier.
     * Returns the matched keyword, or null.
     */
    fun findKeywordInUrl(rawUrl: String): String? {
        val normalized: String = normalizeForKeywordScan(rawUrl)
        if (normalized.isEmpty()) return null
        val tokens: Set<String> = normalized
            .split(Regex("[^a-z0-9]+"))
            .filter { it.length >= 3 }
            .toSet()
        for (keyword in KEYWORDS) {
            if (tokens.contains(keyword)) return keyword
        }
        return null
    }

    internal fun normalizeForKeywordScan(rawUrl: String): String {
        var working: String = rawUrl.trim().lowercase()
        // Decode repeatedly (max 3 rounds) to defeat %25 double-encoding tricks.
        repeat(3) {
            val decoded: String = percentDecode(working)
            if (decoded == working) return@repeat
            working = decoded
        }
        return working
    }

    /**
     * Percent-decoder that leaves '+' alone (in URLs '+' is a literal plus
     * outside of form encoding; java.net.URLDecoder would corrupt it).
     * Malformed sequences are kept verbatim — fail-closed downstream.
     */
    internal fun percentDecode(input: String): String {
        val out = StringBuilder(input.length)
        var i = 0
        while (i < input.length) {
            val c: Char = input[i]
            if (c == '%' && i + 2 < input.length) {
                val hex: String = input.substring(i + 1, i + 3)
                val value: Int = hex.toIntOrNull(16) ?: -1
                if (value >= 0) {
                    out.append(value.toChar())
                    i += 3
                    continue
                }
            }
            out.append(c)
            i += 1
        }
        return out.toString()
    }
}
