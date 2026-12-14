package com.studybrowser.secure.security

import android.content.Context
import java.io.File

/**
 * Structured policy engine: scheme/host/port/path decisions from a single
 * JSON rules file. Query and fragment are never consulted.
 *
 * Evaluation per request:
 * 1. Internal schemes (`about:blank`, `moz-extension:`, `resource:`) — allowlisted explicitly.
 * 2. Structural validation via [UrlValidator] (https-only, no userinfo/IP/bad port).
 * 3. Explicit block rules (social hosts, open-redirect/proxy paths) — first match wins.
 * 4. Explicit allow rules (product, auth, search-top, infra-sub) — first match wins.
 * 5. Default deny.
 *
 * Host matching is label-boundary only (exact or `*.base`); path matching is
 * boundary-aware prefix on the decoded path. No regexes over the URL, no
 * length caps, no query/fragment inspection. Fail-closed throughout.
 */
object PolicyEngine {

    /** Top-level navigations (main frame, redirects, popups) vs subloads (iframe, script, XHR, font, image). */
    enum class RequestType { TOP, SUB }

    data class Outcome(
        val allowed: Boolean,
        val ruleId: String?,
        val reason: String,
        val isBlockRule: Boolean,
    )

    @Volatile
    private var compiledBlocks: List<CompiledRule>? = null

    @Volatile
    private var compiledAllows: List<CompiledRule>? = null

    /** Production init: loads the canonical rules from APK assets. Idempotent. */
    @Synchronized
    fun init(context: Context) {
        if (compiledBlocks != null) return
        val json: String = context.assets.open("policy_rules.json").bufferedReader().use { it.readText() }
        loadJson(json)
    }

    /** Loads (or reloads) rules from a JSON string. Used by tests and [init]. */
    @Synchronized
    fun loadJson(json: String) {
        val rules: PolicyRules = PolicyRulesLoader.loadFromJson(json)
        compiledBlocks = rules.blockRules.map { it.compile(rules.googleBaseDomains) }
        compiledAllows = rules.allowRules.map { it.compile(rules.googleBaseDomains) }
    }

    /** Test-only: loads the canonical asset file from the repo working tree. */
    @Synchronized
    fun loadFromRepoAssetsForTests() {
        if (compiledBlocks != null) return
        val candidates = listOf(
            File("src/main/assets/policy_rules.json"),
            File("app/src/main/assets/policy_rules.json"),
        )
        for (f in candidates) {
            if (f.isFile) {
                loadJson(f.readText())
                return
            }
        }
        // Classpath fallback (if a test-resources copy exists).
        val stream = PolicyEngine::class.java.getResourceAsStream("/policy_rules.json")
        if (stream != null) {
            stream.bufferedReader().use { loadJson(it.readText()) }
            return
        }
        throw IllegalStateException("Policy rules not found: init() was not called and no repo asset file exists")
    }

    fun isInitialized(): Boolean = compiledBlocks != null

    fun decideUrl(rawUrl: String, requestType: RequestType): Outcome {
        val blocks: List<CompiledRule> = compiledBlocks ?: return Outcome(
            allowed = false, ruleId = null,
            reason = "Policy not initialized.", isBlockRule = false,
        )
        val allows: List<CompiledRule> = compiledAllows ?: return Outcome(
            allowed = false, ruleId = null,
            reason = "Policy not initialized.", isBlockRule = false,
        )
        val input: String = rawUrl.trim()
        if (input.isEmpty()) {
            return Outcome(false, null, "Empty address.", false)
        }
        // Internal schemes first (explicitly listed; never derived from web content).
        val lower: String = input.lowercase()
        if (lower == "about:blank") {
            return Outcome(true, "allow-internal-about-blank", "Internal blank page.", false)
        }
        if (lower.startsWith("moz-extension://")) {
            return Outcome(true, "allow-internal-moz-extension", "Internal extension resource.", false)
        }
        if (lower.startsWith("resource://")) {
            return Outcome(true, "allow-internal-resource", "Internal browser resource.", false)
        }
        // Structural validation: https-only, normalized host, no IP/creds/bad port.
        // UrlValidator returns host + decoded path only — query/fragment are
        // unrepresentable past this point, so no decision can depend on them.
        val parsed: UrlValidator.Result = UrlValidator.parse(input)
        if (parsed is UrlValidator.Result.Invalid) {
            return Outcome(false, null, parsed.reason + ".", false)
        }
        parsed as UrlValidator.Result.Valid
        val host: String = parsed.host
        val path: String = parsed.path.ifEmpty { "/" }
        val isTop: Boolean = requestType == RequestType.TOP

        for (rule in blocks) {
            if (!rule.allowsRequest(isTop)) continue
            if (!rule.matchesHost(host)) continue
            if (!rule.matchesPath(path)) continue
            return Outcome(
                allowed = false, ruleId = rule.id,
                reason = "Blocked by rule '${rule.id}'.", isBlockRule = true,
            )
        }
        for (rule in allows) {
            if (!rule.allowsRequest(isTop)) continue
            if (!rule.matchesHost(host)) continue
            if (!rule.matchesPath(path)) continue
            return Outcome(
                allowed = true, ruleId = rule.id,
                reason = "Allowed by rule '${rule.id}' ($host).", isBlockRule = false,
            )
        }
        return Outcome(
            allowed = false, ruleId = null,
            reason = "Blocked: '$host' is not an approved educational service.", isBlockRule = false,
        )
    }
}
