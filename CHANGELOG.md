# VEIL Changelog

## 4.5.9
- Fix: later messages in the same chat were treated as duplicates and left on screen with the real name and text.
- Fix: a decoy name and message typed by the user are now shown as typed instead of being replaced by rotation.
- Fix: edited decoy lists now take part in dynamic rotation.
- Fix: the "protected calls" switch in Settings now takes effect.
- Fix: a short contact name no longer matches inside an unrelated name (for example "Ravi" and "Pravin").
- Add unit tests and an emulator test covering the notification pipeline.
- Version code: 43 (previous: 4.5.8 / 42).

## 4.5.8
- Add VEIL1 message payloads using AES-256-GCM authenticated encryption and a fresh random nonce per message.
- Add Android Keystore-protected storage for the active conversation key and pairing-code import/export.
- Add a native Private Messaging screen with encrypt-and-share and incoming share-sheet/paste decoding.
- Decode authenticated VEIL1 text found in supported-app notifications before saving the protected inbox event.
- Add a dashboard entry for Private Messaging while preserving the existing notification-protection workflow.
- Add encryption/decryption unit tests.
- Version code: 42 (previous: 4.5.7 / 41).

**Messaging scope:** Android's app sandbox does not allow VEIL to rewrite another app's composer or silently read its private chat database. Outbound messages use the Android share sheet; incoming messages can be decoded through VEIL's share target, paste flow, or when a supported-app notification exposes the complete payload. Pairing codes must be exchanged through a separately verified channel.

## 4.5.6
- Fix the responsive Choose an app layout so the Done action remains reachable on constrained screens.
- Hide developer-only Real-Time Test Studio and test-alert actions from production builds.
- Correct privacy disclosures to describe local Room storage and the HTTPS update-manifest check accurately.
- Prepare a signed release workflow for version-tagged production builds.
- Version code: 40 (previous source: 4.5.5 / 39).

## 4.5.2
- Fix dashboard top spacing by explicitly enabling edge-to-edge layout so the existing system-bar inset handler is the single source of inset padding.
- Version code: 36 (previous: 4.5.1 / 35).

## 4.5.1
- Set the requested forest-green ON and charcoal OFF switch track/thumb colors for rule and system configuration switches.
- Preserve the confirmation dialog shape while fixing destructive-button text/background contrast.
- Disable redundant fitsSystemWindows handling on the dashboard root so the existing explicit system-bar inset handling can position the floating navigation correctly.
- Version code: 35 (previous: 4.5.0 / 34).

## 4.5.0
- Replace the dashboard header's V-shaped icon with a dedicated notification bell drawable while retaining the separate V brand/status asset.
- Refine the three dashboard navigation tabs into a continuous floating capsule with equal-width tabs, rounded selected state, no internal borders, and zero button insets.
- Version code: 34 (previous: 4.4.0 / 33).

## 4.4.0
- Restore direct access to the existing full Settings screen from a new header gear beside the notification bell.
- Replace the all-events badge with persisted last-viewed timestamp tracking against the real Room event stream; opening Notifications marks the current inbox as viewed without deleting stored events.
- Synchronize the About screen version with the build configuration.
- Version code: 33 (previous: 4.3.0 / 32).

## 4.3.0
- Redesign dashboard navigation as a floating three-destination pill.
- Add a top-right notification button with a live event-count badge.
- Remove the standalone latest-notification preview card and retain existing screen actions.


## 4.2.1
- Harden the dashboard's latest-notification preview with safe decoy fallbacks when decoy fields are empty; never display original sender or message data in this preview.


## 4.2.0
- Fix dashboard tab clipping and misalignment by centering tabs in scroll-container coordinates, clipping content to its bounds, and keeping tab widths/strokes stable when selection changes.
- Replace duplicate dashboard add-chat buttons with a single bottom-right FAB on the Protected Chats tab; reserve list space so it does not cover chat rows.
- Add a local sticker-emoji picker with categories and recently used items. Selecting a sticker inserts its emoji into the existing reply field; it is sent only through the existing supported text-reply path, not as a fabricated native sticker attachment.
- Preserve photo/video sharing through Android Photo Picker and the existing WhatsApp share flow.
- Version code: 30 (previous: 4.1.0 / 29).


## 4.0.0
- Remove Panic Mode completely from the dashboard and settings UI, including the panic button, volume-key interception, trigger configuration, preference keys, utility class, and unit tests.
- Keep the normal app lock, protected chats, notification protection, and all unrelated settings intact.
- Retain the previous security cleanup: remove the unused battery-exemption permission and mark the boot/package-replacement receiver non-exported.
- Version code: 28 (previous: 3.15.2 / 27).


## 3.15.2
- Remove the unused REQUEST_IGNORE_BATTERY_OPTIMIZATIONS permission; repository search found no corresponding request flow or API use.
- Mark the boot/package-replacement receiver non-exported; it only handles protected system broadcasts and does not need external app entry points.
- Preserve Notification Listener functionality because it is the core, user-authorized feature; Google documents this sensitive capability as a potential source of Play Protect blocks for internet-sideloaded APKs. Panic Mode is not shown by repository evidence to cause the warning.
- No AccessibilityService is declared or implemented. Do not enable a similarly named accessibility service for VEIL; the restricted-settings prompt cannot be attributed to a VEIL AccessibilityService in this source tree.
- Version code: 27 (previous: 3.15.1 / 26).


## 3.15.1
- Fix APK update compatibility by reusing a persistent debug signing key across GitHub Actions builds instead of generating a new certificate each run.
- Note: the first APK signed with the persistent key cannot update an install signed by a previously discarded ephemeral key; uninstalling that old build may be required once.
- Version code: 26 (previous release: 3.15.0 / 25).


## 3.15.0
- Clip the official in-app JPEG logo to its matching rounded silhouette to hide white corner pixels without altering the source artwork; keep adaptive launcher masking and align its background with VEIL charcoal.
- Add native Android 12+ splash-screen theming and a restrained in-app launch state with asynchronous database initialization, correct authentication routing, and a retry path on initialization failure.
- Add opt-in, configurable volume-button Panic Mode activation (Volume Up/Down, two/three presses) with an explicit foreground-only Android limitation and persisted preferences.
- Improve ON/OFF contrast for the four Protection Rule switches using shared mint/neutral tint selectors; preserve saved rule values.
- Version code: 25 (previous release: 3.14.0 / 24).


## 3.14.0
- Establish a cohesive 2026 visual system with mineral-dark surfaces, jade primary actions, warm amber status, and semantic danger colors.
- Refine Material 3 buttons, cards, chips, dialogs, and sheets; remove default primary-button outlines and soften decorative borders.
- Apply the design tokens to the dashboard and settings surfaces while preserving navigation, functionality, and stored data.
- Version code: 24 (previous release: 3.13.0 / 23).


## 3.13.0
- Auto-confirm unlock when the full configured 4–8 digit master PIN has been entered.
- Persist PIN length metadata without storing plaintext PIN; clear it when credentials are reset.
- Version code: 23 (previous release: 3.12.0 / 22).


## 3.12.0
- Refine Security Setup spacing, copy, and compact VEIL logo presentation.
- Add native system-respecting haptic feedback to setup actions and reduce global card outlines.
- Apply approved VEIL branding to remaining authentication and settings surfaces.
- Version code: 22 (previous release: 3.11.0 / 21).


## 3.11.0
- Apply the uploaded official VEIL logo to launcher and in-app branding.
- Version code: 21 (previous release: 3.10.0 / 20).


## 3.10.0
- Add a clear Android 13+ notification permission explanation dialog with Enable notifications and Not Now actions.
- Only open the system permission prompt after the user chooses Enable; older Android versions and already-granted permission skip this prompt.
- Version code: 20 (previous release: 3.9.0 / 19).


## 3.9.0
- Remove the dashboard header lock icon/button and its unused space; keep Panic Mode and the add-contact action.
- Use neutral contact-protection labels and update related empty-state/help wording.
- Continue supporting persistent, explicitly selected contact/number protection and existing security screens.
- Version code: 19 (previous release: 3.8.0 / 18).

