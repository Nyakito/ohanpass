package com.ohansoftwares.ohanpass.core

import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.bouncycastle.crypto.generators.SCrypt

class OtpTest {
    private fun key(ascii: String) = Base32.encode(ascii.toByteArray())

    /** RFC 6238 Appendix B. Each algorithm has its own seed length. */
    @Test fun totpMatchesRfc6238() {
        val seeds = mapOf(
            Algo.SHA1 to "12345678901234567890",
            Algo.SHA256 to "12345678901234567890123456789012",
            Algo.SHA512 to "1234567890123456789012345678901234567890123456789012345678901234",
        )
        val want = listOf(
            59L to listOf("94287082", "46119246", "90693936"),
            1111111109L to listOf("07081804", "68084774", "25091201"),
            1111111111L to listOf("14050471", "67062674", "99943326"),
            1234567890L to listOf("89005924", "91819424", "93441116"),
            2000000000L to listOf("69279037", "90698825", "38618901"),
            20000000000L to listOf("65353130", "77737706", "47863826"),
        )
        for ((t, codes) in want) Algo.entries.forEachIndexed { n, a ->
            assertEquals(codes[n], Otp(key(seeds.getValue(a)), algorithm = a, digits = 8).code(t * 1000), "$a at $t")
        }
    }

    /** RFC 4226 Appendix D. */
    @Test fun hotpMatchesRfc4226() {
        val want = listOf("755224", "287082", "359152", "969429", "338314", "254676", "287922", "162583", "399871", "520489")
        val o = Otp(key("12345678901234567890"), OtpType.HOTP)
        want.forEachIndexed { c, code -> assertEquals(code, o.copy(counter = c.toLong()).code(0)) }
        assertEquals("287082", o.next(0))
    }

    @Test fun countdownAndNext() {
        val o = Otp(key("12345678901234567890"))
        assertEquals(1000, o.remaining(59_000))
        assertEquals(30_000, o.remaining(60_000))
        assertEquals(o.code(61_000), o.next(59_000))
    }

    @Test fun steamCodesAreFiveLetters() {
        val c = Otp(key("12345678901234567890"), OtpType.STEAM).code(59_000)
        assertEquals(5, c.length)
        assertTrue(c.all { it in "23456789BCDFGHJKMNPQRTVWXY" })
    }

    @Test fun base32RoundTripsAndForgives() {
        val b = ByteArray(37) { (it * 7).toByte() }
        assertEquals(b.toList(), Base32.decode(Base32.encode(b))!!.toList())
        assertEquals("JBSWY3DPEHPK3PXP", Base32.clean("jbsw y3dp-ehpk 3pxp=="))
        assertNull(Base32.clean("not base32!"))
        assertNull(Base32.clean(""))
    }

    @Test fun readsOtpauthLinks() {
        val o = Otp.fromUri("otpauth://totp/ACME%20Co:john.doe@email.com?secret=HXDMVJECJJWSRB3HWIZR4IFUGFTMXBOZ&issuer=ACME%20Co&algorithm=SHA256&digits=8&period=60")!!
        assertEquals("ACME Co", o.issuer)
        assertEquals("john.doe@email.com", o.account)
        assertEquals(Algo.SHA256, o.algorithm)
        assertEquals(8, o.digits)
        assertEquals(60, o.period)
        assertEquals(o, Otp.fromUri(o.uri()), "round trip")

        val h = Otp.fromUri("otpauth://hotp/alice?secret=JBSWY3DPEHPK3PXP&counter=7")!!
        assertEquals(OtpType.HOTP, h.type); assertEquals(7, h.counter); assertEquals("", h.issuer); assertEquals("alice", h.account)
        assertEquals(h, Otp.fromUri(h.uri()))

        val label = Otp.fromUri("otpauth://totp/GitHub:me?secret=JBSWY3DPEHPK3PXP")!!
        assertEquals("GitHub", label.issuer)
        assertEquals("C++ Hub", Otp.fromUri("otpauth://totp/C++%20Hub:me?secret=JBSWY3DPEHPK3PXP")!!.issuer, "a + in the path stays a +")
        assertEquals(OtpType.STEAM, Otp.fromUri("otpauth://totp/Steam:me?secret=JBSWY3DPEHPK3PXP&encoder=steam")!!.type)

        assertNull(Otp.fromUri("otpauth://totp/x?secret=JBSWY3DPEHPK3PXP&digits=12"))
        assertNull(Otp.fromUri("otpauth://totp/x?issuer=nope"))
        assertNull(Otp.fromUri("otpauth://yandex/x?secret=JBSWY3DPEHPK3PXP"))
    }

    @Test fun parsesWhatYouPaste() {
        assertEquals("JBSWY3DPEHPK3PXP", Otp.parse(" jbsw y3dp ehpk 3pxp ", issuer = "Site")!!.secret)
        assertEquals(OtpType.STEAM, Otp.parse("steam://JBSWY3DPEHPK3PXP")!!.type)
        assertNull(Otp.parse("hello world"))
    }

    /** A real transfer link, as Google Authenticator shows it. */
    @Test fun readsGoogleAuthenticatorTransfer() {
        val b = Migration.read("otpauth-migration://offline?data=CjEKCkhlbGxvId6tvu8SGEV4YW1wbGU6YWxpY2VAZ29vZ2xlLmNvbRoHRXhhbXBsZSABKAEwAhABGAEgACjr4JKK%2B%2F%2F%2F%2F%2F8B")!!
        val o = b.codes.single()
        assertEquals("JBSWY3DPEHPK3PXP", o.secret)
        assertEquals("Example", o.issuer)
        assertEquals("alice@google.com", o.account)
        assertEquals(OtpType.TOTP, o.type)
        assertEquals(6, o.digits)
        assertEquals(1, b.size); assertEquals(0, b.index)
        assertNull(Migration.read("otpauth-migration://offline?data=%%%"))
    }

    // ---------- Imports ----------

    @Test fun aegisPlain() {
        val h = Import.read(aegisDb.let { """{"version":1,"header":{"slots":null,"params":null},"db":$it}""" }.toByteArray())
        assertEquals("Aegis", h.source)
        assertEquals(2, h.items.size)
        assertEquals(1, h.skipped, "the mOTP entry")
        val g = h.items.first()
        assertEquals(Kind.CODE, g.kind); assertEquals("GitHub", g.title); assertEquals("me@x.com", g.otp!!.account)
        assertEquals(listOf("Work"), g.tags); assertTrue(g.favourite)
        assertEquals(OtpType.HOTP, h.items[1].otp!!.type); assertEquals(4, h.items[1].otp!!.counter)
    }

    @Test fun aegisWithPassword() {
        val rnd = java.security.SecureRandom()
        fun bytes(n: Int) = ByteArray(n).also(rnd::nextBytes)
        fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
        fun seal(k: ByteArray, nonce: ByteArray, p: ByteArray) =
            Cipher.getInstance("AES/GCM/NoPadding").run { init(Cipher.ENCRYPT_MODE, SecretKeySpec(k, "AES"), GCMParameterSpec(128, nonce)); doFinal(p) }
        val master = bytes(32); val salt = bytes(32); val kn = bytes(12); val dn = bytes(12)
        val slotKey = SCrypt.generate("hunter2".toByteArray(), salt, 1024, 8, 1, 32)
        val wrapped = seal(slotKey, kn, master)
        val db = seal(master, dn, aegisDb.toByteArray())
        val file = """{"version":1,"header":{"slots":[{"type":1,"uuid":"u","key":"${hex(wrapped.copyOf(32))}","key_params":{"nonce":"${hex(kn)}","tag":"${hex(wrapped.copyOfRange(32, 48))}"},"n":1024,"r":8,"p":1,"salt":"${hex(salt)}"}],
            "params":{"nonce":"${hex(dn)}","tag":"${hex(db.copyOfRange(db.size - 16, db.size))}"}},"db":"${Base64.getEncoder().encodeToString(db.copyOf(db.size - 16))}"}""".toByteArray()
        assertFailsWith<NeedsPassword> { Import.read(file) }
        assertFailsWith<WrongKey> { Import.read(file, "wrong") }
        assertEquals(2, Import.read(file, "hunter2").items.size)
    }

    @Test fun twoFasPlainAndSealed() {
        val services = """[{"name":"Dropbox","secret":"JBSWY3DPEHPK3PXP","otp":{"account":"me@x.com","issuer":"Dropbox","digits":6,"period":30,"algorithm":"SHA1","tokenType":"TOTP"}},
            {"name":"Steam","secret":"JBSWY3DPEHPK3PXP","otp":{"account":"gamer","tokenType":"STEAM"}}]"""
        val plain = Import.read("""{"services":$services,"schemaVersion":4}""".toByteArray())
        assertEquals("2FAS", plain.source)
        assertEquals(listOf("Dropbox", "Steam"), plain.items.map { it.title })
        assertEquals(OtpType.STEAM, plain.items[1].otp!!.type)

        val salt = ByteArray(256) { it.toByte() }; val iv = ByteArray(12) { 9 }
        val key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec("pw".toCharArray(), salt, 10_000, 256)).encoded
        val ct = Cipher.getInstance("AES/GCM/NoPadding").run { init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv)); doFinal(services.toByteArray()) }
        val e = Base64.getEncoder()
        val sealed = """{"services":[],"schemaVersion":4,"servicesEncrypted":"${e.encodeToString(ct)}:${e.encodeToString(salt)}:${e.encodeToString(iv)}"}""".toByteArray()
        assertFailsWith<NeedsPassword> { Import.read(sealed) }
        assertFailsWith<WrongKey> { Import.read(sealed, "nope") }
        assertEquals(2, Import.read(sealed, "pw").items.size)
    }

    @Test fun bitwardenJsonCarriesCodesOnLogins() {
        val h = Import.read("""{"encrypted":false,"folders":[{"id":"f1","name":"Work"}],"items":[
            {"type":1,"name":"GitHub","folderId":"f1","favorite":true,"notes":null,"login":{"username":"me","password":"pw1","totp":"JBSWY3DPEHPK3PXP","uris":[{"uri":"https://github.com/login"}]}},
            {"type":1,"name":"Steam","login":{"username":"g","password":"pw2","totp":"steam://JBSWY3DPEHPK3PXP"}},
            {"type":2,"name":"Locker","notes":"14-2-7","secureNote":{"type":0}},
            {"type":3,"name":"Visa","card":{"cardholderName":"Me","number":"4111 1111 1111 1111","expMonth":"8","expYear":"2029","code":"123"}},
            {"type":4,"name":"Me","identity":{}}]}""".toByteArray())
        assertEquals("Bitwarden", h.source)
        assertEquals(5, h.items.size); assertEquals(0, h.skipped); assertEquals(Kind.ADDRESS, h.items[4].kind)
        val gh = h.items[0]
        assertEquals(Kind.LOGIN, gh.kind); assertEquals("GitHub", gh.otp!!.issuer); assertEquals("me", gh.otp!!.account); assertEquals(listOf("Work"), gh.tags)
        assertEquals(OtpType.STEAM, h.items[1].otp!!.type)
        assertEquals(Kind.NOTE, h.items[2].kind)
        assertEquals("08/29", h.items[3].cardExpiry); assertEquals("ME", h.items[3].cardName)
        assertFailsWith<CantImport> { Import.read("""{"encrypted":true,"passwordProtected":true,"data":"2.x"}""".toByteArray()) }
    }

    @Test fun passwordCsvsByColumnName() {
        val chrome = Import.read("name,url,username,password,note\ngithub.com,https://github.com/,me,\"p,w\"\"1\",\"two\nlines\"\n".toByteArray())
        assertEquals("Chrome", chrome.source)
        assertEquals("p,w\"1", chrome.items.single().password)
        assertEquals("two\nlines", chrome.items.single().note)

        val bw = Import.read("﻿folder,favorite,type,name,notes,fields,reprompt,login_uri,login_username,login_password,login_totp\nWork,1,login,GitHub,,PIN: 1234,0,https://github.com,me,pw,otpauth://totp/GitHub:me?secret=JBSWY3DPEHPK3PXP\n,,note,Locker,14-2,,,,,,\n".toByteArray())
        assertEquals("Bitwarden", bw.source)
        assertEquals(listOf(Kind.LOGIN, Kind.NOTE), bw.items.map { it.kind })
        assertNotNull(bw.items[0].otp); assertTrue(bw.items[0].favourite); assertEquals(listOf("Work"), bw.items[0].tags)
        assertEquals(listOf(Extra("PIN", "1234")), bw.items[0].extras)

        val op = Import.read("Title,Url,Username,Password,OTPAuth,Favorite,Archived,Tags,Notes\nDropbox,https://dropbox.com,me,pw,otpauth://totp/Dropbox:me?secret=JBSWY3DPEHPK3PXP,false,false,\"home,files\",\n".toByteArray())
        assertEquals("1Password", op.source); assertEquals(listOf("home", "files"), op.items.single().tags); assertNotNull(op.items.single().otp)

        val proton = Import.read("type,name,url,email,username,password,note,totp,createTime,modifyTime,vault\nlogin,Proton,https://proton.me,me@proton.me,,pw,,JBSWY3DPEHPK3PXP,1,2,Personal\nalias,x,,,,,,,1,2,Personal\n".toByteArray())
        assertEquals("Proton Pass", proton.source)
        assertEquals("me@proton.me", proton.items.single().username); assertEquals(1, proton.skipped)
        assertEquals("Proton", proton.items.single().otp!!.issuer)

        assertFailsWith<CantImport> { Import.read("just some text".toByteArray()) }
    }

    /** The shapes of real exports: 1Password 8 (as pass-import's test data has it) and Proton Pass (as its export code writes it). */
    @Test fun realExportShapes() {
        val op = Import.read(("Title,Url,Username,Password,OTPAuth,Favorite,Archived,Tags,Notes\n" +
            "\"mastodon.social\",\"https://mastodon.social/\",\"me\",\"D<IN,eT\",\"\",\"true\",\"false\",\"\",\"\"\n" +
            "\"old bank\",\"https://bank.example\",\"me\",\"pw\",\"\",\"false\",\"true\",\"\",\"\"\n" +
            "\"empty entry\",\"\",\"\",\"\",\"\",\"false\",\"false\",\"\",\"\"\n" +
            "\"note\",\"\",\"\",\"\",\"\",\"false\",\"false\",\"\",\"A note\non two lines\"\n").toByteArray())
        assertEquals("1Password", op.source)
        assertEquals(listOf(Kind.LOGIN, Kind.LOGIN, Kind.NOTE), op.items.map { it.kind })
        assertTrue(op.items[0].favourite); assertEquals("D<IN,eT", op.items[0].password)
        assertEquals(listOf("Archived"), op.items[1].tags)
        assertEquals("A note\non two lines", op.items[2].note)
        assertEquals(1, op.skipped)

        val proton = Import.read(("type,name,url,autofillUrls,email,username,password,note,totp,createTime,modifyTime,vault\n" +
            "login,GitHub,\"https://github.com, https://gist.github.com\",\"[\"\"https://github.com\"\"]\",me@mail.com,me,pw,,otpauth://totp/GitHub:me?secret=JBSWY3DPEHPK3PXP&issuer=GitHub,1714000000,1714000000,Personal\n" +
            "note,Locker,,,,,,14-2-7,,1714000000,1714000000,Personal\n").toByteArray())
        assertEquals("Proton Pass", proton.source)
        val gh = proton.items[0]
        assertEquals("me", gh.username); assertEquals(listOf("https://github.com", "https://gist.github.com"), gh.urls); assertNotNull(gh.otp)
        assertEquals(Kind.NOTE, proton.items[1].kind); assertEquals("14-2-7", proton.items[1].note)
    }

    @Test fun linkLists() {
        val h = Import.read("otpauth://totp/A:me?secret=JBSWY3DPEHPK3PXP\n\notpauth://totp/B?secret=bad!\n".toByteArray())
        assertEquals(1, h.items.size); assertEquals(1, h.skipped)
    }

    // ---------- Into the vault ----------

    @Test fun bringingInSkipsWhatsThereAndAttachesCodes() {
        val gh = Item("g", Kind.LOGIN, "GitHub", username = "me@x.com", password = "pw", urls = listOf("github.com"))
        val gm = Item("m", Kind.LOGIN, "Gmail", username = "me@x.com", password = "pw", urls = listOf("mail.google.com"))
        val c = Contents(listOf(gh, gm))
        val o1 = Otp("JBSWY3DPEHPK3PXP", issuer = "GitHub", account = "me@x.com")
        val o2 = Otp("GEZDGNBVGY3TQOJQ", issuer = "Google", account = "me@x.com")
        val o3 = Otp("MFRGGZDFMZTWQ2LK", issuer = "Unknown Bank", account = "me")
        val r = Vault.bring(c, listOf(Import.code(o1), Import.code(o2), Import.code(o3), gh.copy(id = "x")), now = 5)
        assertEquals(2, r.attached); assertEquals(1, r.added); assertEquals(1, r.skipped)
        assertEquals(o1, r.contents.items.first { it.id == "g" }.otp)
        assertEquals(o2, r.contents.items.first { it.id == "m" }.otp)
        assertEquals(Kind.CODE, r.contents.items.last().kind)
        val again = Vault.bring(r.contents, listOf(Import.code(o1), Import.code(o3)), now = 6)
        assertEquals(0, again.added + again.attached); assertEquals(2, again.skipped)
    }

    @Test fun matchesNeedTheRightAccount() {
        val c = Contents(listOf(Item("a", Kind.LOGIN, "GitHub", username = "work@x.com"), Item("b", Kind.LOGIN, "GitHub", username = "home@x.com")))
        assertEquals(listOf("b"), Vault.matches(c, Otp("JBSWY3DPEHPK3PXP", issuer = "GitHub", account = "home@x.com")).map { it.id })
        assertEquals(2, Vault.matches(c, Otp("JBSWY3DPEHPK3PXP", issuer = "github.com")).size)
        assertTrue(Vault.matches(c, Otp("JBSWY3DPEHPK3PXP", issuer = "Gitlab")).isEmpty())
    }

    @Test fun hotpMovesOn() {
        val c = Contents(listOf(Import.code(Otp("JBSWY3DPEHPK3PXP", OtpType.HOTP)).copy(id = "h")))
        assertEquals(1, Vault.nextCounter(c, "h", 9).items.single().otp!!.counter)
    }

    /** A vault saved by Phase 1, with no codes anywhere, still opens. */
    @Test fun phaseOneContentsStillRead() {
        val old = """{"items":[{"id":"a","kind":"LOGIN","title":"GitHub","username":"me","password":"pw","urls":["github.com"],"cardName":"","cardNumber":"","cardExpiry":"",
            "cardCode":"","cardPin":"","ssid":"","wifiSecurity":"WPA","hiddenNetwork":false,"note":"","extras":[],"tags":[],"favourite":false,"created":1,"modified":1,"used":0,"trashed":0,"history":[]}],
            "generated":[{"password":"x","at":1}]}"""
        val c = VaultFile.json.decodeFromString(Contents.serializer(), old)
        assertNull(c.items.single().otp)
        val k = ByteArray(32) { 1 }
        val f = VaultFile.create(k, "pw".toByteArray(), "r".toByteArray(), Kdf(memoryKiB = 8192, iterations = 1), c)
        assertEquals(c, VaultFile.decode(f.encode()).read(k))
    }

    private val aegisDb = """{"version":3,"entries":[
        {"type":"totp","uuid":"1","name":"me@x.com","issuer":"GitHub","note":"","favorite":true,"icon":null,"info":{"secret":"JBSWY3DPEHPK3PXP","algo":"SHA1","digits":6,"period":30},"groups":["g1"]},
        {"type":"hotp","uuid":"2","name":"vpn","issuer":"","note":"office","favorite":false,"info":{"secret":"GEZDGNBVGY3TQOJQ","algo":"SHA1","digits":6,"counter":4},"groups":[]},
        {"type":"motp","uuid":"3","name":"x","issuer":"y","info":{"secret":"abc","algo":"MD5","digits":6,"period":10,"pin":"1234"}}],
        "groups":[{"uuid":"g1","name":"Work"}]}"""
    // Proton Authenticator, as proton-pass-common's exporter.rs writes it.
    private val protonPlain = """{"version":1,"entries":[
        {"id":"a1","content":{"uri":"otpauth://totp/GitHub:me%40mail.com?secret=JBSWY3DPEHPK3PXP&issuer=GitHub&algorithm=SHA1&digits=6&period=30","entry_type":"Totp","name":"me@mail.com"},"note":"work"},
        {"id":"a2","content":{"uri":"otpauth://totp/backup?secret=GEZDGNBVGY3TQOJQ&algorithm=SHA256&digits=8&period=30","entry_type":"Totp","name":"Bank"},"note":null},
        {"id":"a3","content":{"uri":"steam://JBSWY3DPEHPK3PXP","entry_type":"Steam","name":"Steam main"}},
        {"id":"a4","content":{"uri":"nonsense","entry_type":"Totp","name":"Broken"}}]}"""

    @Test fun readsProtonAuthenticator() {
        val h = Import.read(protonPlain.toByteArray())
        assertEquals("Proton Authenticator", h.source)
        assertEquals(3, h.items.size); assertEquals(1, h.skipped)
        val gh = h.items[0].otp!!
        assertEquals("GitHub", gh.issuer); assertEquals("me@mail.com", gh.account); assertEquals("work", h.items[0].note)
        val bank = h.items[1].otp!!
        assertEquals("Bank", bank.issuer, "a code with no issuer takes its Proton name"); assertEquals(8, bank.digits); assertEquals(Algo.SHA256, bank.algorithm)
        assertEquals(OtpType.STEAM, h.items[2].otp!!.type); assertEquals("Steam main", h.items[2].otp!!.issuer)
    }

    @Test fun readsProtonAuthenticatorWithAPassword() {
        // Sealed as password_exporter.rs does: Argon2id 19 MiB, 2 passes, 1 lane; AES-256-GCM, nonce first.
        val salt = ByteArray(16) { it.toByte() }
        val nonce = ByteArray(12) { (it + 100).toByte() }
        // The key from a separate Argon2id: `openssl kdf -keylen 32 -kdfopt pass:correct-horse
        // -kdfopt hexsalt:000102030405060708090a0b0c0d0e0f -kdfopt iter:2 -kdfopt memcost:19456 -kdfopt lanes:1 ARGON2ID`
        val key = "60F1262F20BE69111E8F5636727EC2527E6978ADC312D822C6C137510F44FEC7".chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        val sealed = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding").run {
            init(javax.crypto.Cipher.ENCRYPT_MODE, javax.crypto.spec.SecretKeySpec(key, "AES"), javax.crypto.spec.GCMParameterSpec(128, nonce))
            updateAAD("proton.authenticator.export.v1".toByteArray())
            doFinal(protonPlain.toByteArray())
        }
        val b64 = java.util.Base64.getEncoder()
        val file = """{"version":1,"salt":"${b64.encodeToString(salt)}","content":"${b64.encodeToString(nonce + sealed)}"}""".toByteArray()
        assertEquals("Proton Authenticator", assertFailsWith<NeedsPassword> { Import.read(file) }.source)
        assertFailsWith<WrongKey> { Import.read(file, "wrong") }
        assertEquals(3, Import.read(file, "correct-horse").items.size)
    }
}
