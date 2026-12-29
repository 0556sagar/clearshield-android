package dev.clearshield.android

import android.content.Context
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit

object HostsRepository {
    private val fallbackDomains = setOf(
        "doubleclick.net", "googlesyndication.com", "googleadservices.com", "googletagmanager.com",
        "google-analytics.com", "adservice.google.com", "adnxs.com", "adsrvr.org", "adform.net",
        "app-measurement.com", "facebook.net", "analytics.facebook.com", "taboola.com", "outbrain.com",
        "scorecardresearch.com", "criteo.com", "criteo.net", "hotjar.com", "branch.io", "adjust.com",
        "appsflyer.com", "unityads.unity3d.com", "vungle.com", "applovin.com", "chartboost.com"
    )

    /** Downloads enabled sources, parses them as data, and stores a normalized domain set. */
    fun refresh(context: Context): Set<String> {
        val collected = LinkedHashSet<String>()
        AppPrefs.enabledSources(context).forEach { source ->
            try {
                val connection = (URL(source).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 12_000
                    readTimeout = 18_000
                    requestMethod = "GET"
                    setRequestProperty("User-Agent", "ClearShield/1.0 (Android DNS blocker)")
                    instanceFollowRedirects = true
                }
                try {
                    val code = connection.responseCode
                    if (code in 200..299) {
                        val text = connection.inputStream.bufferedReader().use { reader ->
                            val out = StringBuilder()
                            val buffer = CharArray(8192)
                            var total = 0
                            while (true) {
                                val count = reader.read(buffer)
                                if (count < 0) break
                                total += count
                                if (total > 8 * 1024 * 1024) throw IllegalStateException("Hosts source exceeds 8 MiB")
                                out.append(buffer, 0, count)
                            }
                            out.toString()
                        }
                        collected.addAll(HostParser.parse(text))
                    }
                } finally {
                    connection.disconnect()
                }
            } catch (_: Exception) {
                // A failed source must not erase the last working list.
            }
        }

        val finalDomains = when {
            collected.isNotEmpty() -> collected
            AppPrefs.blockedDomains(context).isNotEmpty() -> AppPrefs.blockedDomains(context)
            else -> fallbackDomains
        }.toMutableSet()

        if (collected.isNotEmpty()) {
            AppPrefs.saveBlockedDomains(context, finalDomains)
        }
        return finalDomains
    }

    fun seedFallback(context: Context) {
        AppPrefs.seedBlockedDomains(context, fallbackDomains)
    }

    fun initialDomainCount(context: Context): Int = AppPrefs.effectiveBlockedDomains(context).size
}
