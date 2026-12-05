package com.studybrowser.secure.security

import com.studybrowser.secure.config.AllowedDomains

/**
 * Default-deny allowlist check over normalized hostnames.
 *
 * Thin wrapper around [AllowedDomains] so the policy layer depends on a
 * security-package type; the data itself lives in `config` next to the
 * social-media denylist data.
 */
object DomainAllowlist {

    fun isAllowed(normalizedHost: String): Boolean =
        AllowedDomains.isAllowed(normalizedHost)
}
