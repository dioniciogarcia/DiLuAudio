# DiLu Audio — v0.4.0 development

**Current downloads:** [Phone APK](https://raw.githubusercontent.com/dioniciogarcia/DiLuAudio/main/updates/v0.4.0/DiLu-Audio-Phone-v0.4.0.apk) · [Google TV APK](https://raw.githubusercontent.com/dioniciogarcia/DiLuAudio/main/updates/v0.4.0/DiLu-Audio-TV-v0.4.0.apk). Update both devices via Check for updates, then pair once using the TV code.

A private listening player for an Android phone and a Google TV receiver. The phone plays only the audio track; TV plays only the video track and fetches the original authorized URL directly. No screen mirroring, video encoding, cloud coordination or account integration.

## Install and test

1. Install the **TV** APK on the Google TV Streamer (sideload using your normal method). Open DiLu Audio TV; keep it open while watching. It displays its LAN address and six-digit pairing code. No Google Cast receiver registration is needed.
2. Install the **phone** APK on the Galaxy S25+. Connect both headphones, open Samsung Quick Settings → Media output, and select both devices. DiLu uses Samsung's shared audio route rather than trying to manage Bluetooth independently.
3. Open DiLu Audio on the phone. Use Find receiver or enter the IP address manually. Enter the six-digit pairing code shown on the TV.
4. Select the appropriate headphone combination. Run the built-in flash/sound calibration: each two seconds, a white square flashes on the TV and a short tone plays through both headphones. Change delay in 10 ms steps until both listeners are comfortable. Profiles persist locally.
5. Open a video in BruniO or Nuvio using the external-player option and choose DiLu Audio, or share a direct authorized HTTP(S) video URL into the app. Paired receivers start automatically when a new external link arrives; pasted links use Play on TV. Do not share streams or credentials with untrusted network users.
6. The phone may lock during playback. The playback foreground service and notification provide pause/play/stop. Keep the receiver in the foreground.

## Playback design

- Two Media3 ExoPlayer instances, disabling video on the phone and audio on the TV.
- Direct HTTP(S), progressive MP4/MKV, HLS and DASH, subject to source/media/hardware compatibility. Headers are accepted when supplied via a Bundle or alternating string array named `headers`; third-party player intent variations may require adjustment.
- 15-second startup, 1-second ordinary resume and 8-second recovery target, with 120–180 second rolling buffer configuration and bounded byte targets (64 MB audio, 128 MB TV). The actual buffer can be smaller on high-bitrate content. If the common buffer plateaus for 5 seconds after 12 seconds of waiting, or startup exceeds 20 seconds, the short startup/recovery gate can relax; it does not bypass Media3 readiness. Near EOF the gate relaxes.
- Local LAN discovery via NSD, manual IP fallback, one-time PIN and saved random receiver token for JSON/TCP control on port 47827. The LAN control transport is not encrypted: use on a trusted private network only; never port-forward it. URLs/headers are kept in memory and not written to settings.
- A phone-driven timeline; the TV receives scheduled starts mapped onto its monotonic clock via a rolling low-RTT clock filter. Video playback speed changes in the range 0.97–1.03 to correct estimated drift; three consecutive large, trustworthy drift measurements are required before a coordinated realignment.
- TV watchdog pauses if contact is lost. Phone pauses on a failed command, and re-aligns when the connection returns. If the TV restarts, the phone reloads it at the current position; when the TV address changes, it tries to rediscover the saved receiver. Expired URLs or decoder errors can still require a new session.
- Saved shared latency offsets are not measurements of actual Bluetooth or HDMI delay. Both headphones share one Android audio stream. Independent compensation of each headset is not implemented. Status drift estimates represent player timestamps rather than measured acoustic/video output.

## Tests to perform on the actual hardware

- Calibration with P42i + AirPods Pro 2 and P42i + Beats Solo, after disconnect/reconnect.
- Progressive 1080p, 4K HEVC, HLS, DASH, and source with multiple tracks; test only media you are authorized to access.
- 2–3 hour session, screen locked, pause/resume, seek, phone notification interruption, Wi-Fi reconnect.
- A/V drift after 5, 30, 60, and 120 minutes; report both headphone perceptions and the app's position estimate.
- Note source bandwidth: both clients may fetch muxed media separately, even with tracks disabled. Unsupported audio formats and expiring/DRM URLs require further work. No DRM bypass or service scraping.
- Phone track controls select supported embedded audio tracks and TV subtitle tracks (Off, Automatic, or explicit track). External SRT/WebVTT URLs can be configured before starting a session. The phone shows source video/audio resolution, codec, frame rate, HDR, sample rate, channel count and bitrate when reported by Media3; these are not Bluetooth link format measurements. Independent headphone timing and automatic acoustic measurement remain unavailable.

## Build

Install JDK 17+, Android SDK platform 35, build tools 35 and Gradle 8.10.2. In Android Studio open this directory, sync the Gradle project and assemble the `phoneDebug` and `tvDebug` flavors. Alternatively run:

```
gradle :app:assemblePhoneDebug :app:assembleTvDebug
```

Both APKs are debug-signed and intended for local testing. A production signing key and release build are future work.

The original DiLu development signing key must remain private and is deliberately excluded from Git. It is required for updates to existing installations. Use the original local dilu-test.keystore (ignored by Git), or set DILU_KEYSTORE to its private path. Never create a new key for an update. DILU_STORE_PASSWORD, DILU_KEY_ALIAS and DILU_KEY_PASSWORD may be set if needed. Do not commit or publish signing credentials. The historical test-signed APKs remain development builds; they are not Play Store releases.

To run the 39 standalone sync policy checks:
```
mkdir -p policy-test
javac -d policy-test app/src/main/java/com/dilu/audio/SyncPolicy.java tests/SyncPolicyTest.java
java -cp policy-test com.dilu.audio.SyncPolicyTest
```

## v0.2 update
Install both APKs over v0.1.0 (same development signature). Reopen the TV app to see its current PIN. Normal resume uses a short readiness gate and skips tiny alignment seeks to preserve queued video. Initial loading and seeks may still wait for source/network/decoder readiness. Existing audio profiles are retained. Subtitle URLs are not persisted, and authenticated video requires same-origin sidecars to prevent credential leakage. Embedded subtitle rendering depends on Media3 and the source.

## v0.3: GitHub-hosted updates
Both apps expose **Check for updates** (on the phone in the DiLu Audio section, on TV on the waiting screen). Android requires enabling installation from DiLu Audio the first time and confirming the package installer each time; no root or silent installs. Updates are downloaded over HTTPS from this repository. Before installing, each app checks the SHA-256 of the APK, its exact application ID, a higher versionCode and the same certificate as the installed app.

### Publishing
1. Keep the existing private signing keystore. Bump versionCode and versionName together in app/build.gradle.
2. Build both Debug flavors with the existing development signature.
3. Run `python3 scripts/prepare_update.py --build-tools "$ANDROID_HOME/build-tools/35.0.0" --version 0.3.0 --code 3` (replace version/code for future builds). The script rejects different signing certificates, package IDs, wrong version metadata or reused version codes.
4. Commit the source, immutable versioned APK files under updates/, and updates/manifest.json in one commit on main. The public raw manifest is the in-app update feed; the APKs are hosted at their immutable versioned paths. Do not commit the keystore.

The update mechanism is separate from media playback. Stop active playback before installing. Physical installer/update testing on the S25+ and Google TV Streamer remains necessary.

## v0.4: Smart Sync and saved receiver
- Preserves Claude’s redesigned phone and TV UI, including headphone profiles and track controls.
- Pair once after upgrading both devices. A random per-pair token survives restarts; the app stores it privately with backups disabled. The token, PIN and URLs are not encrypted on the LAN, so only use a trusted local network. A newly paired phone replaces the previous saved token.
- External-player intents start automatically after pairing; the TV receiver still needs to be open. Manual pairing and IP entry remain available.
- Reconnection retains the phone timeline, and a rolling clock estimate rejects congested samples. The TV remains muted. Settings can share a bounded, URL-free diagnostics report during a session.
- Physical validation is still required for Samsung Dual Audio, actual headphone latency, long movies, pause/seek and TV restart recovery.
