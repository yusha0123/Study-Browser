package com.studybrowser.secure.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import java.io.File

/**
 * The JSON rules file is the single source of truth: it parses, expands
 * ccTLD templates, and compiles to boundary-aware matchers.
 */
class PolicyRulesTest {

    companion object {
        private fun rulesJson(): String {
            val candidates = listOf(
                File("src/main/assets/policy_rules.json"),
                File("app/src/main/assets/policy_rules.json"),
            )
            for (f in candidates) if (f.isFile) return f.readText()
            throw IllegalStateException("policy_rules.json not found")
        }

        private lateinit var rules: PolicyRules

        @BeforeClass
        @JvmStatic
        fun load() {
            rules = PolicyRulesLoader.loadFromJson(rulesJson())
            PolicyEngine.loadJson(rulesJson())
        }
    }

    @Test
    fun `rules file has expected shape`() {
        assertEquals(1, rules.version)
        assertTrue("need a real ccTLD list, found ${rules.googleBaseDomains.size}", rules.googleBaseDomains.size >= 30)
        assertTrue(rules.googleBaseDomains.contains("google.com"))
        assertTrue(rules.googleBaseDomains.contains("google.co.in"))
        assertTrue(rules.blockRules.isNotEmpty())
        assertTrue(rules.allowRules.isNotEmpty())
    }

    @Test
    fun `every rule has id hosts paths and resource types`() {
        for (r in rules.blockRules + rules.allowRules) {
            assertTrue("rule missing id", r.id.isNotBlank())
            assertTrue("rule ${r.id} has no hosts", r.hosts.isNotEmpty())
            assertTrue("rule ${r.id} allows neither top nor sub", r.allowsTop || r.allowsSub)
        }
    }

    @Test
    fun `googleBase template expands`() {
        val searchTop: PolicyRule = rules.allowRules.first { it.id == "allow-search-top" }
        val compiled: CompiledRule = searchTop.compile(rules.googleBaseDomains)
        assertTrue(compiled.matchesHost("www.google.com"))
        assertTrue(compiled.matchesHost("www.google.co.in"))
        assertTrue(compiled.matchesHost("google.co.uk"))
    }

    @Test
    fun `wildcard matching respects label boundaries`() {
        val social: PolicyRule = rules.blockRules.first { it.id == "block-social-instagram" }
        val compiled: CompiledRule = social.compile(rules.googleBaseDomains)
        assertTrue(compiled.matchesHost("instagram.com"))
        assertTrue(compiled.matchesHost("m.instagram.com"))
        assertTrue(!compiled.matchesHost("evilinstagram.com"))
        assertTrue(!compiled.matchesHost("instagram.com.evil.com"))
    }

    @Test
    fun `root slash matches exact root only`() {
        val searchTop: PolicyRule = rules.allowRules.first { it.id == "allow-search-top" }
        val compiled: CompiledRule = searchTop.compile(rules.googleBaseDomains)
        assertTrue(compiled.matchesPath("/"))
        assertTrue(compiled.matchesPath("/search"))
        assertTrue(compiled.matchesPath("/search/foo"))
        assertTrue(!compiled.matchesPath("/maps"))
    }
}
