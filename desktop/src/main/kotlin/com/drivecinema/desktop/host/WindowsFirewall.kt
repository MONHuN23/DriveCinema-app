package com.drivecinema.desktop.host

import com.drivecinema.app.core.logging.AppLog
import com.sun.jna.platform.win32.Advapi32Util
import com.sun.jna.platform.win32.WinReg
import java.util.concurrent.TimeUnit

/** What the Windows firewall does with the phone and the TV. */
enum class FirewallState {
    /** Nothing is known to be in the way; Windows may still ask. */
    OPEN,
    PUBLIC_NETWORK,
    APP_BLOCKED
}

/** BUG-037: whether paired devices can get through to this app. It only reads; the firewall is the user's to change. */
object WindowsFirewall {
    private const val TAG = "WindowsFirewall"
    private const val RULES_KEY = "SYSTEM\\CurrentControlSet\\Services\\SharedAccess\\Parameters\\FirewallPolicy\\FirewallRules"
    private const val TCP = "6"

    /** The networks with internet only: virtual adapters (Docker, Hyper-V) are Public ones too. */
    private const val NETWORKS = "Get-NetConnectionProfile | Where-Object IPv4Connectivity -eq Internet | ForEach-Object { \$_.NetworkCategory }"

    /** Takes a second or two: call on IO. [FirewallState.OPEN] when Windows doesn't say. */
    fun state(): FirewallState = runCatching {
        val app = ProcessHandle.current().info().command().get()
        val rules = Advapi32Util.registryGetValues(WinReg.HKEY_LOCAL_MACHINE, RULES_KEY).values.map { it.toString() }
        stateOf(networks(), rules, app)
    }.onFailure { AppLog.w(TAG, "The firewall couldn't be read: ${it.javaClass.simpleName}") }.getOrDefault(FirewallState.OPEN)

    /**
     * [networks]: "Public", "Private" or "DomainAuthenticated" for each network in use. [rules] as the registry has them:
     * "v2.10|Action=Block|Active=TRUE|Dir=In|Protocol=6|Profile=Public|App=C:\…\drivecinema.exe|…"; without a profile or
     * a protocol a rule is for all of them. A block wins over an allow, as in Windows. One open network is enough.
     */
    internal fun stateOf(networks: List<String>, rules: List<String>, app: String): FirewallState {
        val own = rules.map(::fieldsOf).filter {
            it["App"]?.any { path -> expand(path).equals(app, ignoreCase = true) } == true &&
                it["Active"] == listOf("TRUE") && it["Dir"] == listOf("In") && it["Protocol"].let { p -> p == null || TCP in p }
        }
        fun isBlocked(network: String): Boolean {
            val actions = own.filter { rule -> rule["Profile"]?.any { network.startsWith(it) } != false }.flatMap { it["Action"].orEmpty() }
            return "Block" in actions || (network == "Public" && "Allow" !in actions)
        }
        return when {
            networks.isEmpty() || !networks.all(::isBlocked) -> FirewallState.OPEN
            "Public" in networks -> FirewallState.PUBLIC_NETWORK
            else -> FirewallState.APP_BLOCKED
        }
    }

    private fun fieldsOf(rule: String): Map<String, List<String>> =
        rule.split('|').filter { '=' in it }.groupBy({ it.substringBefore('=') }, { it.substringAfter('=') })

    private fun expand(path: String) = Regex("%([^%]+)%").replace(path) { System.getenv(it.groupValues[1]) ?: it.value }

    private fun networks(): List<String> {
        val powerShell = "${System.getenv("SystemRoot")}\\System32\\WindowsPowerShell\\v1.0\\powershell.exe"
        val process = ProcessBuilder(powerShell, "-NoProfile", "-NonInteractive", "-Command", NETWORKS).redirectErrorStream(true).start()
        process.outputStream.close()
        // The answer is a few words, so it fits in the pipe while this waits.
        if (!process.waitFor(15, TimeUnit.SECONDS)) {
            process.destroyForcibly()
            return emptyList()
        }
        return process.inputStream.bufferedReader().readLines().map { it.trim() }.filter { it in listOf("Public", "Private", "DomainAuthenticated") }
    }
}
