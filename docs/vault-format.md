# The vault format

An OhanPass vault is one JSON file. It's the same file on the phone (in the app's private storage) and in a backup (`.ohanpass`). Nothing in it is readable without the master password or the Emergency Kit words.

```json
{
  "format": "ohanpass",
  "version": 2,
  "slots": [
    { "kind": "password", "kdf": { … }, "key": { "nonce": "…", "data": "…" } },
    { "kind": "recovery", "kdf": { … }, "key": { "nonce": "…", "data": "…" } }
  ],
  "contents": { "nonce": "…", "data": "…" }
}
```

All binary values are standard Base64.

## Keys

- The **vault key** is 32 random bytes from the system's secure random source. It seals the contents.
- Each **slot** seals the same vault key under a key made from one secret:
  - `password`: the master password, as UTF-8.
  - `recovery`: the 12 Emergency Kit words, in lowercase, joined by single spaces, as UTF-8.

Changing the master password rewrites only its slot. Making a new Emergency Kit rewrites only the recovery slot. The vault key, and so the contents, stay the same.

## Making a key from a secret

```json
"kdf": { "name": "argon2id", "memoryKiB": 65536, "iterations": 3, "parallelism": 1, "salt": "…16 bytes…" }
```

Argon2id (RFC 9106, version 0x13) with these settings gives a 32-byte key. The settings are stored with each slot so a vault opens on any device:

- **Master password:** 64 MiB of memory. Iterations are tuned on the phone that makes the vault so the key takes about 0.7 s, and are never fewer than 2.
- **Recovery words:** 19 MiB and 2 iterations. The 12 words are picked at random from the EFF's 7,776-word list, so they carry 155 bits and need no stretching.

The implementation is Bouncy Castle's, checked against the RFC 9106 test vector in `core/src/test`.

## Sealing

AES-256-GCM, with a fresh random 12-byte nonce every time and a 128-bit tag. `data` is the ciphertext with the tag at its end. The additional authenticated data ties each sealed value to its place:

| Sealed value | Key | Additional data |
| --- | --- | --- |
| A slot's `key` (the vault key) | the slot's derived key | `ohanpass/1/slot/<kind>` |
| `contents` | the vault key | `ohanpass/1/contents` |

So a slot can't be moved into the contents' place, and the other way round.

## Contents

Once opened, `contents` is JSON:

```json
{
  "items": [
    {
      "id": "24 hex characters", "kind": "LOGIN | CARD | NOTE | WIFI | CODE | ADDRESS", "title": "GitHub",
      "username": "", "password": "", "urls": [],
      "cardName": "", "cardNumber": "", "cardExpiry": "", "cardCode": "", "cardPin": "",
      "ssid": "", "wifiSecurity": "WPA | WEP | OPEN", "hiddenNetwork": false,
      "note": "", "extras": [{ "name": "", "value": "", "secret": false }], "tags": [],
      "favourite": false, "created": 0, "modified": 0, "used": 0, "trashed": 0,
      "history": [{ "password": "", "until": 0 }],
      "otp": {
        "secret": "Base32, upper case, no padding", "type": "TOTP | HOTP | STEAM", "algorithm": "SHA1 | SHA256 | SHA512",
        "digits": 6, "period": 30, "counter": 0, "issuer": "GitHub", "account": "you@mail.com"
      },
      "passkeys": [{
        "id": "credential ID, base64url", "rpId": "github.com", "rpName": "GitHub",
        "userId": "the site's user handle, base64url", "userName": "you@mail.com", "displayName": "You",
        "key": "PKCS#8 P-256 private key, base64url", "created": 0, "used": 0, "counter": 0
      }],
      "address": {
        "name": "", "company": "", "street": "one line per street line", "city": "", "region": "state, county or province",
        "postcode": "", "country": "", "phone": "", "email": ""
      }
    }
  ],
  "generated": [{ "password": "", "at": 0 }],
  "deleted": { "item ID, or key:credential ID": 0 },
  "vouch": { "generation": 1, "slots": "SHA-256 of the slots, hex" }
}
```

`otp` is a 2FA code's setup, and is left out when there's none. A login carries its site's code in it; a `CODE` item is a code kept on its own. Codes are made as RFC 6238 (TOTP) and RFC 4226 (HOTP) say; Steam codes are TOTP with SHA-1 every 30 s, written as five characters from `23456789BCDFGHJKMNPQRTVWXY`.

`passkeys` are a login's WebAuthn passkeys, and the field is left out when there are none. Each is an ES256 (P-256) key pair. Only the private key is kept; the public key is worked out from it. Sign-ins send a signature count of 0, as synced passkeys do, with the backup-eligible and backed-up flags set. A passkey brought in from another app with a `counter` above 0 keeps counting: each sign-in sends the larger of `counter` + 1 and the time in seconds, and stores it, because a site that has seen a count may refuse a lower one. Merging keeps the higher `counter`.

`address` belongs to an `ADDRESS` item, and is left out on other kinds.

Times are milliseconds since 1970 (UTC). `trashed` is 0 unless the item is in the trash; items there longer than 30 days are removed when the vault opens.

## Merging

Restoring a backup and syncing both merge two copies of the contents:

- For an item in both, the one with the later `modified` wins. A change made on a phone is stamped no earlier than one millisecond after the item's last change there, so a phone whose clock runs ahead can't keep winning.
- What only adds is kept from both: passkeys (joined by `id`, with the later `used`), the item's `used`, and a counter code's `counter` (the higher one, so a code never comes round again).
- `deleted` notes what was removed for good: an item's ID, or `key:` and a passkey's ID for a passkey taken off a login. Each note is kept 90 days. An item stays deleted unless it was changed after the note. A passkey that's noted stays off. Restoring a backup is the exception: what the backup holds comes back, and its notes are dropped.
- Trashing, restoring and favouriting change `modified`, so they travel too.

## Sync

The sync file is a vault file like any other, named `OhanPass.ohanpass`, in a folder the user picks. A phone reads it, merges it into its own contents, and writes it back only when it lacks something the phone has. A file that doesn't open with the phone's vault key is never written over: the phone offers to join that vault instead.

The slots are outside the sealed contents, so `vouch` in the contents names them: a generation, raised by one with each new master password or Emergency Kit, and the SHA-256 of the slots' JSON. A phone takes the sync file's slots only when its contents vouch for exactly those slots with a higher generation than its own. When two phones changed the master password while apart, both are at the same generation; both then keep the slots whose digest sorts last, so they agree. Rolling back the file, or putting old slots onto new contents, changes nothing.

## Versions

A reader refuses a file whose `version` is newer than it knows. Within a version, readers ignore fields they don't know, so later releases can add fields without breaking older backups. A new `kind` needs a new version, because a reader can't skip a kind it doesn't know. Writers always write the newest version.

- **2** (OhanPass 0.5): adds `ADDRESS` items. OhanPass 0.4 and older refuse it, saying the file is from a newer OhanPass, so update every phone before syncing or restoring.
- **1** (OhanPass 0.1 to 0.4).

Older notes on version 1: OhanPass 0.1, before codes, can't read a vault that holds a `CODE` item: update it first. OhanPass 0.2 and older read a vault with passkeys but drop them the next time they save it, so restore a backup with passkeys only on 0.3 or newer. OhanPass 0.3 and older drop `deleted` and `vouch` when they save: don't sync with them.

## Fingerprint unlock

Fingerprint unlock is not part of the file. On the phone, a separate AES-256-GCM key in the Android Keystore (StrongBox when available) seals a copy of the vault key. That key needs a strong biometric check for every use, and Android deletes it when a new fingerprint is enrolled. The sealed copy lives in the app's private settings, never in a backup.
