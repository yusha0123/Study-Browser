package com.studybrowser.secure.config

/**
 * Centralized social-media denylist (second defense layer).
 *
 * The primary enforcement is the default-deny allowlist
 * ([AllowedDomains]): unknown hosts are blocked whether or not they appear
 * here. This list exists so that social platforms are recognized *explicitly*
 * — with a clear "blocked: social media" reason — and so that alternative
 * domains, shorteners and content-delivery hosts cannot slip through a
 * future allowlist mistake.
 *
 * Matching is exact-host OR any subdomain (`m.facebook.com` matches
 * `facebook.com`), performed on the normalized hostname. Never substring
 * matching on the raw URL.
 */
object BlockedDomains {

    /**
     * Maps a platform name to every host known to serve it, including
     * regional/specialized subdomains kept as full hosts where practical,
     * URL shorteners and media/CDN hosts.
     */
    val PLATFORMS: Map<String, Set<String>> = mapOf(
        "Facebook" to setOf(
            "facebook.com", "fb.com", "fbcdn.net", "fbsbx.com",
            "facebook.net", "messenger.com",
        ),
        "Instagram" to setOf(
            "instagram.com", "cdninstagram.com", "ig.me",
        ),
        "Threads" to setOf(
            "threads.net", "threads.com",
        ),
        "X" to setOf(
            "x.com",
        ),
        "Twitter" to setOf(
            "twitter.com", "t.co", "twimg.com",
        ),
        "Snapchat" to setOf(
            "snapchat.com", "snap.com",
        ),
        "Telegram" to setOf(
            "telegram.org", "telegram.me", "t.me",
        ),
        "WhatsApp" to setOf(
            "whatsapp.com", "whatsapp.net", "wa.me",
        ),
        "TikTok" to setOf(
            "tiktok.com", "tiktokcdn.com", "tiktokv.com",
        ),
        "Reddit" to setOf(
            "reddit.com", "redd.it", "redditmedia.com", "redditstatic.com",
        ),
        "Pinterest" to setOf(
            "pinterest.com", "pin.it", "pinimg.com",
        ),
        "Discord" to setOf(
            "discord.com", "discord.gg", "discordapp.com", "discordapp.net",
        ),
        "Tumblr" to setOf(
            "tumblr.com",
        ),
        "LinkedIn" to setOf(
            "linkedin.com", "licdn.com",
        ),
        "Mastodon" to setOf(
            "mastodon.social", "mastodon.online", "mstdn.social",
        ),
        "Bluesky" to setOf(
            "bsky.app", "bsky.social",
        ),
        "Twitch" to setOf(
            "twitch.tv", "ttvnw.net",
        ),
        "YouTube" to setOf(
            // Includes YouTube's CDNs/APIs so embeds and direct video
            // hosts are recognized as YouTube, not generic Google traffic.
            "youtube.com", "youtu.be", "youtube-nocookie.com",
            "googlevideo.com", "ytimg.com", "youtubei.googleapis.com",
        ),
        "Vimeo" to setOf(
            "vimeo.com", "vimeocdn.com",
        ),
        "Likee" to setOf(
            "likee.video",
        ),
        "WeChat" to setOf(
            "wechat.com", "weixin.qq.com",
        ),
        "QQ" to setOf(
            "qq.com",
        ),
        "VK" to setOf(
            "vk.com", "userapi.com",
        ),
        "ShareChat" to setOf(
            "sharechat.com",
        ),
        "Moj" to setOf(
            "mojapp.in",
        ),
        "Josh" to setOf(
            "myjosh.in",
        ),
        "Koo" to setOf(
            "kooapp.com",
        ),
        "Clubhouse" to setOf(
            "clubhouse.com", "joinclubhouse.com",
        ),
    )

    /** Flattened set of every blocked host, for tests and auditing. */
    val ALL_HOSTS: Set<String> = PLATFORMS.values.flatten().toSet()

    /**
     * Returns the platform name when [normalizedHost] is the blocked host
     * itself or one of its subdomains, otherwise null.
     */
    fun matchPlatform(normalizedHost: String): String? {
        for ((platform, hosts) in PLATFORMS) {
            for (blocked in hosts) {
                if (normalizedHost == blocked ||
                    normalizedHost.endsWith(".$blocked")
                ) {
                    return platform
                }
            }
        }
        return null
    }

    fun isBlocked(normalizedHost: String): Boolean = matchPlatform(normalizedHost) != null
}
