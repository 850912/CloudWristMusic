# Cloud Wrist Music

Cloud Wrist Music is a standalone Wear OS music player for people who want quick, reliable playback from the watch. The first release plays audio indexed by Android MediaStore, exposes standard media controls to the system, and provides an integration boundary for a future authorized NetEase Cloud Music connection.

## Product truths

- The watch is the primary device. Core local playback does not require a phone.
- Playback controls must be usable in a glance and with one finger.
- The interface follows Material 3 for Wear OS.
- Material, frosted glass, and liquid glass appearances are user-selectable.
- Visual effects must yield to battery saver, ambient mode, accessibility, and low-memory constraints.
- Proprietary or encrypted downloads are never silently treated as ordinary audio. Unsupported items explain what the user can do next.
- Cloud account integration must use an authorized API and must not bundle credentials or bypass access controls.

## First release scope

- Local audio scan and playback
- Background playback with MediaSession
- Now playing, library, account entry, and appearance settings
- Persistent appearance preference
- Clear empty, permission, unsupported-format, and disconnected states
