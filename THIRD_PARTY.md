# Third-party notices

## Vendored source

### PlayFair

- **Path:** `app/src/main/cpp/playfair/`
- **Use:** Decrypt AirPlay mirror stream AES keys (FairPlay ekey)
- **Lineage:** PlayFair / shairplay / [RPiPlay](https://github.com/FD-/RPiPlay) (`lib/playfair`)
- **License:** `app/src/main/cpp/playfair/LICENSE.md`

If you redistribute binaries that include PlayFair, follow its license terms.

## Gradle dependencies

| Library | Purpose |
|---------|---------|
| [JmDNS](https://github.com/jmdns/jmdns) | mDNS advertisement |
| [Bouncy Castle](https://www.bouncycastle.org/) | Pairing crypto (X25519 / Ed25519) |
| AndroidX / Material | UI |
| Timber | Logging |
| Kotlin coroutines | Async |

Versions are in `app/build.gradle`.

## Protocol references (not vendored)

Used as behavioral reference only — this repo is not a fork of:

- [RPiPlay](https://github.com/FD-/RPiPlay)
- [UxPlay](https://github.com/FDH2/UxPlay)
- [shairplay](https://github.com/juhovh/shairplay)

## Trademarks

AirPlay is a trademark of Apple Inc. This project is not affiliated with or endorsed by Apple Inc.
