# SonicShield 2.2 — Architecture, Sound Masking & Monetization Notes

## 1. Preserved Audio & DSP Core
All real-time audio engineering components from SonicShield 2.0 are preserved without regression:
- **`:audio-engine`**: Native C++ AAudio full-duplex engine (`native_aaudio_engine.cpp`), Oboe/AAudio low-latency stream configuration, `AudioRecord`/`AudioTrack` fallback, lock-free analyzer ring buffer (`PreAllocatedAudioRingBuffer`), and electrical 24 ms chirp loopback diagnostics (`LatencyLoopbackEstimator`).
- **`:dsp-engine`**: Fixed-point/real-time DSP (`SonicShieldDspEngine`), tonal `NarrowbandAncController`, gated `FxLmsResearchEngine`, `BiquadFilter`, `NlmsAdaptiveFilter`, and `Radix2Fft`.
- **`:device-manager`**: 6-tier hardware capability classification across analog wired, USB-C, USB audio interfaces, and Bluetooth (`AudioDeviceClassifier`, `AndroidAudioDeviceManager`).
- **`:noise-analyzer`**: 1024-pt Hann Radix-2 FFT spectral energy & environmental noise classification (`RealTimeNoiseAnalyzer`).

## 2. Offline Procedural Sound Masking & Mixer (`:sound-engine`)
- **`ProceduralSoundSynthesizer`**: Zero-allocation sample-by-sample synthesis for White, Pink (7-stage Paul Kellet), and Brown noise plus 8 ambient/focus fields (`Light Rain`, `Studio Fan`, `Monsoon Canopy`, `Deep Ocean Surf`, `Alpine Ridge Wind`, `Mountain Stream`, `Cabin Sanctuary`, `Analog Tape Floor`, `Night Meadow`, `40 Hz Focus Pulse`). No bulky MP3/WAV assets are bundled.
- **`SoundMixerEngine`**: Dedicated `AudioTrack` (`USAGE_MEDIA`, `CONTENT_TYPE_MUSIC`) supporting multi-layer volume balancing, Solo/Mute, 5-second preview audition, AudioFocus, unplug pause (`ACTION_AUDIO_BECOMING_NOISY`), and timed Sleep Timer with smooth 10-second fade-out.
- **`SonicShieldForegroundService`**: Declares `microphone|mediaPlayback` and selects `FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK` when only sound masking runs so Android 14+ never requires microphone permission just to play ambient masking.

## 3. UI & Responsive Architecture
- **Dual Monochromatic Themes**:
  - **Dark**: Matte black (`#070709`), charcoal basalt surfaces, warm paper-white accents, and subtle volcanic crayon-rock texture (`img_crayon_rock_bg_1797499775879`).
  - **Light**: Warm paper-white (`#F5F3EE`), neutral stone surfaces, matte charcoal ink, and subtle paper grain texture (`img_paper_light_bg_1797656926494`).
  - Selectable dynamically (`System`, `Dark`, `Light`) in Settings.
- **Responsive Shell**:
  - Bottom `NavigationBar` on compact screens (`< 600.dp`), `NavigationRail` on medium/expanded screens (`>= 600.dp`), and 2-pane splits on Home, Sounds + Mixer, and Analyzer + Hardware Diagnostics (`>= 780.dp` / `>= 820.dp`).
  - Persistent `CompactMiniPlayerBar` and modal `QuickControlsSheet` for volume and sleep timer controls.

## 4. Monetization Architecture (`:monetization`)
### Centralized Entitlement State Machine (`EntitlementManager`)
- `FREE`: Full access to White, Pink, Brown noise, Light Rain, Studio Fan, 3 Sound Profiles (`Focus`, `Deep Sleep`, `Study Mask`), up to 2 simultaneous mixer layers, Sleep Timer, FFT Spectrum Analyzer, Adaptive Listening, and Hardware Compatibility Gate.
- `PREMIUM_TEMPORARY`: 24-hour full unlock granted **strictly inside `OnUserEarnedRewardListener`** upon completing a Rewarded Video; persisted via `SharedPreferencesEntitlementStore` and expired automatically after 24 hours.
- `PREMIUM_LIFETIME`: Google Play non-consumable (`sonicshield_lifetime_pro`). Permanently disables all ads, unlocks all 13 soundscapes, 6-layer mixing, custom presets, premium profiles, Experimental ANC, and Calibration; cached locally so offline operation never locks out paying users.
- `PREMIUM_SUBSCRIPTION`: Extensible lifecycle (`NOT_LAUNCHED`, `ACTIVE`, `GRACE_PERIOD`, `ON_HOLD`, `EXPIRED`) modeled in `EntitlementManager` without launching premature subscription pricing.
- `BILLING_PENDING` / `BILLING_ERROR`: Prevents granting unpaid entitlements during pending Play transactions while protecting existing Lifetime owners during offline/store errors.

### Billing Verification & Test vs Production Configuration
- **`PlayBillingManager`**: Integrates `com.android.billingclient:billing-ktx:9.2.1` (`PendingPurchasesParams`, `enableAutoServiceReconnection()`, `queryProductDetailsAsync`, `launchBillingFlow`, `acknowledgePurchase`, and `queryPurchasesAsync` restore).
- **Important Security Boundary**: Without a dedicated application backend, `ClientPlayPurchaseVerifier` validates `PurchaseState.PURCHASED`, package name, and product ID locally on device. For large-scale commercial release against rooted client tampering, pair `PurchaseVerifier` with a secure backend calling the Google Play Developer API (`purchases.products:get` / RTDN).
- **Rewarded Ads (`RewardedAdManager`)**: Uses GMA Next-Gen SDK (`com.google.android.libraries.ads.mobile.sdk:ads-mobile-sdk:1.7.0`) isolated behind `adsRemoved` checks and an active-audio guard so ads never interrupt live audio or sound masking. Debug/test builds use Google Mobile Ads official test App ID (`ca-app-pub-3940256099942544~3347511713`) and test Rewarded Unit (`ca-app-pub-3940256099942544/5224354917`); replace `BuildConfig` / `strings.xml` IDs with production AdMob IDs prior to Play Console submission.
