package com.drivecinema.desktop.host

import org.junit.Assert.assertEquals
import org.junit.Test

/** BUG-037: what is in the way of paired devices, from the network's kind and the firewall's rules for this app. */
class WindowsFirewallTest {
    private val app = "C:\\Users\\boss\\AppData\\Local\\DriveCinema\\DriveCinema.exe"

    private fun rule(action: String, profile: String? = null, protocol: String? = "6", path: String = app.lowercase(), active: String = "TRUE") =
        listOfNotNull("v2.10", "Action=$action", "Active=$active", "Dir=In", protocol?.let { "Protocol=$it" }, profile?.let { "Profile=$it" }, "App=$path", "Name=drivecinema.exe", "Defer=User", "")
            .joinToString("|")

    private fun state(vararg networks: String, rules: List<String> = emptyList()) = WindowsFirewall.stateOf(networks.toList(), rules, app)

    @Test
    fun aPrivateNetworkWithoutABlockIsOpen() {
        assertEquals(FirewallState.OPEN, state("Private"))
        assertEquals(FirewallState.OPEN, state("Private", rules = listOf(rule("Allow", "Private"), rule("Block", "Public"))))
        assertEquals("Windows didn't say", FirewallState.OPEN, state())
    }

    @Test
    fun aPublicNetworkIsInTheWayUnlessTheAppIsAllowedThere() {
        assertEquals(FirewallState.PUBLIC_NETWORK, state("Public"))
        assertEquals(FirewallState.PUBLIC_NETWORK, state("Public", rules = listOf(rule("Block", "Public"), rule("Block", "Public", "17"))))
        assertEquals(FirewallState.PUBLIC_NETWORK, state("Public", rules = listOf(rule("Allow", "Private"))))
        assertEquals("a block wins", FirewallState.PUBLIC_NETWORK, state("Public", rules = listOf(rule("Allow", "Public"), rule("Block", "Public"))))
        assertEquals(FirewallState.OPEN, state("Public", rules = listOf(rule("Allow", "Public"))))
        assertEquals("one open network is enough", FirewallState.OPEN, state("Public", "Private"))
    }

    @Test
    fun aBlockRuleForTheAppIsInTheWay() {
        assertEquals(FirewallState.APP_BLOCKED, state("Private", rules = listOf(rule("Block", "Private"))))
        assertEquals("for every profile and protocol", FirewallState.APP_BLOCKED, state("DomainAuthenticated", rules = listOf(rule("Block", protocol = null))))
        assertEquals("UDP only: the address can be typed", FirewallState.OPEN, state("Private", rules = listOf(rule("Block", "Private", "17"))))
        assertEquals(FirewallState.OPEN, state("Private", rules = listOf(rule("Block", "Private", active = "FALSE"))))
        assertEquals("another app's", FirewallState.OPEN, state("Private", rules = listOf(rule("Block", "Private", path = "C:\\other.exe"))))
    }
}
