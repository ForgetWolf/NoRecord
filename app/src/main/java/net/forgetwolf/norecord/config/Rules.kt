package net.forgetwolf.norecord.config

/** Shared wire format. Hooked processes never load UI classes. */
object Rules {
    const val GROUP = "rules"
    const val LEGACY_CAPTURE = "blocked_capture"
    const val PROJECTION = "blocked_projection"
    const val SCREENSHOT = "blocked_screenshot"
    const val BRIGHTNESS = "system_brightness"

    fun packages(values: Map<String, *>, key: String): Set<String> =
        (values[key] as? Set<*>)?.filterIsInstance<String>()?.toSet().orEmpty()
}

data class RuleSnapshot(
    val blockedProjection: Set<String> = emptySet(),
    val blockedScreenshots: Set<String> = emptySet(),
    val systemBrightness: Set<String> = emptySet(),
) {
    /** Scope revocation must remove both policies from the published snapshot. */
    fun forScope(scope: Set<String>) = RuleSnapshot(
        blockedProjection.intersect(scope), blockedScreenshots.intersect(scope), systemBrightness.intersect(scope))

    fun withRule(packageName: String, key: String, enabled: Boolean): RuleSnapshot {
        fun Set<String>.toggle() = if (enabled) this + packageName else this - packageName
        return when (key) {
            Rules.PROJECTION -> copy(blockedProjection = blockedProjection.toggle())
            Rules.SCREENSHOT -> copy(blockedScreenshots = blockedScreenshots.toggle())
            Rules.BRIGHTNESS -> copy(systemBrightness = systemBrightness.toggle())
            else -> error("Unknown rule: $key")
        }
    }

    companion object {
        fun decode(values: Map<String, *>): RuleSnapshot {
            val legacy = Rules.packages(values, Rules.LEGACY_CAPTURE)
            return RuleSnapshot(
                if (values.containsKey(Rules.PROJECTION)) Rules.packages(values, Rules.PROJECTION) else legacy,
                if (values.containsKey(Rules.SCREENSHOT)) Rules.packages(values, Rules.SCREENSHOT) else legacy,
                Rules.packages(values, Rules.BRIGHTNESS))
        }
    }
}
