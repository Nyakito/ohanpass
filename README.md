# OhanPass

**Your passwords and 2FA codes in one locked vault.** Keep logins, cards, notes and Wi-Fi in a vault only you can open, make strong passwords in a tap, and read your sign-in codes off a dot-matrix dial. A login carries its own 2FA code, so OhanPass fills the password and then the code. The vault lives on your phone, sealed with AES-256.

<p align="center">
  <img src="docs/screenshots/codes.png" width="23%" alt="The Codes tab: each code on a dot-matrix dial" />
  <img src="docs/screenshots/codes-red.png" width="23%" alt="The last five seconds: the dials and codes turn red, and the next code shows" />
  <img src="docs/screenshots/item.png" width="23%" alt="A login carrying its own 2FA code" />
  <img src="docs/screenshots/newcode.png" width="23%" alt="A new code, offered to the login it belongs to" />
</p>
<p align="center">
  <img src="docs/screenshots/lock.png" width="23%" alt="The dot-matrix keyhole on the lock screen" />
  <img src="docs/screenshots/list.png" width="23%" alt="The vault, with recently used items" />
  <img src="docs/screenshots/import.png" width="23%" alt="Importing from other apps" />
  <img src="docs/screenshots/generator.png" width="23%" alt="The generator" />
</p>
<p align="center">
  <img src="docs/screenshots/kit.png" width="23%" alt="The Emergency Kit's 12 words" />
  <img src="docs/screenshots/card.png" width="23%" alt="A card, every field hidden until you hold it" />
  <img src="docs/screenshots/wifi.png" width="23%" alt="A Wi-Fi network as a QR code" />
  <img src="docs/screenshots/edit.png" width="23%" alt="Editing a login" />
</p>

<sub>Screenshots use a made-up vault. The real app blocks screenshots on every screen.</sub>

**Status: Phases 1 (the vault), 2 (the codes) and 3 (fill everywhere) are built.**

## The idea

Most password managers feel like spreadsheets, and most authenticators feel like a wall of numbers. OhanPass is meant to feel like a safe: black, quiet, and exact. It follows the Ohan UI kit (black, white, dots and one red), with more motion and care than the other apps.

- **One vault, three tabs.** **Vault**, **Codes** and the **Generator** sit side by side on a pill tab bar. The vault's search finds codes too.
- **A login carries its code.** Add a site's 2FA code to its login, and autofill fills the password, then the code. You only add a code once, and you never have to switch apps.
- **Codes as a dot-matrix dial.** Each code is big Doto digits, grouped `482 913`. A ring of dots around the site's monogram empties as the 30 seconds run out. In the last 5 seconds the dots turn **red**, which in the kit means "act now". When the code is copied, the next one shows underneath.
- **A keyhole on the lock screen.** The unlock screen is a dot-matrix keyhole. The fingerprint prompt rises out of it, and the dots open outwards when the vault unlocks.
- **Monograms, not site icons.** Each site gets a dot-matrix monogram tile, like the faces in OhanContacts. Every tile is the same shape and colour, so the list stays calm, and no site learns what's in your vault.
- **The generator is something to play with.** Drag a slider and the password redraws one dot-matrix character at a time, with a strength bar made of dots. Choose **Random** (`v7#Qe…`) or **Words** (`orbit-candle-mosaic-7`).
- **Polish beyond the kit.**
  - Spring physics on every press.
  - Shared-element moves from list to item.
  - Predictive back and edge-to-edge screens.
  - Fixed-width digits, so numbers don't jiggle.
  - A haptic tick when something copies.
  - **Hold to reveal** a password, which hides again when you let go.

Inspired by the best: 1Password's login-plus-code, Apple Passwords' calm list, Proton Pass's privacy, and Aegis and 2FAS's honest, open vaults. OhanPass's own look is Nothing's, through the Ohan kit.

## How it's kept safe

- **Master password.** It never leaves the phone and is never stored. Argon2id (64 MiB, tuned on each phone, about half a second on the test phone) turns it into a key, and that key unlocks the vault key. Setup won't take one weaker than "Fair", and the strength meter knows the 10,000 most common passwords.
- **Vault.** The vault is one file, encrypted with AES-256-GCM. The format is versioned and written down in `docs/vault-format.md`, so anyone can check it. `:core` has test vectors for it.
- **Fingerprint unlock.** BiometricPrompt uses a key that lives in the Android Keystore (in StrongBox when the phone has one). That key needs your fingerprint for every use, and stops working if someone adds a new fingerprint. When that happens, the master password brings fingerprint unlock back.
- **Emergency Kit.** During setup, OhanPass makes 12 random recovery words (155 bits), shown once and saved as a PDF if you like, to print or keep offline. They open the vault if you forget the master password. Without the master password or the kit, nobody can open the vault, including us.
- **On screen.** Every screen is secure: no screenshots, and the vault is blank in recent apps. The app locks after a time you choose, and when the screen turns off.
- **Clipboard.** Copied passwords and codes are marked sensitive, so the keyboard doesn't show them. They're cleared after 30 seconds (you can change that), and at once when the vault locks.
- **Backups.** Android's cloud backup and phone-to-phone transfer are off for the vault. You back up by saving the sealed `.ohanpass` file, which opens with the same master password or Emergency Kit. It goes wherever your file picker (or Opick) puts it, or to Downloads on phones without one.
- **Sync.** Phones sync through one sealed `.ohanpass` file in a folder you choose. Only that file is written there, sealed like a backup, and OhanPass reads nothing else in the folder. The app that moves the folder between phones (Syncthing, Nextcloud, Google Drive) sees only the sealed file. A file that doesn't open as your vault is never written over. The master password and Emergency Kit sit outside the sealed part, so the sealed part vouches for them: a phone takes another's master password only when it's newer and the sealed part names exactly it, so an old or swapped file can't bring back an old password. Changing the master password doesn't change the vault key, so someone who has both an old copy of the file and the old password could still open later copies. If you think the old password got out, stop syncing, make a new vault, and move your items into it.
- **2FA codes.** Their setup keys are sealed in the same vault as the passwords, never anywhere else. **Codes need their own unlock** (Settings) adds a fingerprint or master-password check before codes show, even with the vault open. It's an extra check, not a second lock on the file.
- **Imports.** Export files and transfer codes are read on the phone. Exports with a password (Aegis, 2FAS) are opened with it there, and the password isn't kept.
- **Autofill.** While the vault is locked, autofill only offers "Unlock OhanPass": it can't see what's inside. Logins are offered to a website only when the request comes from a browser on Google's list of trusted browsers and the installed app's signing certificate matches that list. An app that just claims a site gets nothing. An app is offered only the logins you've picked for it once; look-alike names never match. The list ships inside the app, so nothing is looked up online.
- **Passkeys.** Each passkey is a P-256 key made on the phone and sealed in the vault with your passwords; sites only get the public half. OhanPass makes or uses one only after you've shown it's you in the last 30 seconds: an unlock, a fingerprint, or the master password. A browser's page must belong to the site it asks for. Apps aren't checked against the site's own list of apps (that would need the internet). Instead, what an app gets signed always names that app, so the site can see which app signed in.

## How to use it

- **First run:** choose a master password, type it again, and keep the 12 Emergency Kit words somewhere safe (**Save as PDF** prints well). Then turn on fingerprint unlock if you like.
- **Add** with the **+** at the top: a login, card, note or Wi-Fi network. Logins with only a website get the site's name.
- **Copy** a password with the button at the end of its row, or **hold the row**. On an item's page, every field has its own copy button; **hold** a hidden field to see it while your finger is down, or tap the eye.
- **Chips** under the search narrow the list to favourites, one kind, or a tag.
- **Generator** (the bottom tab) makes random characters or words. **Copy** keeps it in "Made recently", in case you copied one and didn't save it. In the editor, the dice button fills the password field with the same recipe.
- **Codes** (the middle tab) shows every 2FA code on its dial. **Tap** a code or **swipe it right** to copy it; **hold** it to open its page. In the last 10 seconds the next code shows under it, and in the last 5 the dial turns red. Counter (HOTP) codes have a button for the next one.
- **Add a code** with the **+** on Codes: scan the site's QR code, pick a screenshot with the code in it, paste an `otpauth://` link, or type the setup key. If the code's site matches a login, OhanPass offers to put the code on that login; otherwise it keeps it on its own. Tapping an `otpauth://` link in another app opens it here too.
- **A login's code** can also be added in its editor, under **2FA code**: scan, paste or type the key there. The login's page then shows its live code. **Show setup QR code** on its page moves the code to another app or phone.
- **Import** (Settings, or Codes when it's empty) reads export files from Aegis, 2FAS, Bitwarden, Chrome, 1Password, Proton Pass and any password CSV, and Google Authenticator's transfer QR codes. You see what will come in first: what's already in the vault is left out, and codes go onto their logins when exactly one login matches. After it's in, OhanPass offers to delete the export file, since it held everything unsealed.
- **Lock** at the top locks at once. Settings sets how soon it locks after you leave, and whether turning the screen off locks it.
- **Forgot the master password?** On the lock screen, tap **Forgot it?** and type the 12 kit words; then choose a new one.
- **Back up** from Settings. On a new phone, choose **Restore a backup** on the first screen: the backup becomes your vault, with its own master password. On a phone that already has a vault, restoring adds what's missing and keeps the newest copy of each item.
- **Sync** (Settings › **Sync with a folder**): pick a folder that a sync app keeps the same on your phones, such as Syncthing, Nextcloud or Google Drive. OhanPass keeps `OhanPass.ohanpass` there, sealed. It syncs when the vault opens, when you come back to the app, and a moment after each change. On the second phone, pick the same folder. If that phone has its own vault, OhanPass offers to **join** the one in the folder: its items go in too, and from then on it opens with that vault's master password and kit (turn fingerprint unlock on again after). Edits on both phones meet: the newest edit of each item wins, and nothing is lost. Deleting for good, the trash, favourites, passkeys and counter codes all travel. When Syncthing keeps a conflict copy of the file, OhanPass merges it in and removes it. On a phone without Android's file picker, Opick 0.1.3 or newer picks the folder.
- **Wi-Fi:** on a network's page, **Share as QR code** shows a code any phone camera can join.
- **Autofill:** tap **Set as autofill** at the top of Settings and pick OhanPass. In a sign-in form, your logins show above the keyboard (or under the field). **Search OhanPass** picks any login, and OhanPass offers it in that app or site from then on. In a code field, the login's 2FA code is offered too. After you sign in with a new password, Android asks whether to save it to OhanPass. In Chrome, also turn on **Settings › Autofill services › Autofill using another service**.
- **Passkeys** (Android 14 and newer): when a site offers to make a passkey, choose OhanPass. It goes on your login for that site, or on a new one. Signing in on that site then takes a check that it's you (your fingerprint if fingerprint unlock is on, otherwise the master password) instead of typing a password. Right after you unlock OhanPass, the unlock counts as that check.
- **Password health** (Settings) scores your logins and lists the weak, reused and old passwords, and the logins for sites that offer 2FA when you haven't added a code. It's all worked out on the phone.
- **Shortcuts:** hold the app icon for **Codes** or **Generator**, or add the **Codes** tile to Quick Settings.
- **App name** (Settings) puts OhanPass, Passwords, Vault or Keys under the icon. It changes when you leave the app.

## Roadmap

Each phase ships as its own release, and each item is ticked off as it lands.

### Phase 1: the vault

- [x] Setup: make a master password, see how strong it is, and save the Emergency Kit.
- [x] Unlock with fingerprint, falling back to the master password. Auto-lock after a time you choose, and when the screen turns off.
- [x] Logins, cards, secure notes and Wi-Fi, each added and edited on its own page. Every item can hold extra fields and tags.
- [x] Search across names, usernames, websites, tags and notes.
- [x] Copy with one tap, cleared after 30 seconds. Hold to reveal a password.
- [x] Generator, with random passwords and word passphrases (EFF wordlist), plus a history of the last 20 passwords made.
- [x] Favourites, recently used, and a trash that empties after 30 days.
- [x] Encrypted backup to one `.ohanpass` file, and restore from one.
- [x] Share Wi-Fi as a QR code.

### Phase 2: the codes

- [x] TOTP (6 to 8 digits; 30 or 60 s; SHA-1, SHA-256 or SHA-512), HOTP and Steam Guard codes.
- [x] Add a code by scanning its QR code with the camera (CameraX and ZXing, as in OhanCam), from a screenshot, from an `otpauth://` link, or by typing the key.
- [x] Attach a code to a login, or keep it on its own.
- [x] The dial: the countdown ring turns red in the last 5 seconds, and the next code shows under it.
- [x] Import from Google Authenticator (its transfer QR codes), Aegis and 2FAS (with or without a password) and Bitwarden, from their export files.
- [x] Import passwords from Chrome, Bitwarden, 1Password and Proton Pass CSV files.
- [x] Swipe a code right to copy it.
- [x] Optional "Codes need their own unlock".

### Phase 3: fill everywhere

- [x] Android autofill in apps and browsers, with suggestions inline in the keyboard. It offers to save new logins and fills the 2FA code after the password. Settings shows a "Set as autofill" card when OhanPass isn't the autofill service.
- [x] Passkeys, on Android 14 and newer: OhanPass makes them and signs in with them.
- [x] Password health, worked out on the phone: weak, reused, old, and logins without a 2FA code.
- [x] A Quick Settings tile and icon shortcuts that open straight to Codes or the Generator.
- [x] Settings page modelled on the N files app, like the other Ohan apps, with renaming by preset names (OhanPass, Passwords, Vault, Keys).
- [x] Faster start-up from a baseline profile.

### Phase 4: sync and proof

- [x] Sync between phones through one sealed `.ohanpass` file in a folder you choose (Google Drive, Syncthing, Nextcloud and the like), picked with Android's file picker or Opick. OhanPass itself still never goes online.
- [x] Merging that never loses anything: deletions, trash, favourites, passkeys and 2FA counters all carry over, and the newest edit wins.
- [x] A master password change on one phone reaches the others, and an old copy of the file can't bring back an old password.
- [x] A strong password suggested in every password field, first on sign-up and change-password forms. Using it saves it at once: a new login for the site, or the new password on your login there (the old one stays in its history).
- [ ] Passkeys come in with Bitwarden exports.
- [x] A sign-in being saved survives Android closing OhanPass in the background.
- [ ] The 1Password and Proton Pass imports checked against their published export formats.
- [ ] Browser saving, the Quick Settings tile and fingerprint checks proven on a phone.

## Install

You need an Android phone running **Android 10 or newer**.

1. On your phone, tap **[Download OhanPass.apk](https://github.com/Nyakito/ohanpass/releases/latest/download/OhanPass.apk)**. It's always the newest version.
2. Open it, allow installs from your browser or file manager when Android asks, and tap **Install**.
3. Open OhanPass and tap **Make a vault**, or **Restore a backup** if you have one.

## Build

You need JDK 17 or newer and the Android SDK with platform 37.1.

```bash
./gradlew :core:test            # the encryption, vault file, codes, imports, generator, strength meter, search and card tests
./gradlew :app:installDebug     # to a phone connected by USB
./gradlew :app:assembleRelease  # app/build/outputs/apk/release/app-release.apk
```

- `:core` is plain Kotlin with tests, and holds the parts that must be right: the vault format and its encryption (Argon2id is checked against the RFC 9106 test vector), 2FA codes (TOTP and HOTP are checked against the RFC 6238 and RFC 4226 test vectors), `otpauth://` links, Google Authenticator's transfer format, the importers, the generator, the strength meter, search, cards, Wi-Fi codes and the Emergency Kit words. The format is written down in [docs/vault-format.md](docs/vault-format.md).
- `:app` is Jetpack Compose on the Ohan UI kit (`ui/Kit.kt`, from OhanCam and OhanContacts), with OhanPass's own parts in `ui/Parts.kt`. `Bio.kt` holds fingerprint unlock, and `Model.kt` holds the vault while it's open.
- **Minimum Android:** Android 10 (API 29), as in the family. Passkeys (Phase 3) need Android 14, and are left out on older phones.
- Releases attach `OhanPass-<version>.apk` with its SHA-256, plus an unversioned `OhanPass.apk` for the permanent download link.

Every screen is secure, so it can't be screenshotted. For screenshots, a debug build can open a made-up vault, which is the only one that can be captured:

```bash
adb shell am start -n com.ohansoftwares.ohanpass/.MainActivity --ez demo true                     # the open vault
adb shell am start -n com.ohansoftwares.ohanpass/.MainActivity --ez demo true --ez locked true     # the lock screen (password: demo)
adb shell am start -n com.ohansoftwares.ohanpass/.MainActivity --ez demo true --ez setup true      # first run
adb shell am start -n com.ohansoftwares.ohanpass/.MainActivity --ez demo true --es page item       # also: card, wifi, edit, generator, codes, code, import, settings, trash
```

## Privacy

The vault is sealed on your phone. OhanPass doesn't go online at all, and has no servers: imports read files and QR codes on the phone. It keeps the internet permission for importing from other apps, and will only connect when you ask for that. The camera is used only while the scanner is open, and its frames are never kept. It never sends your vault, your master password or which sites you use. Nothing leaves the app unless you save a backup or an Emergency Kit file, or turn on sync, which writes the sealed vault file to the folder you picked. What a sync app does with that folder is up to that app. Android's cloud backup is turned off for it.

## License

[GNU General Public License v3.0](LICENSE), like the other Ohan apps.

It uses the [EFF large wordlist](https://www.eff.org/dice) (CC BY 3.0), the 10,000 most common passwords from [SecLists](https://github.com/danielmiessler/SecLists) (MIT), [Bouncy Castle](https://www.bouncycastle.org) for Argon2id (MIT) and [ZXing](https://github.com/zxing/zxing) for QR codes (Apache 2.0).
