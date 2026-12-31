# OhanPass

**Your passwords and 2FA codes in one locked vault.** Logins, cards, notes, Wi-Fi and sign-in codes, sealed on your phone with AES-256. A login carries its own 2FA code, so OhanPass fills the password and then the code.

<p align="center">
  <a href="https://github.com/Nyakito/ohanpass/releases/latest/download/OhanPass.apk"><b>Download OhanPass (APK)</b></a> · <a href="https://github.com/Nyakito/ohanpass/releases/latest">What's new</a> · Android 10 or newer
</p>

<p align="center">
  <img src="docs/screenshots/codes.png" width="23%" alt="The Codes tab: each code on a dot-matrix dial" />
  <img src="docs/screenshots/item.png" width="23%" alt="A login carrying its own 2FA code" />
  <img src="docs/screenshots/list.png" width="23%" alt="The vault, with recently used items" />
  <img src="docs/screenshots/generator.png" width="23%" alt="The generator" />
</p>

<sub>Screenshots use a made-up vault. The real app blocks screenshots on every screen.</sub>

## What it does

- **Vault:** logins (with their app's or site's icon), cards, addresses, notes and Wi-Fi, with search, tags, favourites and a 30-day trash.
- **2FA codes:** TOTP, HOTP and Steam codes on a dot-matrix dial that turns red in the last 5 seconds. Add one by QR code, screenshot, link or key.
- **Fills everywhere:** autofill in apps and browsers, and a strong password suggested on sign-up forms, saved as you use it. Cards and addresses on checkout forms. Passkeys on Android 14 and newer.
- **Sync between phones** through one sealed file in a folder that Syncthing, Nextcloud or Google Drive keeps in step. Sync itself never goes online: the folder app moves the file.
- **Brings your data over** from Google Authenticator, Aegis, 2FAS, Proton Authenticator, Bitwarden (with passkeys, cards and identities), Chrome, 1Password and Proton Pass.
- **Share one item** with someone, as a QR code or a file, sealed with five words you tell them another way. The rest of the vault stays on your phone, and the share stops opening after a day or a week.
- **Generator, password health, backups** to one sealed `.ohanpass` file (saved, or emailed to yourself), a Quick Settings tile, and a 12-word Emergency Kit in case you forget the master password.

## How it's kept safe

- Your master password is never stored. Argon2id turns it into the key that opens the vault, and the vault is one AES-256-GCM file whose format is [written down](docs/vault-format.md).
- Fingerprint unlock uses a key in the phone's secure chip. Screens can't be screenshotted, and copied passwords clear themselves.
- Autofill offers a website's logins only to trusted browsers, and an app's only to that app. A card fills only after your fingerprint or master password.
- No servers, no ads, no tracking. Nothing leaves the phone unless you save or email a backup, share an item or turn on sync, and then only sealed. Site icons are off until you turn them on, and then each site is asked only for its own icon.

The details are in [docs/security.md](docs/security.md).

## Roadmap

- [x] **Phase 1: the vault.** Setup, fingerprint unlock, items, search, generator, trash, backups.
- [x] **Phase 2: the codes.** 2FA codes, the dial, scanning, imports from other apps.
- [x] **Phase 3: fill everywhere.** Autofill, passkeys, password health, tile and shortcuts.
- [x] **Phase 4: sync and proof.** Sync between phones, merging that never loses anything, suggested passwords saved as you use them, Bitwarden passkeys, a new icon, and the fingerprint and tile checked on a phone.
- [ ] Saving a sign-in from a browser, proven on a phone (built; the test phone's browser never reports a sent form).
- [x] **Phase 5: checkout.** Addresses, with cards and addresses filled on checkout forms (checked on a phone, with and without the page's hints), emailing a backup, and an eye to see the master password as you type it.
- [x] **Phase 6: icons and usernames.** App and site icons on logins, usernames saved with passwords (sign-ins in two steps too), "Suggest a strong password" after you type your email, and Proton Authenticator imports.
- [x] **Phase 7: sharing.** One login, card, note, Wi-Fi or code shared with someone as a QR code or a file, sealed with five words, without the rest of the vault and without going online.

## Build

You need JDK 17 or newer and the Android SDK with platform 37.1.

```bash
./gradlew :core:test            # the vault format, crypto, codes, imports, sync and more
./gradlew :app:assembleRelease  # app/build/outputs/apk/release/app-release.apk
```

`:core` is plain Kotlin with tests (Argon2id, TOTP and HOTP checked against their RFC test vectors). `:app` is Jetpack Compose on the Ohan UI kit. A debug build opened with `--ez demo true` shows a made-up vault for screenshots.

## License

[GNU General Public License v3.0](LICENSE), like the other Ohan apps. It uses the [EFF large wordlist](https://www.eff.org/dice) (CC BY 3.0), [SecLists](https://github.com/danielmiessler/SecLists)' common passwords (MIT), [Bouncy Castle](https://www.bouncycastle.org) (MIT) and [ZXing](https://github.com/zxing/zxing) (Apache 2.0).
