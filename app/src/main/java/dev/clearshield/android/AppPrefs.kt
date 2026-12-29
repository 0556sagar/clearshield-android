package dev.clearshield.android

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object AppPrefs {
    private const val FILE = "clearshield_settings"
    private const val KEY_SOURCES = "sources"
    private const val KEY_DISABLED_SOURCES = "disabled_sources"
    private const val KEY_BLOCKS = "blocked_domains"
    private const val KEY_BLOCK_RULES = "block_rules"
    private const val KEY_ALLOW_RULES = "allow_rules"
    private const val KEY_LOGS = "dns_logs"

    const val KEY_MODE = "protection_mode"
    const val KEY_ACTIVE = "protection_active"
    const val KEY_BLOCKED_COUNT = "blocked_count"
    const val KEY_UPDATED_AT = "updated_at"
    const val KEY_AUTO_START = "auto_start"
    const val KEY_DNS_SERVER = "dns_server"
    const val KEY_ROOT_PENDING_REBOOT = "root_pending_reboot"
    const val KEY_ROOT_PENDING_ACTIVE = "root_pending_active"
    const val KEY_ROOT_INSTALL_BOOT_COUNT = "root_install_boot_count"

    private val defaultSources = setOf(
        "https://adaway.org/hosts.txt",
        "https://raw.githubusercontent.com/StevenBlack/hosts/master/hosts"
    )

    fun prefs(context: Context) = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun allSources(context: Context): Set<String> {
        val p = prefs(context)
        return p.getStringSet(KEY_SOURCES, null)?.toSet() ?: defaultSources
    }

    fun enabledSources(context: Context): Set<String> {
        val p = prefs(context)
        val all = allSources(context)
        val disabled = p.getStringSet(KEY_DISABLED_SOURCES, emptySet()) ?: emptySet()
        return all - disabled
    }

    fun addSource(context: Context, url: String) {
        val p = prefs(context)
        p.edit().putStringSet(KEY_SOURCES, allSources(context) + url.trim()).apply()
    }

    fun setSourceEnabled(context: Context, url: String, enabled: Boolean) {
        val p = prefs(context)
        val disabled = (p.getStringSet(KEY_DISABLED_SOURCES, emptySet()) ?: emptySet()).toMutableSet()
        if (enabled) disabled.remove(url) else disabled.add(url)
        p.edit().putStringSet(KEY_DISABLED_SOURCES, disabled).apply()
    }

    fun removeSource(context: Context, url: String) {
        val p = prefs(context)
        p.edit()
            .putStringSet(KEY_SOURCES, allSources(context) - url)
            .putStringSet(KEY_DISABLED_SOURCES, (p.getStringSet(KEY_DISABLED_SOURCES, emptySet()) ?: emptySet()) - url)
            .apply()
    }

    fun blockedDomains(context: Context): Set<String> =
        prefs(context).getStringSet(KEY_BLOCKS, emptySet())?.toSet() ?: emptySet()

    fun allowRules(context: Context): Set<String> =
        prefs(context).getStringSet(KEY_ALLOW_RULES, emptySet())?.toSet() ?: emptySet()

    fun blockRules(context: Context): Set<String> =
        prefs(context).getStringSet(KEY_BLOCK_RULES, emptySet())?.toSet() ?: emptySet()

    fun isBlocked(context: Context, domain: String): Boolean {
        val normalized = HostParser.normalize(domain) ?: return false
        val allow = allowRules(context)
        if (allow.any { normalized == it || normalized.endsWith(".$it") }) return false
        val customBlock = blockRules(context)
        if (customBlock.any { normalized == it || normalized.endsWith(".$it") }) return true
        val blocked = blockedDomains(context)
        return blocked.any { normalized == it || normalized.endsWith(".$it") }
    }

    fun addRule(context: Context, domain: String, allow: Boolean) {
        val normalized = HostParser.normalize(domain) ?: return
        val p = prefs(context)
        val key = if (allow) KEY_ALLOW_RULES else KEY_BLOCK_RULES
        val otherKey = if (allow) KEY_BLOCK_RULES else KEY_ALLOW_RULES
        val current = (p.getStringSet(key, emptySet()) ?: emptySet()).toMutableSet()
        val other = (p.getStringSet(otherKey, emptySet()) ?: emptySet()).toMutableSet()
        current.add(normalized)
        other.remove(normalized)
        p.edit().putStringSet(key, current).putStringSet(otherKey, other).apply()
    }

    fun removeRule(context: Context, domain: String, allow: Boolean) {
        val key = if (allow) KEY_ALLOW_RULES else KEY_BLOCK_RULES
        val p = prefs(context)
        val current = (p.getStringSet(key, emptySet()) ?: emptySet()).toMutableSet()
        current.remove(domain)
        p.edit().putStringSet(key, current).apply()
    }

    fun effectiveBlockedDomains(context: Context): Set<String> {
        val blocked = blockedDomains(context) + blockRules(context)
        val allow = allowRules(context)
        return blocked.filterNot { candidate -> allow.any { candidate == it || candidate.endsWith(".$it") } }.toSet()
    }

    fun saveBlockedDomains(context: Context, domains: Set<String>) {
        prefs(context).edit()
            .putStringSet(KEY_BLOCKS, domains)
            .putLong(KEY_UPDATED_AT, System.currentTimeMillis())
            .apply()
    }

    fun seedBlockedDomains(context: Context, domains: Set<String>) {
        if (blockedDomains(context).isEmpty()) {
            prefs(context).edit().putStringSet(KEY_BLOCKS, domains).apply()
        }
    }

    fun addLog(context: Context, domain: String, blocked: Boolean) {
        val p = prefs(context)
        val current = (p.getStringSet(KEY_LOGS, emptySet()) ?: emptySet()).toMutableSet()
        val time = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        current.add("$time|${if (blocked) "BLOCKED" else "ALLOWED"}|$domain")
        val newest = current.toList().takeLast(150).toSet()
        val editor = p.edit().putStringSet(KEY_LOGS, newest)
        if (blocked) editor.putInt(KEY_BLOCKED_COUNT, p.getInt(KEY_BLOCKED_COUNT, 0) + 1)
        editor.apply()
    }

    fun logs(context: Context): List<String> =
        (prefs(context).getStringSet(KEY_LOGS, emptySet()) ?: emptySet()).toList().sortedDescending()

    fun lastUpdated(context: Context): String {
        val time = prefs(context).getLong(KEY_UPDATED_AT, 0L)
        if (time == 0L) return "Never"
        return SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault()).format(Date(time))
    }
}
