package com.github.libretube.util

import com.github.libretube.obj.update.UpdateAsset

/** When to look for a new GenTube on GitHub and whether what is there is newer. */
object UpdateRules {
    private const val DAY_MS = 24 * 60 * 60 * 1000L

    /**
     * Whether [remote] (a release name such as "GenTube 32.2") is a later version than [current]
     * (the app's version name, "32.1"). Numbers are compared one by one, so 32.10 is after 32.9.
     */
    fun isNewer(remote: String, current: String): Boolean {
        val a = numbers(remote)
        val b = numbers(current)
        if (a.isEmpty()) return false
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    /** At most one automatic check a day. A clock set back counts as due. */
    fun isCheckDue(lastCheck: Long, now: Long) = now < lastCheck || now - lastCheck >= DAY_MS

    /** The APK to download from a release, if it has one. */
    fun apkUrl(assets: List<UpdateAsset>) =
        assets.firstOrNull { it.name.endsWith(".apk", ignoreCase = true) }?.downloadUrl

    /** Heading in the release notes after which comes how to install from the release page. */
    const val INSTALL_HEADING = "## Cách cài"

    /** The release notes as shown in the app: the install part is for people on the GitHub page. */
    fun notesForApp(body: String) = body.substringBefore(INSTALL_HEADING).trim()

    private fun numbers(text: String) =
        Regex("\\d+").findAll(text).map { it.value.toLongOrNull() ?: 0 }.toList()
}
