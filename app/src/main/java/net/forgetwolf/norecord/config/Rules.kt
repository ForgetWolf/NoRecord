package net.forgetwolf.norecord.config

/** Shared wire format. Hooked processes never load UI classes. */
object Rules {
    const val GROUP = "rules"
    const val CAPTURE = "blocked_capture"
    const val BRIGHTNESS = "system_brightness"

    fun packages(values: Map<String, *>, key: String): Set<String> =
        (values[key] as? Set<*>)?.filterIsInstance<String>()?.toSet().orEmpty()
}

data class RuleSnapshot(val blockedCapture: Set<String>, val systemBrightness: Set<String>) {
    /** Scope revocation must remove both policies from the published snapshot. */
    fun forScope(scope: Set<String>) = RuleSnapshot(blockedCapture.intersect(scope), systemBrightness.intersect(scope))

    companion object {
        fun decode(values: Map<String, *>) = RuleSnapshot(
            Rules.packages(values, Rules.CAPTURE), Rules.packages(values, Rules.BRIGHTNESS))
    }
}
