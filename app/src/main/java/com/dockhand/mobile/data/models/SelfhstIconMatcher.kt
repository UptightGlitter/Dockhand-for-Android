package com.dockhand.mobile.data.models

import java.util.concurrent.ConcurrentHashMap

/**
 * Matches Docker container images and names against Dockhand's selfh.st icon manifest,
 * mirroring Dockhand Web's exact matching rules and high-confidence alias table.
 */
class SelfhstIconMatcher(private val knownRefs: Set<String>) {
    private val separatorless: Map<String, String> = buildMap(knownRefs.size) {
        for (ref in knownRefs) {
            put(stripSeparators(ref), ref)
        }
    }
    private val cache = ConcurrentHashMap<String, String>()

    fun match(image: String, name: String = ""): String? {
        if (knownRefs.isEmpty()) return null
        val key = "$image\u0000$name"
        cache[key]?.let { cached -> return cached.ifEmpty { null } }

        val resolved = resolveBase(imageBasename(image))
            ?: resolveBase(containerNameBase(name))
            ?: matchByNamespace(image)

        cache[key] = resolved ?: ""
        return resolved
    }

    private fun resolveBase(base: String): String? {
        if (base.isEmpty()) return null
        val alias = IMAGE_ALIASES[base]
        if (alias != null && alias in knownRefs) return alias
        if (base in knownRefs) return base
        val stripped = stripSeparators(base)
        if (stripped.isEmpty()) return null
        return separatorless[stripped]
    }

    private fun matchByNamespace(image: String): String? {
        val ns = imageNamespace(image)
        if (ns.isEmpty()) return null

        val qualified = resolveBase("$ns-${imageBasename(image)}")
        if (qualified != null) return qualified

        if (!imageIsTheVendor(ns, image)) return null
        return resolveBase(ns)
    }

    companion object {
        private val IMAGE_ALIASES = mapOf(
            "pms-docker" to "plex",
            "plexinc" to "plex",
            "homeassistant" to "home-assistant",
            "hass" to "home-assistant",
            "pihole" to "pi-hole",
            "adguardhome" to "adguard-home",
            "portainer-ce" to "portainer",
            "portainer-ee" to "portainer",
            "qbittorrentvpn" to "qbittorrent",
            "postgres" to "postgresql",
            "mongo" to "mongodb",
            "vmalert" to "victoriametrics",
            "vmagent" to "victoriametrics"
        )

        private val DISTRIBUTOR_NAMESPACES = setOf(
            "library",
            "linuxserver",
            "bitnami",
            "hotio",
            "binhex",
            "jlesage",
            "11notes",
            "ubuntu",
            "debian",
            "centos",
            "fedora",
            "alpine",
            "rockylinux",
            "almalinux",
            "opensuse",
            "archlinux",
            "kalilinux",
            "nixos",
            "gentoo",
            "amazonlinux",
            "oraclelinux",
            "redhat"
        )

        private val REPLICA_SUFFIX = Regex("[-_]\\d+$")
        private val NON_ALNUM = Regex("[^a-z0-9]")

        fun imageBasename(image: String): String {
            var s = image.trim().lowercase()
            if (s.isEmpty()) return ""
            s = s.substringBefore('@')
            val lastColon = s.lastIndexOf(':')
            val lastSlash = s.lastIndexOf('/')
            if (lastColon > lastSlash) s = s.substring(0, lastColon)
            return s.substring(lastSlash + 1)
        }

        fun imageNamespace(image: String): String {
            val rawParts = image.trim().lowercase().substringBefore('@').split('/').toMutableList()
            if (rawParts.size > 1 && (rawParts[0].contains('.') || rawParts[0].contains(':') || rawParts[0] == "localhost")) {
                rawParts.removeAt(0)
            }
            if (rawParts.size != 2 || rawParts[0] in DISTRIBUTOR_NAMESPACES) return ""
            return rawParts[0]
        }

        fun containerNameBase(name: String): String {
            var s = name.trim().lowercase()
            if (s.isEmpty()) return ""
            if (s.startsWith('/')) s = s.substring(1)
            return s.replace(REPLICA_SUFFIX, "")
        }

        fun isDockhandImage(image: String): Boolean {
            val s = image.trim().lowercase().substringBefore('@')
            val base = imageBasename(s)
            if (base != "dockhand") return false
            val ns = imageNamespace(s)
            return ns.isEmpty() || ns == "finsys" || ns == "fnsys"
        }

        fun parseSelfhstOverride(override: String?): String? {
            val raw = override?.trim().orEmpty()
            return if (raw.startsWith("selfhst:", ignoreCase = true)) {
                raw.substringAfter(':').trim().lowercase().takeIf { it.isNotEmpty() }
            } else null
        }

        fun isCustomIconOverride(override: String?): Boolean {
            val raw = override?.trim().orEmpty()
            return raw.startsWith("custom:", ignoreCase = true)
        }

        private fun stripSeparators(s: String): String = s.replace("-", "").replace("_", "")

        private fun imageIsTheVendor(ns: String, image: String): Boolean {
            val vendor = ns.replace(NON_ALNUM, "")
            val app = imageBasename(image).replace(NON_ALNUM, "")
            if (vendor.isEmpty() || app.isEmpty()) return false
            if (app.startsWith(vendor) || vendor.startsWith(app)) return true
            val max = minOf(vendor.length, app.length)
            var shared = 0
            while (shared < max && vendor[shared] == app[shared]) shared++
            return shared >= 4
        }
    }
}
