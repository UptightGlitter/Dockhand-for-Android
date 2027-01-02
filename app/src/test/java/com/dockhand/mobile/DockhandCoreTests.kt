package com.dockhand.mobile

import com.dockhand.mobile.data.models.*
import com.dockhand.mobile.data.network.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.*
import org.junit.Test

class DockhandCoreTests {
    @Test
    fun serverAddressNormalization() {
        assertEquals("http://192.168.1.10:3000", DockhandServerAddress.normalizedUrl("  http://192.168.1.10:3000/  "))
        assertEquals("https://dockhand.ts.net/sub", DockhandServerAddress.normalizedUrl("HTTPS://dockhand.ts.net/sub/"))
        assertNull(DockhandServerAddress.normalizedUrl("ftp://example.com"))
        assertNull(DockhandServerAddress.normalizedUrl("https://user:pass@example.com"))
        assertNull(DockhandServerAddress.normalizedUrl("https://example.com?foo=bar"))
    }

    @Test
    fun customHeadersValidationAndReservedBlocking() {
        assertEquals(DockhandCustomHeaderIssue.RESERVED_NAME, DockhandCustomHeaderValidator.nameIssue("Authorization"))
        assertEquals(DockhandCustomHeaderIssue.RESERVED_NAME, DockhandCustomHeaderValidator.nameIssue("Proxy-Authorization"))
        assertEquals(DockhandCustomHeaderIssue.RESERVED_NAME, DockhandCustomHeaderValidator.nameIssue("Sec-WebSocket-Key"))
        assertEquals(DockhandCustomHeaderIssue.INVALID_VALUE_CHARACTERS, DockhandCustomHeaderValidator.valueIssue("abc\r\nX-Inject: 1"))
        assertNull(DockhandCustomHeaderValidator.nameIssue("CF-Access-Client-Id"))
        assertNull(DockhandCustomHeaderValidator.valueIssue("secret-token-value"))

        val headers = listOf(
            DockhandCustomHeader(id = "1", name = "CF-Access-Client-Id", value = "id123"),
            DockhandCustomHeader(id = "2", name = "cf-access-client-id", value = "dup"),
            DockhandCustomHeader(id = "3", name = "Authorization", value = "Bearer evil")
        )
        val issues = DockhandCustomHeaderValidator.issues(headers)
        assertNull(issues["1"])
        assertEquals(DockhandCustomHeaderIssue.DUPLICATE_NAME, issues["2"])
        assertEquals(DockhandCustomHeaderIssue.RESERVED_NAME, issues["3"])

        val sanitized = DockhandCustomHeaderValidator.sanitized(headers)
        assertEquals(1, sanitized.size)
        assertEquals("CF-Access-Client-Id", sanitized.first().name)
    }

    @Test
    fun proxyChallengeAndRedirectPolicy() {
        val redirect = DockhandProxyChallenge.detect(302, null, "https://auth.example.com/login")
        assertTrue(redirect is DockhandProxyChallengeError.Redirect)
        assertEquals("auth.example.com", (redirect as DockhandProxyChallengeError.Redirect).host)

        val cfDenied = DockhandProxyChallenge.detect(403, "application/json", null) { name ->
            if (name == "cf-access-domain") "team.cloudflareaccess.com" else null
        }
        assertTrue(cfDenied is DockhandProxyChallengeError.AccessDenied)

        val htmlPage = DockhandProxyChallenge.detect(200, "text/html; charset=utf-8", null)
        assertTrue(htmlPage is DockhandProxyChallengeError.WebPage)

        assertTrue(
            DockhandRedirectPolicy.allows(
                "https://dock.local/api/health".toHttpUrl(),
                "https://dock.local/api/v2/health".toHttpUrl()
            )
        )
        assertFalse(
            DockhandRedirectPolicy.allows(
                "https://dock.local/api/health".toHttpUrl(),
                "https://login.local/auth".toHttpUrl()
            )
        )
        assertFalse(
            DockhandRedirectPolicy.allows(
                "https://dock.local/api/health".toHttpUrl(),
                "http://dock.local/api/health".toHttpUrl()
            )
        )
    }

    @Test
    fun stackComposeAndEnvValidation() {
        StackEditorValidator.validateNewStack(
            name = "my-stack_1",
            compose = "services:\n  web:\n    image: nginx:alpine\n",
            env = "# comment\nPORT=8080\nexport DEBUG=true\n",
            existingNames = listOf("other")
        )

        assertThrows(IllegalArgumentException::class.java) {
            StackEditorValidator.validateNewStack("Bad Name", "services:\n  a:\n    image: x", "", emptyList())
        }
        assertThrows(IllegalArgumentException::class.java) {
            StackEditorValidator.validateNewStack("dup", "services:\n  a:\n    image: x", "", listOf("DUP"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            StackEditorValidator.validateEnv("MISSING_EQUALS")
        }
        assertThrows(IllegalArgumentException::class.java) {
            StackEditorValidator.validateEnv("123BAD=val")
        }
    }

    @Test
    fun gitAndTagValidators() {
        assertTrue(GitRepository.validRemote("https://github.com/org/repo.git"))
        assertTrue(GitRepository.validRemote("git@github.com:org/repo.git"))
        assertFalse(GitRepository.validRemote("http://github.com/org/repo.git"))
        assertTrue(GitRepository.validBranch("main"))
        assertTrue(GitRepository.validBranch("feature/my-branch"))
        assertFalse(GitRepository.validBranch("../bad"))
        assertTrue(GitSource.validPath("stacks/app/compose.yaml"))
        assertFalse(GitSource.validPath("../secret.yaml"))
        assertEquals("my tag", StackTag.normalized("  my   tag  "))
        assertNull(StackTag.normalized("bad@tag!"))
    }

    @Test
    fun containerLogsLatestFirstOrdering() {
        val raw = """
            2026-12-01T10:00:00Z first line
              continuation of first
            2026-12-01T10:00:05Z second line
        """.trimIndent()
        val ordered = ContainerLogFormatter.orderedLatestFirst(raw)
        val lines = ordered.lines()
        assertEquals("2026-12-01T10:00:05Z second line", lines[0])
        assertEquals("2026-12-01T10:00:00Z first line", lines[1])
        assertEquals("  continuation of first", lines[2])
    }

    @Test
    fun containerActionGuards() {
        val running = DockhandContainer(id = "1", name = "app", state = "running")
        assertFalse(running.canPerform(ContainerAction.START))
        assertTrue(running.canPerform(ContainerAction.STOP))
        assertTrue(running.canPerform(ContainerAction.RESTART))
        assertTrue(running.canPerform(ContainerAction.PAUSE))
        assertFalse(running.canPerform(ContainerAction.UNPAUSE))
        assertTrue(running.canOpenShell)

        val paused = running.copy(state = "paused")
        assertFalse(paused.canPerform(ContainerAction.PAUSE))
        assertTrue(paused.canPerform(ContainerAction.UNPAUSE))
        assertFalse(paused.canOpenShell)
    }

    @Test
    fun selfhstIconMatcherResolution() {
        val manifest = setOf(
            "bazarr",
            "audiobookshelf",
            "postgresql",
            "plex",
            "the-lounge",
            "hawser",
            "victoriametrics",
            "apache-superset",
            "home-assistant"
        )
        val matcher = SelfhstIconMatcher(manifest)

        assertEquals("bazarr", matcher.match("lscr.io/linuxserver/bazarr:latest", "bazarr"))
        assertEquals("postgresql", matcher.match("postgres:16-alpine", "immich_postgres"))
        assertEquals("audiobookshelf", matcher.match("ghcr.io/advplyr/audiobookshelf:latest", "audiobookshelf"))
        assertEquals("the-lounge", matcher.match("ghcr.io/thelounge/thelounge:latest", "thelounge"))
        assertEquals("hawser", matcher.match("ghcr.io/finsys/hawser:latest", "hawser"))
        assertEquals("plex", matcher.match("plexinc/pms-docker:latest", "plex"))
        assertEquals("victoriametrics", matcher.match("victoriametrics/vmalert:latest", "alerts"))
        assertEquals("apache-superset", matcher.match("apache/superset:latest", "bi"))
        assertEquals("bazarr", matcher.match("sha256:abcdef123456", "/bazarr-1"))
        assertNull(matcher.match("custom/unknown-app:latest", "random-web"))
        assertTrue(SelfhstIconMatcher.isDockhandImage("ghcr.io/finsys/dockhand:latest"))
        assertTrue(SelfhstIconMatcher.isDockhandImage("fnsys/dockhand:v1.0.62"))
        assertEquals("plex", SelfhstIconMatcher.parseSelfhstOverride("selfhst:plex"))
        assertTrue(SelfhstIconMatcher.isCustomIconOverride("custom:container"))
    }

    @Test
    fun imagePruneResultCountingAndSummary() {
        val tagged = listOf(
            ImagePruneDeletedEntry(untagged = "nginx:1.25"),
            ImagePruneDeletedEntry(untagged = "redis:7"),
            ImagePruneDeletedEntry(untagged = "nginx@sha256:abc"),
            ImagePruneDeletedEntry(deleted = "sha256:111"),
            ImagePruneDeletedEntry(deleted = "sha256:222")
        )
        assertEquals(2, ImagePruneResult.countDeleted(tagged))

        val digestOnly = listOf(
            ImagePruneDeletedEntry(untagged = "nginx@sha256:abc"),
            ImagePruneDeletedEntry(deleted = "sha256:111")
        )
        assertEquals(1, ImagePruneResult.countDeleted(digestOnly))

        val danglingLayers = listOf(
            ImagePruneDeletedEntry(deleted = "sha256:111"),
            ImagePruneDeletedEntry(deleted = "sha256:222")
        )
        assertEquals(2, ImagePruneResult.countDeleted(danglingLayers))

        assertEquals(
            "No unused images to prune",
            ImagePruneResult(0, 0L).summaryMessage(danglingOnly = false)
        )
        assertEquals(
            "No dangling images to prune",
            ImagePruneResult(0, null).summaryMessage(danglingOnly = true)
        )
        val summary = ImagePruneResult(3, 524_288_000L).summaryMessage(danglingOnly = false)
        assertTrue(summary.startsWith("Pruned 3 images · "))
        assertTrue(summary.endsWith(" freed"))
    }
}
