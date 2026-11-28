# RP6 performance sampling — 0.3.0-preview.1 candidate

## Result, not a certification

The live pipeline rendered video on the Retroid Pocket 6 / Android 13 during passive sampling. **The results do not yet establish stable playability for fast-action games.** Mean decode time is reasonable for a 60 fps target, but packet-loss bursts and long frame gaps remain visible. Audio quality, full physical-controller coverage, button-to-photon latency, thermals and battery life were not measured.

## Conditions

- Device: Retroid Pocket 6, Android 13; same home LAN as the paired PS5.
- Profile: BALANCED, requested 1920×1080 H.264, 60 fps, 15,000 kbps target.
- Scene: whatever was already on the console; no gameplay input was sent, and scene/motion was not controlled. The second sample had very low actual bitrate, so it is **not a representative high-motion bitrate test**.
- Backend: fixed Momiji v1.1.4 ARM64 JNI artifact, hash verified.
- Every session ended by disconnecting the client, not by putting the PS5 in rest mode.
- Sampling uses the single native stats reader in NativeStreamEngine. No second getStats reader distorts interval loss/gap counters.

## Measurements

### First valid run: 60 seconds including wake/connection

- First observed real-frame indication: about 23 seconds after launch, including readiness/wake/connection, not decoder-only latency.
- Valid post-start one-second observations: 38.
- Rendered fps mean: 57.39; observed range 38.08–68.00.
- Actual bitrate mean: 2.89 Mbps; observed range 0–7.28 Mbps.
- Connection-time RTT: 10.15 ms.
- Decode average mean: 8.39 ms; observed decode peak up to 25.78 ms.
- Interval packet loss mean across observations: 1.18%; maximum 12.5%.
- Frame-gap peak among one-second observations: 124.59 ms. The native all-poll summary saw 143.4 ms.

### Second run: 180 seconds, console already awake

The [sanitized raw sample](evidence/RP6PassiveStream180.json) includes all observations and the native-poll aggregate summary. For a warm-up exclusion of 10 seconds, 171 valid one-second observations yielded:

| Metric | Mean | Minimum | Maximum |
|---|---:|---:|---:|
| Decoder frames released per second | 60.014 | 22.0 | 78.0 |
| Actual bitrate (Mbps) | 0.160 | 0.058 | 1.304 |
| Interval loss (%) | 0.398 | 0 | 17.808 |
| Connection RTT (ms) | 9.183 | 9.183 | 9.183 |
| Decode average (ms) | 8.392 | 5.606 | 34.228 |
| Decode peak (ms) | 14.016 | 6.773 | 61.226 |
| Peak frame gap per observation (ms) | 106.712 | 31.568 | 370.568 |
| Audio low-water buffer (ms) | 6.936 | 0 | 37 |

Native 500 ms poll summary over approximately 179.8 seconds: mean rendered fps 58.9, mean bitrate 0.16 Mbps, interval-loss mean 0.328%, loss maximum 17.808%, decode mean 8.24 ms / peak 61.23 ms, frame-gap maximum 472 ms. Differences from the warm-up-filtered one-second table come from sample cadence and the warm-up filter; these are not two contradictory benchmark claims.

## Interpretation

- Frames above 60 in a short interval can reflect burst delivery/release after a stall; they do not prove the game is running above 60 fps.
- A connection RTT around 9–10 ms does not measure current continuous ping or total input latency.
- A low mean loss can hide large bursts. The maximum frame gap and loss spikes prevent claiming a consistently smooth session.
- The bitrate target is an upper/requested profile, not a constant bitrate requirement. A static scene may legitimately use much less bandwidth; this run does not validate 15 Mbps sustained transport.
- The audio buffer metric does not prove audible quality or synchronization.
- HUD “stable/watch/poor” states are local heuristics. They are not a product-certification badge.

## Failures preserved

Earlier passive runs had no actual video and returned native session-request failure code 2. The initial benchmark mistakenly treated a finite zero fps sample as video; it was corrected to require the Activity's actual first-frame indication. Zero/unavailable pre-frame metrics now display as unknown rather than healthy zero loss. Those failed runs are not included in a playability PASS claim.

Targeted discovery from RP6 also timed out while the development phone could see the console's standby response. The connector now uses bounded broadcast discovery filtered to the paired address and one authenticated unicast wake fallback if discovery is filtered. This later produced live video in the valid runs. Router/client-isolation conditions were not fully characterized.

## Remaining controlled tests

1. Active high-motion game scene at both 720p and 1080p, with user consent and controlled actions.
2. End-to-end input latency by high-frame-rate recording, not RTT.
3. Full physical D-pad/sticks/triggers, release and detach behavior.
4. Audible stereo/routing and longer audio/video drift.
5. At least 30-minute thermal, frame-pacing and battery sampling.
6. Repeat under known router, channel, signal quality and console Ethernet/Wi-Fi conditions.
