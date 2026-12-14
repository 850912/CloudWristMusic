# Open Source Notices

This project uses the following libraries through Gradle:

- AndroidX Activity, Core, Lifecycle, Compose, Wear Compose and Media3: Apache License 2.0
- Kotlin standard library and coroutines pulled transitively by AndroidX: Apache License 2.0
- Guava for Android: Apache License 2.0
- Google Material Components (Celebi quantization, Score, HCT tonal palettes): Apache License 2.0
- OpenCC traditional-to-simplified character dictionary: Apache License 2.0.
  `app/src/main/resources/opencc/TSCharacters.txt` is from BYVoid/OpenCC;
  its license is bundled beside the dictionary. It is used for recording-name
  matching and saved metadata display, not contextual full-text translation.

The visual and playback implementation in this repository was written independently. `halftrackz/music-wearOS` was reviewed only as a public product reference and no GPL source code was copied.

Lyrics are queried at runtime from NetEase's public lyric/search endpoints and the public LRCLIB API, or read from timestamped fields that the official App publishes to Android. Lyrics availability and rights remain with their respective rights holders. Endpoint stability is not guaranteed.

Optional local-song metadata uses NetEase public song/search endpoints and the
Apple iTunes Search API (Apple Music catalog) as a fallback. Artwork is downloaded
only for a matching recording and saved privately on the watch. Artwork and
metadata remain owned by their respective rights holders. No audio is downloaded.

The frontend-design skill from anthropics/skills was installed as a development design guide; it is not bundled in the APK. WearRipple and Apple Music are visual references only.
