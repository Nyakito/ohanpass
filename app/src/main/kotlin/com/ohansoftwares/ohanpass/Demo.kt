package com.ohansoftwares.ohanpass

import android.content.Intent
import com.ohansoftwares.ohanpass.core.Contents
import com.ohansoftwares.ohanpass.core.Extra
import com.ohansoftwares.ohanpass.core.Generated
import com.ohansoftwares.ohanpass.core.Item
import com.ohansoftwares.ohanpass.core.Kind
import com.ohansoftwares.ohanpass.core.OldPassword
import com.ohansoftwares.ohanpass.core.Otp
import com.ohansoftwares.ohanpass.core.OtpType
import com.ohansoftwares.ohanpass.core.Wifi

/**
 * Made-up items for screenshots (debug builds, `--ez demo true`). Add `--ez locked true` for
 * the lock screen (password "demo"), or `--ez setup true` for the first-run screens.
 */
object Demo {
    fun start(m: Model, i: Intent) {
        if (i.getBooleanExtra("setup", false)) return
        m.loadDemo(contents(), "demo", locked = i.getBooleanExtra("locked", false))
        i.getStringExtra("page")?.let { p ->
            when (p) {
                "item" -> m.openId = "d2"
                "card" -> m.openId = "d6"
                "wifi" -> m.openId = "d8"
                "address" -> m.openId = "dhome"
                "generator" -> m.tab = Tab.GENERATOR
                "codes" -> m.tab = Tab.CODES
                "code" -> m.openId = "c1"
                "import" -> m.page = "import"
                "edit" -> m.editing = m.contents.items.first { it.id == "d2" }
                else -> m.page = p
            }
        }
    }

    private const val DAY = 86_400_000L

    fun contents(): Contents {
        val now = System.currentTimeMillis()
        fun login(id: String, title: String, user: String, pw: String, url: String, used: Int = 0, fav: Boolean = false, tags: List<String> = emptyList(), age: Int = 90) =
            Item(id, Kind.LOGIN, title, username = user, password = pw, urls = listOf(url), favourite = fav, tags = tags,
                created = now - age * DAY, modified = now - age * DAY / 2, used = if (used > 0) now - used * 3_600_000L else 0)
        fun code(id: String, o: Otp) = Item(id, Kind.CODE, o.issuer, otp = o, created = now - 60 * DAY, modified = now - 60 * DAY)
        return Contents(
            items = listOf(
                login("d1", "Amazon", "amani.otieno@mail.com", "Ridge-Velvet-4-Orchid", "amazon.com", used = 30),
                login("d2", "GitHub", "amani-o", "v7#Qe9!mTz2@Lp4wXc8s", "github.com", used = 2, fav = true, tags = listOf("Work")).copy(
                    history = listOf(OldPassword("amani2019", now - 40 * DAY)),
                    note = "Recovery codes are in the safe.",
                    otp = Otp("JBSWY3DPEHPK3PXPKRUGS4ZAMFZAOYLT", issuer = "GitHub", account = "amani-o"),
                ),
                login("d3", "Gmail", "amani.otieno@mail.com", "Juniper-Static-Harbor-61", "mail.google.com", used = 5, fav = true)
                    .copy(otp = Otp("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ", issuer = "Google", account = "amani.otieno@mail.com", period = 30)),
                login("d4", "KRA iTax", "A012345678Z", "Kenya2024", "itax.kra.go.ke", tags = listOf("Money")),
                login("d5", "Netflix", "amani.otieno@mail.com", "q4!Tr8&wLm2", "netflix.com", used = 48, tags = listOf("Home")),
                Item("dhome", Kind.ADDRESS, "Home", address = com.ohansoftwares.ohanpass.core.Address(name = "Amani Otieno", street = "12 Kenyatta Avenue\nFlat 4", city = "Nairobi", postcode = "00100", country = "Kenya", phone = "+254 700 000000", email = "amani@example.com"), created = 1, modified = 1),
                Item("d6", Kind.CARD, "Equity Visa", cardName = "AMANI OTIENO", cardNumber = "4111111111111111", cardExpiry = "08/29", cardCode = "123",
                    cardPin = "4471", favourite = true, tags = listOf("Money"), created = now - 200 * DAY, modified = now - 200 * DAY, used = now - 26 * 3_600_000L),
                Item("d7", Kind.NOTE, "Locker code", note = "Gym locker 14\nCode 2-7-1-9\nSpare key with Wanjiru", created = now - 10 * DAY, modified = now - 10 * DAY),
                Item("d8", Kind.WIFI, "Home Wi-Fi", ssid = "Otieno-5G", password = "mango-sunrise-42", wifiSecurity = Wifi.Security.WPA,
                    tags = listOf("Home"), created = now - 300 * DAY, modified = now - 300 * DAY),
                login("d9", "Safaricom", "0712 345 678", "Lantern-Brisk-9-Copper", "safaricom.co.ke"),
                login("d10", "Spotify", "amani-o", "Meadow-Pixel-Tundra-3", "spotify.com", tags = listOf("Home")),
                login("d11", "Work VPN", "aotieno", "Hx3\$kP9wQz!7Rm", "vpn.ohan.example", tags = listOf("Work")).copy(extras = listOf(Extra("Server", "vpn.ohan.example"), Extra("PIN", "8812", secret = true))),
                login("d12", "M-Pesa", "0712 345 678", "1234", "mpesa.example", tags = listOf("Money")),
                login("d5b", "Binance", "amani.otieno@mail.com", "Cobalt-Fern-88-Ripple", "binance.com", tags = listOf("Money"))
                    .copy(otp = Otp("MFRGGZDFMZTWQ2LKNNWG23TPOBYXEZLT", issuer = "Binance", account = "amani.otieno@mail.com")),
                code("c1", Otp("ONSWG4TFORXXK4TTMVRXEZLUONSWG4TF", issuer = "Proton", account = "amani@proton.me")),
                code("c2", Otp("KRUGKIDROVUWG2ZAMJZG653OEBTG66BA", OtpType.STEAM, issuer = "Steam", account = "amani_o")),
                code("c3", Otp("NBSWY3DPO5XXE3DEEBTXE2LOMQQGC4TF", issuer = "Dropbox", account = "amani.otieno@mail.com")),
                code("c4", Otp("GAYTEMZUGU3DOOBZGAYTEMZUGU3DOOBZ", OtpType.HOTP, counter = 12, issuer = "Office VPN", account = "aotieno")),
            ),
            generated = listOf(Generated("Ridge-Velvet-4-Orchid", now - 2 * DAY), Generated("q4!Tr8&wLm2", now - 9 * DAY)),
        )
    }
}
