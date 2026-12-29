# Moonlight Android upstream sync

Upstream review on 2026-12-29. These checkpoints identify the last revisions
examined for this backport series. Keep the product history and the upstream
review cursor separate. Use the checkpoints for the next incremental review
and keep the outstanding items below on the review list.

| Reference | Revision |
| --- | --- |
| moonlight-stream/moonlight-android master | [ac389578b6f2](https://github.com/moonlight-stream/moonlight-android/commit/ac389578b6f2bfca107f21e6756355f48f56d81b) |
| Android release reference | v12.2 at [b48494cb96bf](https://github.com/moonlight-stream/moonlight-android/commit/b48494cb96bff23d8886c4775cc4f39a1075495d) |
| Official consumers' common-c pin | [b9260364ceec](https://github.com/moonlight-stream/moonlight-common-c/commit/b9260364ceec3cdf41cd617aab11a7a0bdbdbc6c) |
| common-c master reviewed | [44e770af3c04](https://github.com/moonlight-stream/moonlight-common-c/commit/44e770af3c04c440bca21856785bde3e936bf163) |
| Product base | 5d308324790272cb0b789b697f369295974084c3 |
| Android common-c pin | ae359bb92f13b3fa57474133caf3af945925d3ba |

## Changes carried forward

* The Android common-c branch starts at 664299f045c4. Its first 25
  backports through 80318b2 carry the original commit IDs. They cover reference
  frame and IDR recovery, FEC packet lengths, queue and thread synchronization,
  peer validation, IPv6 masks, and the audio reorder timeout unit fix. Keep
  44e770a independently reversible when comparing audio tails.
* The three RTSP parser commits 5ec8397, aeba988 and 4caba5a are shared with
  the host. 2187cb6 adapts stream state, cancellation, queued controller
  ownership, and RTSP cleanup. Preserve the sequence within a reused key
  context. The local C entry point with a token retains the original entry
  point and the on-wire protocol.
* 692b0d88 propagates that token across JNI, preserves custom callback
  contracts, and hardens native cleanup. The registered listener must match
  the attempt captured when a disconnect occurred.
* 565ffa17 keeps HTTP discovery available, ignores its pairing claim, checks
  identity when resolving the HTTPS port, and requires authenticated stream
  preparation. The 256 KiB serverinfo limit also covers unknown lengths and
  the one allowed read-only retry. Other control XML has a separate 16 MiB
  limit. File data remains streamed.
* 6563bd5a snapshots HDR metadata and checks codec input capacity, including
  SPS replay. 4677cff0 scopes message and progress windows to the activity
  that owns them, including when Android reuses a decor view.

## Retained behavior and follow-up

Keep the existing host store, MIUIX and Material presentation, input, cursor,
clipboard, file transfer, microphone and negotiated stream extensions. Preserve
the current Android SDK range. For the subsequent Android-only recovery changes and the new native pin
`9b715090ade0`, see [stream session lifecycle](STREAM_SESSION_LIFECYCLE.md#recovery-after-a-network-interruption).
The reviewed upstream checkpoints above remain unchanged.

Keep ENet aca8784 and nanors b1e3c22 pinned. Revisit 7e101c2 with the shard
limits and statistics supported by the local library. The legacy loss reporter
still requires lastGoodFrame from before 0b9e5cd. Review independent input,
controller LED, surface and codec changes on matching hardware. Treat
unmerged reconnect proposals as test scenarios.

## Regression entry points

Run verifyNonRootRelease, the non-root debug instrumentation suite, and the
native Debug CTest suite. Use a disposable emulator with a private test host for
LiveRecoveryTest and the opt-in route-change case. Include stale termination,
window recreation, cancellation, identity mismatch, incomplete responses,
input, clipboard transfer, and codec recovery. Never commit pairing material.
