# Third-party notices

This project’s AirPlay receiver implementation was written for this app. Protocol
behavior was informed by publicly documented reverse-engineering and open-source
receivers. The following components are used or referenced.

## Vendored source (in this repository)

### PlayFair (FairPlay key decrypt)

- **Path:** `app/src/main/cpp/playfair/`
- **Used for:** Decrypting AirPlay mirror stream AES keys (FairPlay “ekey”)
- **Origin lineage:** PlayFair / shairplay / RPiPlay-style FairPlay helpers  
  Commonly available via [RPiPlay](https://github.com/FD-/RPiPlay) (`lib/playfair`)
- **License:** See `app/src/main/cpp/playfair/LICENSE.md` (GPL-family terms from upstream)

App Kotlin/Java code is separate; if you redistribute a binary that links PlayFair,
follow the obligations of that library’s license.

## Libraries (Gradle / Maven)

| Dependency | Purpose | Typical license |
|------------|---------|-----------------|
| [JmDNS](https://github.com/jmdns/jmdns) | mDNS / Bonjour advertisement | Apache-2.0 |
| [Bouncy Castle](https://www.bouncycastle.org/) | X25519 / Ed25519 pairing crypto | MIT |
| AndroidX / Material | UI & app framework | Apache-2.0 |
| Timber | Logging | Apache-2.0 |
| Kotlin coroutines | Async | Apache-2.0 |

Exact versions are in `app/build.gradle`.

## Protocol references (not copied as a full project)

These projects were used as **behavioral / educational reference** for the AirPlay
mirror handshake and stream format. This repository is **not** a fork or full
import of any of them:

- [RPiPlay](https://github.com/FD-/RPiPlay) — open AirPlay mirror server  
- [UxPlay](https://github.com/FDH2/UxPlay) — AirPlay mirror/audio server  
- [shairplay](https://github.com/juhovh/shairplay) — AirPlay audio / pairing roots  

You do **not** need git submodules pointing at those repos to build this app.
Credits in the README are for attribution and discoverability.

## Trademarks

AirPlay is a trademark of Apple Inc. This project is not affiliated with or
endorsed by Apple Inc.
