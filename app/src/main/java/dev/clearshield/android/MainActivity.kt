package dev.clearshield.android

import android.app.AlertDialog
import android.net.VpnService
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private lateinit var page: LinearLayout
    private lateinit var statusText: TextView
    private lateinit var domainText: TextView
    private lateinit var updatedText: TextView
    private lateinit var rootSwitch: Switch

    companion object {
        private const val VPN_REQUEST = 4301
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        HostsRepository.seedFallback(this)
        buildScreen()
        refreshStatus()
    }

    override fun onResume() {
        super.onResume()
        val prefs = AppPrefs.prefs(this)
        if (prefs.getString(AppPrefs.KEY_MODE, "vpn") == "root" &&
            prefs.getBoolean(AppPrefs.KEY_ROOT_PENDING_ACTIVE, false)) {
            worker.execute {
                val live = RootHostsInstaller.isProtectionLive()
                if (live != null) {
                    prefs.edit().putBoolean(AppPrefs.KEY_ACTIVE, live).apply()
                }
                main.post { refreshStatus() }
            }
        }
    }

    private fun buildScreen() {
        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.rgb(246, 248, 250))
            isFillViewport = true
        }
        page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(22), dp(20), dp(28))
        }
        scroll.addView(page)
        setContentView(scroll)

        val title = TextView(this).apply {
            text = "ClearShield"
            textSize = 29f
            setTextColor(Color.rgb(20, 31, 42))
            typeface = Typeface.DEFAULT_BOLD
        }
        page.addView(title)
        page.addView(label("Private DNS protection for a cleaner Android experience", 14f, Color.DKGRAY))
        page.addView(space(18))

        val statusCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(20), dp(20), dp(20))
            background = rounded(Color.rgb(20, 105, 91), 22)
        }
        statusText = TextView(this).apply {
            text = "Protection is off"
            textSize = 20f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
        }
        domainText = TextView(this).apply {
            text = "0 domains in your blocklist"
            textSize = 16f
            setTextColor(Color.WHITE)
        }
        updatedText = TextView(this).apply {
            text = "Lists updated: Never"
            textSize = 12f
            setTextColor(Color.rgb(220, 240, 235))
        }
        statusCard.addView(statusText)
        statusCard.addView(space(8))
        statusCard.addView(domainText)
        statusCard.addView(space(5))
        statusCard.addView(updatedText)
        page.addView(statusCard, matchWrap())

        page.addView(space(14))
        rootSwitch = Switch(this).apply {
            text = "Use root hosts mode (Magisk / KernelSU)"
            textSize = 15f
            setTextColor(Color.rgb(25, 35, 45))
            isChecked = AppPrefs.prefs(this@MainActivity).getString(AppPrefs.KEY_MODE, "vpn") == "root"
            setOnCheckedChangeListener { _, checked ->
                AppPrefs.prefs(this@MainActivity).edit()
                    .putString(AppPrefs.KEY_MODE, if (checked) "root" else "vpn")
                    .apply()
                refreshStatus()
            }
        }
        page.addView(rootSwitch, matchWrap())

        page.addView(actionButton("Enable protection") { enableProtection() })
        page.addView(actionButton("Disable protection") { disableProtection() })
        page.addView(actionButton("Update blocklists") { updateLists() })

        page.addView(sectionTitle("Manage protection"))
        page.addView(actionButton("Block or allow a domain") { addRuleDialog() })
        page.addView(actionButton("Manage blocklist sources") { sourcesDialog() })
        page.addView(actionButton("DNS provider: Cloudflare / Quad9") { dnsDialog() })
        page.addView(actionButton("Install / refresh root hosts module") { installRootModule() })
        page.addView(actionButton("Remove root hosts module") { removeRootModule() })

        page.addView(sectionTitle("Recent DNS activity"))
        page.addView(actionButton("View DNS activity log") { logsDialog() })
        page.addView(space(10))
        page.addView(label(
            "VPN mode filters IPv4 UDP DNS on port 53. Root mode applies hosts changes live when the root manager exposes a writable mounted hosts file; first-time module activation may need one reboot. Disabling protection restores the saved hosts file immediately when live apply is supported. DNS-over-HTTPS, hard-coded IPs and some Private DNS configurations may bypass filtering.",
            12f, Color.rgb(95, 105, 115)
        ))
    }

    private fun enableProtection() {
        if (rootSwitch.isChecked) {
            installRootModule()
            return
        }
        val prepare = VpnService.prepare(this)
        if (prepare != null) {
            @Suppress("DEPRECATION")
            startActivityForResult(prepare, VPN_REQUEST)
        } else startVpnService()
    }

    private fun startVpnService() {
        AppPrefs.prefs(this).edit().putString(AppPrefs.KEY_MODE, "vpn").apply()
        val intent = Intent(this, DnsVpnService::class.java)
        try {
            if (android.os.Build.VERSION.SDK_INT >= 26) startForegroundService(intent) else startService(intent)
            Toast.makeText(this, "Starting ClearShield VPN protection…", Toast.LENGTH_SHORT).show()
        } catch (error: Exception) {
            Toast.makeText(this, error.message ?: "Could not start VPN protection", Toast.LENGTH_LONG).show()
        }
        main.postDelayed({ refreshStatus() }, 300)
        main.postDelayed({ refreshStatus() }, 1_000)
    }

    @Deprecated("Deprecated by Android; retained for broad device compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == VPN_REQUEST && resultCode == RESULT_OK) startVpnService()
    }

    private fun stopVpnProtection() {
        val intent = Intent(this, DnsVpnService::class.java).setAction(DnsVpnService.ACTION_STOP)
        try {
            startService(intent)
        } catch (_: Exception) {
            // stopService also tears down the TUN interface and invokes onDestroy.
            try { stopService(Intent(this, DnsVpnService::class.java)) } catch (_: Exception) { }
        }
    }

    private fun disableProtection() {
        // Always stop the VPN first, even if root mode was selected previously.
        stopVpnProtection()
        val prefs = AppPrefs.prefs(this)
        val rootMayBeInstalled = rootSwitch.isChecked ||
            prefs.getBoolean(AppPrefs.KEY_ROOT_PENDING_ACTIVE, false)

        if (!rootMayBeInstalled) {
            prefs.edit().putBoolean(AppPrefs.KEY_ACTIVE, false).apply()
            refreshStatus()
            Toast.makeText(this, "ClearShield protection is OFF", Toast.LENGTH_SHORT).show()
            return
        }

        Toast.makeText(this, "Disabling ClearShield hosts protection…", Toast.LENGTH_SHORT).show()
        worker.execute {
            val result = RootHostsInstaller.disableProtection(this)
            main.post {
                if (result.success) {
                    prefs.edit().putBoolean(AppPrefs.KEY_ACTIVE, false).apply()
                } else {
                    // Keep the status honest if the live hosts file could not be changed.
                    RootHostsInstaller.isProtectionLive()?.let { live ->
                        prefs.edit().putBoolean(AppPrefs.KEY_ACTIVE, live).apply()
                    }
                }
                Toast.makeText(this, result.message, Toast.LENGTH_LONG).show()
                refreshStatus()
            }
        }
    }

    private fun updateLists() {
        Toast.makeText(this, "Updating hosts sources…", Toast.LENGTH_SHORT).show()
        worker.execute {
            val result = try { HostsRepository.refresh(this) } catch (_: Exception) { emptySet() }
            main.post {
                Toast.makeText(this, "Loaded ${result.size} blocked domains", Toast.LENGTH_LONG).show()
                refreshStatus()
            }
        }
    }

    private fun installRootModule() {
        Toast.makeText(this, "Requesting root permission…", Toast.LENGTH_SHORT).show()
        worker.execute {
            val result = RootHostsInstaller.install(this)
            main.post {
                Toast.makeText(this, result.message, Toast.LENGTH_LONG).show()
                refreshStatus()
            }
        }
    }

    private fun removeRootModule() {
        stopVpnProtection()
        worker.execute {
            val result = RootHostsInstaller.uninstall(this)
            main.post {
                Toast.makeText(this, result.message, Toast.LENGTH_LONG).show()
                refreshStatus()
            }
        }
    }

    private fun addRuleDialog() {
        val input = EditText(this).apply {
            hint = "example.com"
            setSingleLine(true)
        }
        val options = arrayOf("Block this domain", "Allow this domain")
        AlertDialog.Builder(this)
            .setTitle("Add a domain rule")
            .setView(input)
            .setPositiveButton("Block") { _, _ ->
                val domain = input.text.toString().trim()
                if (HostParser.normalize(domain) == null) {
                    Toast.makeText(this, "Enter a valid domain", Toast.LENGTH_SHORT).show()
                } else {
                    AppPrefs.addRule(this, domain, false)
                    Toast.makeText(this, "Domain blocked", Toast.LENGTH_SHORT).show()
                    refreshStatus()
                }
            }
            .setNeutralButton("Allow") { _, _ ->
                val domain = input.text.toString().trim()
                if (HostParser.normalize(domain) == null) {
                    Toast.makeText(this, "Enter a valid domain", Toast.LENGTH_SHORT).show()
                } else {
                    AppPrefs.addRule(this, domain, true)
                    Toast.makeText(this, "Domain allowed", Toast.LENGTH_SHORT).show()
                    refreshStatus()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun sourcesDialog() {
        val sources = AppPrefs.allSources(this).toList().sorted()
        val disabled = AppPrefs.prefs(this).getStringSet("disabled_sources", emptySet()) ?: emptySet()
        val checked = sources.map { it !in disabled }.toBooleanArray()
        AlertDialog.Builder(this)
            .setTitle("Enabled hosts sources")
            .setMultiChoiceItems(sources.toTypedArray(), checked) { _, which, enabled ->
                AppPrefs.setSourceEnabled(this, sources[which], enabled)
            }
            .setPositiveButton("Done", null)
            .setNeutralButton("Add source") { _, _ -> addSourceDialog() }
            .setNegativeButton("Remove first source") { _, _ ->
                if (sources.isNotEmpty()) AppPrefs.removeSource(this, sources.first())
                refreshStatus()
            }
            .show()
    }

    private fun addSourceDialog() {
        val input = EditText(this).apply {
            hint = "https://example.com/hosts.txt"
            setSingleLine(true)
        }
        AlertDialog.Builder(this)
            .setTitle("Add hosts source URL")
            .setView(input)
            .setPositiveButton("Add") { _, _ ->
                val url = input.text.toString().trim()
                if (url.startsWith("https://")) {
                    AppPrefs.addSource(this, url)
                    Toast.makeText(this, "Source added", Toast.LENGTH_SHORT).show()
                } else Toast.makeText(this, "Use an HTTPS URL", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun dnsDialog() {
        val labels = arrayOf("Cloudflare (1.1.1.1)", "Quad9 (9.9.9.9)")
        val values = arrayOf("1.1.1.1", "9.9.9.9")
        val selected = if (AppPrefs.prefs(this).getString(AppPrefs.KEY_DNS_SERVER, "1.1.1.1") == "9.9.9.9") 1 else 0
        AlertDialog.Builder(this)
            .setTitle("Select upstream DNS")
            .setSingleChoiceItems(labels, selected) { dialog, which ->
                AppPrefs.prefs(this).edit().putString(AppPrefs.KEY_DNS_SERVER, values[which]).apply()
                dialog.dismiss()
                Toast.makeText(this, "DNS provider updated", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun logsDialog() {
        val entries = AppPrefs.logs(this).takeLast(100).reversed()
        val message = if (entries.isEmpty()) "No DNS requests have been recorded yet." else entries.joinToString("\n")
        AlertDialog.Builder(this)
            .setTitle("Recent DNS activity")
            .setMessage(message)
            .setPositiveButton("Close", null)
            .show()
    }

    private fun refreshStatus() {
        if (!::statusText.isInitialized) return
        val prefs = AppPrefs.prefs(this)
        val mode = prefs.getString(AppPrefs.KEY_MODE, "vpn") ?: "vpn"
        val count = AppPrefs.effectiveBlockedDomains(this).size
        domainText.text = "$count domains in your blocklist"
        updatedText.text = "Lists updated: ${AppPrefs.lastUpdated(this)}"

        if (mode == "root") {
            statusText.text = "Checking root hosts protection…"
            worker.execute {
                val live = RootHostsInstaller.isProtectionLive()
                main.post {
                    when (live) {
                        true -> {
                            prefs.edit().putBoolean(AppPrefs.KEY_ACTIVE, true).apply()
                            statusText.text = "Protection is active · Root hosts"
                        }
                        false -> {
                            prefs.edit().putBoolean(AppPrefs.KEY_ACTIVE, false).apply()
                            statusText.text = "Protection is off"
                        }
                        null -> statusText.text = "Protection state unavailable · Root error"
                    }
                }
            }
        } else {
            val active = DnsVpnService.isProtectionRunning()
            prefs.edit().putBoolean(AppPrefs.KEY_ACTIVE, active).apply()
            statusText.text = if (active) "Protection is active · VPN" else "Protection is off"
        }
    }

    private fun actionButton(text: String, action: () -> Unit) = Button(this).apply {
        this.text = text
        isAllCaps = false
        textSize = 15f
        setOnClickListener { action() }
    }

    private fun sectionTitle(text: String) = label(text, 18f, Color.rgb(20, 31, 42)).apply {
        typeface = Typeface.DEFAULT_BOLD
        setPadding(0, dp(18), 0, dp(5))
    }

    private fun label(text: String, size: Float, color: Int) = TextView(this).apply {
        this.text = text
        textSize = size
        setTextColor(color)
    }

    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }

    private fun space(height: Int) = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(1, dp(height))
    }

    private fun matchWrap() = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
    )

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        worker.shutdownNow()
        super.onDestroy()
    }
}
