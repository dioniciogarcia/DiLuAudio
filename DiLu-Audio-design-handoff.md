# DiLu Audio redesign: build handoff

Based on DiLu Audio v0.3.0, commit `7e14d25`. Accent color: **mint**.

## 1. The job

Replace the interface of both apps (phone and Google TV) with the design below. Playback, sync and networking already work and must keep working exactly as they do.

**Build with what the project already uses:** Java and Android Views. Do not add Compose, Material Components or any other dependency.

**Leave alone**
- `SyncPolicy.java` and its tests.
- The timing, buffering and start/pause/seek logic in `AudioService.java`.
- The network protocol, port and the meaning of every existing command.
- The download, checksum and signature checks in `Updater.java`.
- App IDs, signing setup, and the intent filters in both manifests.
- Saved settings keys: `ip`, `pin`, `profile`, `offset0`, `offset1`, `offset2`. Existing users keep their delays.

**Expected to change**
- `PhoneActivity.java` and `TvActivity.java` (interface code only).
- New layouts, drawables, fonts, colors and small view classes.
- `AppTheme` in `styles.xml`.
- The notification's small icon (section 9).
- One additive field in `Core.tracks()` (section 5.5).

The mockups are the visual reference. If a mockup image and this file disagree on a number, this file wins.

**Sample content, do not hard-code:** "Sintel", `media.example.com`, `192.168.1.42`, `482915`, all times, the 240 ms delay, and all technical readings.

## 2. Units

- **Phone mockups are 390 x 844. 1 px = 1 dp** (use sp for text). Real phones are wider: keep side margins fixed and let content stretch.
- **TV mockups are 1280 x 720, but Android TV is normally 960 x 540 dp.** TV numbers in this file are already converted to dp/sp. Do not copy TV pixel sizes from the images.
- The phone mockups leave blank space at the top for the status bar. Use the real system bar insets, then add 12 dp above the first element and at least 20 dp below the last.
- Every phone screen must scroll if it does not fit (small phone, large system text). Bottom buttons may be pinned only when everything fits.

## 3. Colors

Phone: dark values go in `res/values-night/colors.xml`, light values in `res/values/colors.xml`. The phone follows the system setting. **The TV app is always dark.**

| Name | Dark | Light | Used for |
|---|---|---|---|
| `bg` | `#000000` | `#FFFFFF` | Screen background |
| `surface` | `#141D2E` | `#F1F4F9` | Cards, sheets, fields |
| `button` | `#1B2740` | `#E1F0ED` | Round buttons, secondary buttons |
| `ink` | `#F2F6FC` | `#0F172A` | Main text and icons, slider thumb |
| `muted` | `#A9B6CA` | `#5B6779` | Secondary text |
| `line` | `#24314A` | `#E1E6EF` | 1 dp dividers |
| `accent` | `#A7DBD0` | `#0F6B60` | Logo, highlighted text, checks, progress |
| `primary` | `#A7DBD0` | `#0F6B60` | Main button fill |
| `on_primary` | `#062B26` | `#FFFFFF` | Text and icons on `primary` |
| `accent_soft` | `#17333A` | `#D3EBE6` | Circle behind setup icons, "In sync" pill |
| `track` | `#2A3855` | `#D3DAE5` | Unfilled slider and progress |
| `stop` | `#D12C2C` | `#D12C2C` | Stop button only, white icon |

Mint is too pale to read on white, which is why light mode uses the darker green. Set `windowLightStatusBar` and `windowLightNavigationBar` to true in light mode and false in dark mode.

## 4. Type and shapes

**Font: Plus Jakarta Sans.** The files already exist in the CaraTiempo repo at `app/src/main/res/font/`: `jakarta_regular.ttf` (400), `jakarta_medium.ttf` (500), `jakarta_semibold.ttf` (600), `jakarta_bold.ttf` (700), `jakarta_extrabold.ttf` (800). Copy all five to `app/src/main/res/font/` here. Android 8 is the minimum version, so load each file directly with `getResources().getFont(...)`.

Use tabular figures for anything that changes: `setFontFeatureSettings("tnum")`.

| Style | Size / line height (sp) | Weight | Letter spacing (em) |
|---|---|---|---|
| App or page title | 34 / 44 | 800 | -0.03 |
| Movie title, Now playing and Getting ready | 38 / 46 | 800 | -0.03 |
| Movie title, Home card | 32 / 38 | 800 | -0.03 |
| Compact page title | 28 / 36 | 800 | -0.03 |
| Sheet title | 26 / 34 | 800 | -0.03 |
| Section heading | 20 / 26 | 700 | -0.015 |
| Row title | 17 / 24 | 600 | 0 |
| Body | 16 / 24 | 500 | 0 |
| Row detail | 14 / 20 | 400 | 0 |
| Label under a round button | 13 / 18 | 600 | 0 |

**Shapes**
- Main button: 60 dp tall, fully rounded, 18 sp bold.
- Secondary button: 52 to 60 dp tall, fully rounded, 16 to 17 sp bold.
- Large card: 28 dp corners. Small card: 22 dp corners.
- Sheet: 32 dp top corners.
- Top round buttons: 44 dp circle, 22 dp icon. Setup row icons: 52 dp circle, 24 dp icon.
- Slider: 8 dp track, fully rounded; 26 dp round thumb in `ink`; filled part in `accent`. Style a normal `SeekBar`.
- No shadows, gradients or outlines. All text is sentence case. Buttons use a ripple in the pressed state.
- Touch targets are at least 48 dp, even where the visible circle is 44 dp.

## 5. Phone screens

Keep one activity and switch between screens inside it. The Android back button returns to the previous screen, and closes a sheet first. Save the current screen in `onSaveInstanceState`, because a light/dark switch recreates the activity.

Keep refreshing from `AudioService.instance` every 500 ms as today. Update existing views; do not rebuild them.

### 5.1 Home

Side margins 20 dp. From top to bottom:

1. "DiLu Audio" title, with a round Settings button at the right.
2. 22 dp gap, then a large `surface` card. Padding: 24 top, 20 sides, 20 bottom.
   - "Ready to play" (15 sp, 600, `accent`), movie title, then the link's host name (15 sp, `muted`).
   - 84 dp logo mark at the top right.
   - 26 dp gap, then the main button: play icon + **Play on TV**.
3. 12 dp gap, then a 56 dp rounded field with a link icon. Hint: "Paste another video link".
4. 32 dp gap, then "Your setup" and two 84 dp rows separated by a `line` divider that starts after the icon:
   - TV icon, **DiLu Audio TV**, "Shows the picture". Opens Connect.
   - Headphones icon, **the selected profile's name**, "Play the sound, 200 ms delay" (real delay). Opens Match the voices.

**Show only the host name of the link, never the full address.** Links can contain private access tokens.

| State | What the card shows |
|---|---|
| Link received or pasted | "Ready to play", title, host, **Play on TV** |
| No link | Title "Nothing to play yet". Text: "Open a video in BruniO or Nuvio and choose DiLu Audio, or paste a link below." No button. Field hint: "Paste a video link" |
| Session already running | "Now playing" or "Paused", title, button **Open player** |
| Pasted text is not a valid link | Under the field: "That isn't a video link. It should start with http:// or https://" |
| No TV set up yet | TV row says "Not connected". **Play on TV** opens Connect, then continues |

If the app has no title, `title` is "Movie playback"; show that. Keep the current rule that imported headers are used only when the link is unchanged from the imported one.

### 5.2 Getting ready

Shown after Play on TV until the first start. Margins 24 dp.

- Round down-arrow button (goes to Home; loading continues).
- 176 dp logo mark in `track` color, centered (120 dp when the screen is under 720 dp tall).
- "Getting ready". Body text: "[Title] starts on both at the same moment, once each has 15 seconds loaded."
- Two progress rows, 26 dp apart. Each has a 24 dp icon, a label, a value at the right and an 8 dp bar 12 dp below.
  - Headphones icon, **Phone sound**: `Core.buffer(a.p)`
  - TV icon, **TV picture**: `a.remoteBuffer`
- **Cancel** at the bottom calls `stopSession()`.

The goal is `a.target` (normally 15 seconds). Show "9 of 15 s" in `muted`, and "Ready" in `accent` once the goal is reached. The app may start before the bars fill, because `SyncPolicy.gate()` relaxes on some videos. That is correct, so do not wait for full bars.

Move to Now playing when `a.playing` is true and `a.starting` is false.

### 5.3 Now playing

Margins 24 dp. Spread the groups evenly down the screen.

1. Down-arrow button, status pill in the center, info button (opens Settings).
2. 216 dp logo mark, animated while playing (section 7). 124 dp when the screen is under 720 dp tall, so the controls fit.
3. Movie title; "Picture on the TV, sound in both headphones"; position slider; elapsed time at the left and total at the right.
4. Buttons: `-10` (68 dp), Play/Pause (96 dp, `primary`, 40 dp icon), `+10` (68 dp). 26 dp gaps.
5. Four 60 dp circles with 25 dp icons and labels: **Subtitles**, **Language**, **Delay**, **Stop** (`stop` color).

Show times as mm:ss, or h:mm:ss for one hour or longer. If the duration is unknown, show `--:--` and disable the slider. Send a seek only when the user releases the slider.

**Status pill** (36 dp tall, 14 sp bold)

| Condition | Pill |
|---|---|
| Playing, `abs(a.drift)` up to 60 ms | Check icon + "In sync", `accent` on `accent_soft` |
| Playing, larger drift | "Adjusting", `muted` on `button` |
| Seeking, resuming, recovering or resynchronizing | "Loading", `muted` on `button` |
| Paused by the user | "Paused", `muted` on `button` |
| TV unreachable | "TV not responding", `ink` on `button` |

The 60 ms limit is a display choice only. It must not affect sync.

Stay on this screen during seeks and short reloads; do not go back to Getting ready. When the movie ends, show "Finished" in the pill and a play button that restarts from the beginning. Calling `resume()` alone at the end just finishes again, so call `seek(0)` first, then `resume()`, and test this on both devices.

**Stop** calls `stopSession()` and returns Home.

### 5.4 Match the voices (delay)

Margins 20 dp.

1. Back button beside the compact title "Match the voices".
2. Large `surface` card, centered:
   - The delay at 60 sp, 800, with "ms" at 24 sp in `muted`.
   - A sentence that depends on the value:
     - Above 0: "The picture waits for your headphones"
     - Below 0: "The sound waits for the picture"
     - 0: "Picture and sound start together"
   - Slider from -500 to 1000 ms in steps of 5.
   - Two equal 76 dp buttons, 22 dp corners, 10 dp gap:
     - **Voice comes first** / -10 ms
     - **Lips move first** / +10 ms
3. "Headphones", then a 58 dp row for each profile: name, its delay, and a check on the selected one. Names: P42i + AirPods Pro 2, P42i + Beats Solo, Custom.
4. At the bottom: main button **Run flash and sound test** (56 dp, lightning icon), then secondary **Resync now** (52 dp). Disable Resync when nothing is playing.

Use a real minus sign (U+2212) for negative values. Keep the existing logic: save per profile, and apply the delay on release or tap, not continuously, because every change triggers a resync.

**Flash and sound test:** stay on this screen while it runs so the delay can be adjusted, and change the button to **Stop test**. Starting it replaces the current session. If a movie is playing, first ask: "This stops [title]." with **Run test** and **Cancel**.

### 5.5 Subtitles and Language sheets

A bottom sheet over Now playing. Dim the screen behind it. Tapping outside or **Done** closes it. Rows are 60 dp, 18 sp, 600, with a check on the selected one. Long lists scroll inside the sheet, up to 80% of the screen height.

- **Subtitles on TV:** Off, Automatic, then each supported track from `a.subtitleTracks`. Below: secondary button **Add an SRT or VTT link**, which opens the existing external subtitle flow, restyled. Keep the note that it applies the next time playback starts.
- **Language:** Automatic, then each supported audio track from `Core.tracks(a.p, C.TRACK_TYPE_AUDIO)`.

Today's track labels start with technical details, such as "AAC, stereo". Add a `language` field to each object in `Core.tracks()` using the existing `language(f)` helper, and keep `label` as it is. Show the language as the row title and `label` as a 14 sp `muted` second line when it helps tell tracks apart. If `language` is missing (an older TV app) or empty, use `label` as the title.

"Automatic" needs its own remembered selection. The player always reports the track it picked, so without this the check would land on that track. Subtitles can use `a.subtitleGroup` (-2 is Automatic, -1 is Off). Audio needs one new field in `AudioService` that works the same way. Set both to -2 in `start()`: `subtitleGroup` is not reset there today, although the TV does return to Automatic for each new video.

If there are no tracks, show: "This video has no subtitles" or "This video has one language".

### 5.6 Connect your TV

Margins 20 dp.

1. Back button, title "Connect your TV", body "Open DiLu Audio on your Google TV and leave it on screen."
2. Small `surface` card: TV icon in a 52 dp circle, name, "Found at [address]", check.
3. Two text buttons in `accent`: **Search again** and **Type the IP address**.
4. "Code on the TV screen", then an 84 dp field with a 2 dp `accent` outline and 22 dp corners. Digits are 42 sp, 700, widely spaced and centered. Number keyboard, 6 digits, visible.
5. "The code changes each time the TV app restarts."
6. Main button **Connect** at the bottom, above the keyboard. Disabled until there is an address and 6 digits.

Start searching when the screen opens, using the existing discovery code and its 7 second limit.

| State | Card |
|---|---|
| Searching | "Looking for your TV" with a small spinner |
| Found | As in the mockup |
| Not found | "No TV found". "Check that both are on the same Wi-Fi, or type the address shown on the TV." |
| Typing the address | The card becomes an address field |

**Connect must really check the code.** On a background thread, call `Core.request(host, pin, Core.j("op","status"))`. The TV accepts this without an active session. If it succeeds, save `ip` and `pin` and go back. If it fails:
- "Incorrect pairing code": "That code doesn't match. Check the number on the TV."
- Anything else: "Couldn't reach the TV. Check that DiLu Audio is open on it."

Show errors directly under the code field.

**Stale codes are the most common failure:** the TV makes a new code every time its app starts, so a saved code often stops working. When `a.message` contains "Incorrect pairing code", stop the session, open Connect with the TV already filled in, and show "Your TV has a new code. Type it to continue." After a successful connect, start the movie again.

### 5.7 Settings

Margins 20 dp. Back button, "Settings" title, then:

- **Playing now**, 58 dp rows with dividers, label at the left and `muted` value at the right (it may wrap to two lines):

| Label | Source |
|---|---|
| Picture | `a.videoInfo` |
| Sound | `Core.audioInfo(a.p.getAudioFormat())` |
| Loaded ahead | "Phone 96 s, TV 88 s" |
| TV response | `a.rtt` ms |
| Estimated drift | `a.drift` ms |

  With no session, hide this whole section. Keep the word "Estimated".

- **App**: small card with a 44 dp logo mark, "DiLu Audio", "Version [installed version]", and secondary button **Check for updates**. Keep the "stop playback first" check.

## 6. Google TV screens

Always dark. Safe margins: 54 dp at the sides, 42 dp top, 54 dp bottom. Each full-screen state has the logo mark (33 dp) and "DiLu Audio" (20 sp, 800) at the top left.

**Pairing** (nothing loaded)
- "Type this code on your phone" 30 sp, 700.
- The code at 114 sp, 800, `accent`, shown as `482 915`. The phone field takes the digits without the space.
- 18 sp `muted`, line height 27: "Open DiLu Audio on your phone and choose this TV." and "Phone can't find it? Use the address **[ip]**" with the address in `ink`.
- Bottom left: **Check for updates**, 45 dp tall, 16 sp bold, and "Version [installed version]" beside it.
- Right side: 255 dp logo mark in `accent_soft`, decoration only.

**Getting ready** (first load): text at the bottom left. "Getting ready" 21 sp `accent`; title 69 sp, 800; 8 dp progress bar across the full width, filled by `Core.buffer(p)` out of 15 seconds; "Picture and sound will start together" at the left and "9 seconds loaded" at the right, 18 sp `muted`. Store the title received in the `load` command; it is not kept today.

**Phone disconnected** (existing 3.5 second rule): "Waiting for your phone" 54 sp, 800. Text 21 sp `muted`: "The connection dropped, so the picture is paused. Check that your phone is on the same Wi-Fi and DiLu Audio is still open."

**Same layout, other cases**
- Player error: "This video can't play", with the error code name below.
- Receiver failed to start: "DiLu Audio needs a restart", "Close the app on this TV and open it again."

**During the movie, show nothing over the picture.** For a reload after playback has started, keep the last frame visible and show Getting ready only if it lasts longer than 1 second.

**Remote focus:** the focused button is `ink` with dark text (`#0F172A`), and a 3 dp `accent` ring separated by a 3 dp gap. Unfocused is `button` with `ink` text. Check for updates has focus when Pairing appears.

The current 250 ms `watch` loop calls `overlay.setText(...)` each time. Replace the one overlay with a view per state, and change visibility only when the state changes, or focus will jump.

## 7. Logo mark

The logo is slightly cleaner than the current icon: the headband and ear cups are now one smooth line.

`res/drawable/ic_dilu_mark.xml`:

```xml
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="68dp" android:height="68dp"
    android:viewportWidth="68" android:viewportHeight="68">
    <group android:translateX="-20" android:translateY="-16">
        <path android:strokeColor="#FFFFFFFF" android:strokeWidth="6"
            android:strokeLineCap="round" android:fillColor="#00000000"
            android:pathData="M26,65V50A28,28 0,0 1,82 50V65 M43,45V72 M54,38V79 M65,45V72"/>
    </group>
</vector>
```

Tint it with the color each screen asks for. In `ic_dilu.xml` (the launcher icon), replace only the second path's `pathData` with the same path; keep its colors.

**Animation, Now playing only.** Draw the mark in a small custom view. While playing, each bar moves back and forth between two lengths (ease in and out). Change the line's end points; do not scale the drawing, because that squashes the round tips.

| Bar | Full length (y) | Short length (y) | One direction |
|---|---|---|---|
| Left, x=43 | 45 to 72 | 53 to 64 | 1.1 s |
| Middle, x=54 | 38 to 79 | 48 to 69 | 0.8 s |
| Right, x=65 | 45 to 72 | 54 to 63 | 1.3 s |

Stop at full length when paused, when the screen is not visible, and when the system animation scale is 0. It is decorative and does not measure the sound.

## 8. Icons

Create one vector drawable per row: 24 dp size, 24 x 24 viewport. **Stroke** paths: 1.9 width, round caps and joins, no fill. **Fill** paths: solid, no stroke. Tint in code or layout.

An icon listed twice has both paths in one drawable.

| File | Used for | Type | pathData |
|---|---|---|---|
| `ic_gear` | Settings (Home) | Stroke | `M4 7h9M19 7h1M4 17h1M11 17h9 M13.2,7a2.8,2.8 0,1,0 5.6 0a2.8,2.8 0,1,0 -5.6 0z M5.2,17a2.8,2.8 0,1,0 5.6 0a2.8,2.8 0,1,0 -5.6 0z` |
| `ic_tv` | TV rows | Stroke | `M5.5,4.5h13a3,3 0,0,1 3,3v7a3,3 0,0,1 -3,3h-13a3,3 0,0,1 -3,-3v-7a3,3 0,0,1 3,-3z M8 21h8` |
| `ic_phones` | Headphone rows | Stroke | `M4 16v-3a8 8 0 0 1 16 0v3 M4.8,14h0.4a2,2 0,0,1 2,2v2.5a2,2 0,0,1 -2,2h-0.4a2,2 0,0,1 -2,-2v-2.5a2,2 0,0,1 2,-2z M18.8,14h0.4a2,2 0,0,1 2,2v2.5a2,2 0,0,1 -2,2h-0.4a2,2 0,0,1 -2,-2v-2.5a2,2 0,0,1 2,-2z` |
| `ic_phones` | Headphone rows | Fill | `M4.8,14h0.4a2,2 0,0,1 2,2v2.5a2,2 0,0,1 -2,2h-0.4a2,2 0,0,1 -2,-2v-2.5a2,2 0,0,1 2,-2z M18.8,14h0.4a2,2 0,0,1 2,2v2.5a2,2 0,0,1 -2,2h-0.4a2,2 0,0,1 -2,-2v-2.5a2,2 0,0,1 2,-2z` |
| `ic_right` | Row arrow | Stroke | `M9.500 6l6 6-6 6` |
| `ic_back` | Back | Stroke | `M14.500 5l-7 7 7 7` |
| `ic_down` | Go to Home | Stroke | `M5 9l7 7 7-7` |
| `ic_link` | Link field | Stroke | `M10 14a4.500 4.500 0 0 0 6.400 0l3-3A4.500 4.500 0 0 0 13 4.600l-1 1M14 10a4.500 4.500 0 0 0-6.400 0l-3 3A4.500 4.500 0 0 0 11 19.400l1-1` |
| `ic_info` | Playback details | Stroke | `M3,12a9,9 0,1,0 18 0a9,9 0,1,0 -18 0z M12 11v5M12 7.600v.1` |
| `ic_play` | Play | Fill | `M7.500 4.800v14.400c0 .9 1 1.400 1.700.9l10.600-7.200a1.100 1.100 0 0 0 0-1.800L9.200 3.900c-.7-.5-1.700 0-1.700.9z` |
| `ic_pause` | Pause | Fill | `M7.6,4.5h1a1.6,1.6 0,0,1 1.6,1.6v11.8a1.6,1.6 0,0,1 -1.6,1.6h-1a1.6,1.6 0,0,1 -1.6,-1.6v-11.8a1.6,1.6 0,0,1 1.6,-1.6z M15.4,4.5h1a1.6,1.6 0,0,1 1.6,1.6v11.8a1.6,1.6 0,0,1 -1.6,1.6h-1a1.6,1.6 0,0,1 -1.6,-1.6v-11.8a1.6,1.6 0,0,1 1.6,-1.6z` |
| `ic_subs` | Subtitles | Stroke | `M6,5h12a3.5,3.5 0,0,1 3.5,3.5v7a3.5,3.5 0,0,1 -3.5,3.5h-12a3.5,3.5 0,0,1 -3.5,-3.5v-7a3.5,3.5 0,0,1 3.5,-3.5z M6.500 14.500h6M15.500 14.500h2M6.500 10.800h2M11.500 10.800h6` |
| `ic_audio` | Language | Stroke | `M5 10v4M9 6.500v11M13 9v6M17 4.500v15M21 10.500v3` |
| `ic_delay` | Delay | Stroke | `M4,13a8,8 0,1,0 16 0a8,8 0,1,0 -16 0z M12 8.800V13l2.800 2M9.500 2.500h5` |
| `ic_stop` | Stop | Fill | `M8.6,6h6.8a2.6,2.6 0,0,1 2.6,2.6v6.8a2.6,2.6 0,0,1 -2.6,2.6h-6.8a2.6,2.6 0,0,1 -2.6,-2.6v-6.8a2.6,2.6 0,0,1 2.6,-2.6z` |
| `ic_check` | Selected, In sync | Stroke | `M5 12.500l4.500 4.500L19 7.500` |
| `ic_plus` | Add subtitle link | Stroke | `M12 5v14M5 12h14` |
| `ic_flash` | Flash and sound test | Stroke | `M13 2.500L5 13.500h6l-1 8 8-11h-6z` |
| `ic_sync` | Resync now | Stroke | `M20 11a8 8 0 0 0-14.500-3.500L4 9.500M4 4.500v5h5M4 13a8 8 0 0 0 14.500 3.500l1.500-2M20 19.500v-5h-5` |
| `ic_update` | Check for updates | Stroke | `M12 4v11M7 10.500l5 5 5-5M5 20h14` |

## 9. Notification

Use `ic_dilu_mark` as the small icon. The current `ic_dilu` has a solid background, and Android uses only an icon's shape there, so it appears as a plain square. Keep the media style, the Pause/Play and Stop actions, and the channel ID. Set the notification color to `#A7DBD0`.

Replace the raw status text with the wording used in the app: "Getting ready", "In sync", "Adjusting", "Loading", "Paused", "TV not responding", "Finished".

## 10. Accessibility

- Give every icon-only button a content description: Settings, Back, Go to Home, Playback details, Back 10 seconds, Forward 10 seconds, Play, Pause.
- Treat each round button and its label as one item for TalkBack.
- Selected rows must announce that they are selected, not only show a check.
- Describe the delay slider as, for example, "Delay, 200 milliseconds".
- Announce changes to errors and the status pill politely. Do not announce the timer.
- Mark decorative logo marks as not important for accessibility.

## 11. Build order

1. Fonts, colors, logo, icons, button and slider styles.
2. Home and Connect, including the code check.
3. Getting ready and Now playing.
4. Match the voices, the sheets, Settings.
5. TV screens.
6. Light mode, notification, accessibility.

Build both apps after each step. Do not publish an update or edit `updates/` until the owner has tested on the real devices.

## 12. Done when

- [ ] `phoneDebug` and `tvDebug` both build, and the 30 sync policy checks still pass.
- [ ] Installing over v0.3.0 keeps the saved TV address and all three delays.
- [ ] Opening a video from BruniO or Nuvio and sharing a link both land on Home, ready to play.
- [ ] A wrong code, a changed code and a TV that is off each show the right message.
- [ ] Play, pause, seek, skip, subtitles, language, delay, resync, test and stop all work on both devices.
- [ ] Locking the phone keeps the sound playing, and the notification controls work.
- [ ] Switching light/dark during a movie does not interrupt it or change the screen.
- [ ] The TV shows nothing over the picture during normal playback.
- [ ] Everything on the TV works with only the remote.
- [ ] Every phone screen is usable at 200% system text size.
- [ ] No full video link, access token or header appears on screen or in logs.
