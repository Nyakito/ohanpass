package com.ohansoftwares.ohanpass.core

import kotlinx.serialization.Serializable

object Wifi {
    @Serializable
    enum class Security(val label: String, val code: String) { WPA("WPA/WPA2/WPA3", "WPA"), WEP("WEP", "WEP"), OPEN("None", "nopass") }

    /**
     * The text of a Wi-Fi QR code, which any phone camera can join:
     * `WIFI:T:WPA;S:Home;P:secret;;`.
     */
    fun qr(ssid: String, password: String, security: Security, hidden: Boolean): String = buildString {
        append("WIFI:T:").append(security.code).append(';')
        append("S:").append(escape(ssid)).append(';')
        if (security != Security.OPEN) append("P:").append(escape(password)).append(';')
        if (hidden) append("H:true;")
        append(';')
    }

    private fun escape(s: String) = s.replace(Regex("""([\\;,:"])"""), """\\$1""")
}
