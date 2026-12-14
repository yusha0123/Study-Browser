package com.studybrowser.secure.security

/**
 * Policy rules: single data-file model (see `app/src/main/assets/policy_rules.json`).
 *
 * Pure Kotlin/JVM, no Android dependencies, so unit tests exercise the exact
 * production matching code. Decisions use scheme/host/port/path only; query
 * and fragment are never parsed here by construction.
 *
 * Host syntax: exact (`accounts.google.com`) or subdomain wildcard
 * (`*.google.com`, one-or-more labels with a dot boundary). `{googleBase}`
 * expands to every entry in [PolicyRules.googleBaseDomains].
 *
 * Path syntax: `any`, or prefixes where `/search` matches `/search` and
 * `/search/...` (boundary-aware, case-insensitive). A lone `/` matches the
 * exact root only, never every path.
 */
data class PolicyRule(
    val id: String,
    val hosts: List<String>,
    val pathsAny: Boolean,
    val pathPrefixes: List<String>,
    val allowsTop: Boolean,
    val allowsSub: Boolean,
)

data class PolicyRules(
    val version: Int,
    val googleBaseDomains: List<String>,
    val blockRules: List<PolicyRule>,
    val allowRules: List<PolicyRule>,
)

/** Precompiled rule: exact-host set + wildcard bases for O(1)-ish lookup, no regexes. */
internal data class CompiledRule(
    val id: String,
    val exactHosts: Set<String>,
    val wildcardBases: List<String>,
    val pathsAny: Boolean,
    val pathPrefixes: List<String>,
    val allowsTop: Boolean,
    val allowsSub: Boolean,
) {
    fun matchesHost(host: String): Boolean {
        if (exactHosts.contains(host)) return true
        for (base in wildcardBases) {
            if (host.length > base.length + 1 && host.endsWith("." + base)) return true
        }
        return false
    }

    fun matchesPath(path: String): Boolean {
        if (pathsAny) return true
        val p: String = if (path.isEmpty()) "/" else path
        val lp: String = p.lowercase()
        for (rawPrefix in pathPrefixes) {
            val prefix: String = rawPrefix.lowercase()
            if (prefix == "/") {
                // Lone "/" is the exact root only — otherwise a www.google
                // rule for "/" would open every path (e.g. /maps).
                if (lp == "/") return true
                continue
            }
            if (lp == prefix) return true
            if (prefix.endsWith("/")) {
                if (lp.startsWith(prefix)) return true
            } else {
                if (lp.startsWith(prefix + "/")) return true
            }
        }
        return false
    }

    fun allowsRequest(isTop: Boolean): Boolean =
        if (isTop) allowsTop else allowsSub
}

internal fun PolicyRule.compile(bases: List<String>): CompiledRule {
    val exact = HashSet<String>()
    val wild = ArrayList<String>()
    for (raw in hosts) {
        val expanded: List<String> = if (raw.contains("{googleBase}")) {
            bases.map { raw.replace("{googleBase}", it) }
        } else {
            listOf(raw)
        }
        for (h in expanded) {
            val n: String = h.trim().lowercase()
            if (n.startsWith("*.")) {
                val base: String = n.removePrefix("*.")
                if (base.isNotEmpty()) wild.add(base)
            } else if (n.isNotEmpty()) {
                exact.add(n)
            }
        }
    }
    return CompiledRule(
        id = id,
        exactHosts = exact,
        wildcardBases = wild,
        pathsAny = pathsAny,
        pathPrefixes = pathPrefixes,
        allowsTop = allowsTop,
        allowsSub = allowsSub,
    )
}

/**
 * Minimal JSON loader for the policy file. Hand-rolled (no Gson/Moshi/org.json)
 * so it runs identically on-device and in local JVM unit tests with zero
 * dependencies. Supports the subset the rules file uses: objects, arrays,
 * strings (with escapes), numbers, booleans, null.
 */
object PolicyRulesLoader {

    fun loadFromJson(json: String): PolicyRules {
        val parser = Parser(json)
        val root: Any? = parser.parseValue()
        val obj: Map<String, Any?> = requireObject(root, "root")
        val version: Int = (obj["version"] as? Number)?.toInt() ?: 1
        val bases: List<String> = requireStringList(obj["googleBaseDomains"], "googleBaseDomains")
        val blockRules: List<PolicyRule> = requireRuleList(obj["blockRules"], "blockRules")
        val allowRules: List<PolicyRule> = requireRuleList(obj["allowRules"], "allowRules")
        return PolicyRules(version, bases, blockRules, allowRules)
    }

    private fun requireObject(v: Any?, name: String): Map<String, Any?> {
        @Suppress("UNCHECKED_CAST")
        return (v as? Map<String, Any?>) ?: throw IllegalArgumentException("Policy: '$name' must be an object")
    }

    private fun requireStringList(v: Any?, name: String): List<String> {
        val list: List<*> = (v as? List<*>) ?: throw IllegalArgumentException("Policy: '$name' must be an array")
        return list.map {
            (it as? String) ?: throw IllegalArgumentException("Policy: '$name' must contain strings")
        }
    }

    private fun requireRuleList(v: Any?, name: String): List<PolicyRule> {
        val list: List<*> = (v as? List<*>) ?: throw IllegalArgumentException("Policy: '$name' must be an array")
        return list.mapIndexed { i, e -> parseRule(requireObject(e, "$name[$i]")) }
    }

    private fun parseRule(o: Map<String, Any?>): PolicyRule {
        val id: String = (o["id"] as? String)
            ?: throw IllegalArgumentException("Policy: rule missing 'id'")
        val hosts: List<String> = requireStringList(o["hosts"], "rule '$id'.hosts")
        var pathsAny = false
        var prefixes: List<String> = emptyList()
        when (val p = o["paths"]) {
            is String -> {
                if (p != "any") throw IllegalArgumentException("Policy: rule '$id'.paths must be 'any' or an array")
                pathsAny = true
            }
            is List<*> -> {
                prefixes = p.map {
                    (it as? String) ?: throw IllegalArgumentException("Policy: rule '$id'.paths must contain strings")
                }
            }
            else -> throw IllegalArgumentException("Policy: rule '$id' missing 'paths'")
        }
        var allowsTop = false
        var allowsSub = false
        when (val r = o["resourceTypes"]) {
            is String -> {
                if (r != "any") throw IllegalArgumentException("Policy: rule '$id'.resourceTypes must be 'any' or an array")
                allowsTop = true
                allowsSub = true
            }
            is List<*> -> {
                for (e in r) {
                    when (e as? String) {
                        "top" -> allowsTop = true
                        "sub" -> allowsSub = true
                        else -> throw IllegalArgumentException("Policy: rule '$id' has unknown resourceType '$e'")
                    }
                }
            }
            else -> throw IllegalArgumentException("Policy: rule '$id' missing 'resourceTypes'")
        }
        if (hosts.isEmpty()) throw IllegalArgumentException("Policy: rule '$id' has no hosts")
        return PolicyRule(id, hosts, pathsAny, prefixes, allowsTop, allowsSub)
    }

    private class Parser(private val s: String) {
        private var i = 0

        fun parseValue(): Any? {
            skipWs()
            if (i >= s.length) throw IllegalArgumentException("Policy: unexpected end of JSON")
            return when (s[i]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't' -> expectLiteral("true", true)
                'f' -> expectLiteral("false", false)
                'n' -> expectLiteral("null", null)
                '-', in '0'..'9' -> parseNumber()
                else -> throw IllegalArgumentException("Policy: unexpected char '${s[i]}' at $i")
            }
        }

        private fun parseObject(): Map<String, Any?> {
            i++ // {
            val map = LinkedHashMap<String, Any?>()
            skipWs()
            if (i < s.length && s[i] == '}') {
                i++
                return map
            }
            while (true) {
                skipWs()
                val key: String = parseString()
                skipWs()
                if (i >= s.length || s[i] != ':') throw IllegalArgumentException("Policy: expected ':' at $i")
                i++
                map[key] = parseValue()
                skipWs()
                if (i >= s.length) throw IllegalArgumentException("Policy: unterminated object")
                if (s[i] == '}') {
                    i++
                    return map
                }
                if (s[i] != ',') throw IllegalArgumentException("Policy: expected ',' at $i")
                i++
            }
        }

        private fun parseArray(): List<Any?> {
            i++ // [
            val list = ArrayList<Any?>()
            skipWs()
            if (i < s.length && s[i] == ']') {
                i++
                return list
            }
            while (true) {
                list.add(parseValue())
                skipWs()
                if (i >= s.length) throw IllegalArgumentException("Policy: unterminated array")
                if (s[i] == ']') {
                    i++
                    return list
                }
                if (s[i] != ',') throw IllegalArgumentException("Policy: expected ',' at $i")
                i++
            }
        }

        private fun parseString(): String {
            if (s[i] != '"') throw IllegalArgumentException("Policy: expected string at $i")
            i++
            val out = StringBuilder()
            while (i < s.length) {
                val c: Char = s[i++]
                if (c == '"') return out.toString()
                if (c == '\\') {
                    if (i >= s.length) throw IllegalArgumentException("Policy: bad escape at end")
                    when (val e: Char = s[i++]) {
                        '"', '\\', '/' -> out.append(e)
                        'b' -> out.append('\b')
                        'f' -> out.append('\u000C')
                        'n' -> out.append('\n')
                        'r' -> out.append('\r')
                        't' -> out.append('\t')
                        'u' -> {
                            if (i + 4 > s.length) throw IllegalArgumentException("Policy: bad unicode escape")
                            val hex: String = s.substring(i, i + 4)
                            out.append(hex.toIntOrNull(16)?.toChar() ?: throw IllegalArgumentException("Policy: bad unicode escape"))
                            i += 4
                        }
                        else -> throw IllegalArgumentException("Policy: bad escape '\\$e'")
                    }
                } else {
                    out.append(c)
                }
            }
            throw IllegalArgumentException("Policy: unterminated string")
        }

        private fun parseNumber(): Number {
            val start = i
            if (s[i] == '-') i++
            while (i < s.length && s[i].isDigit()) i++
            // Rules file uses only integers; decimals fall back to Double.
            if (i < s.length && s[i] == '.') {
                i++
                while (i < s.length && s[i].isDigit()) i++
                return s.substring(start, i).toDouble()
            }
            return s.substring(start, i).toLong()
        }

        private fun expectLiteral(lit: String, value: Any?): Any? {
            if (!s.startsWith(lit, i)) throw IllegalArgumentException("Policy: expected '$lit' at $i")
            i += lit.length
            return value
        }

        private fun skipWs() {
            while (i < s.length && (s[i] == ' ' || s[i] == '\t' || s[i] == '\n' || s[i] == '\r')) i++
        }
    }
}
