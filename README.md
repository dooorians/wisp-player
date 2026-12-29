<p align="center">
  <img src="docs/assets/logo-wisp.png" alt="Wisp" width="260" />
</p>

<p align="center">
  <strong>An Android music player with a real Liquid Glass interface, fluid animations, and on-device recommendations.</strong>
</p>

<p align="center">
  Kotlin · Jetpack Compose · Media3 · GPL-3.0
</p>

> [!WARNING]
> **Early development:** Wisp is not finished yet. Expect incomplete or broken features, bugs, visual glitches, and occasional performance drops. Some parts have some placeholders items.

---

## Screenshots

<p align="center">
  <img src="docs/assets/home.png" alt="Home screen" width="31%" />
  &nbsp;
  <img src="docs/assets/player.png" alt="Now playing screen" width="31%" />
  &nbsp;
  <img src="docs/assets/library.png" alt="Library screen" width="31%" />
</p>
<p align="center">
  <img src="docs/assets/artist.png" alt="Artist screen" width="31%" />
  &nbsp;
  <img src="docs/assets/album.png" alt="Album screen" width="31%" />
  &nbsp;
  <img src="docs/assets/demo.webp" alt="Démo" width="31%" />
</p>

## Highlights

- **Local & online playback** - Combine your local library with YouTube Music, JioSaavn, and BitChord-compatible addons in one player, with offline downloads and selectable audio quality.
- **Real Liquid Glass UI** - Refractive glass surfaces, dynamic artwork-based theming, and fluid animations.
- **Automix & Smart Shuffle** - On-device tempo, beat-grid, and vocal-aware transitions, plus smooth skip and silence trimming.
- **Synced lyrics** - Time-synced lyrics with smooth auto-scroll and tap-to-seek.
- **Native DSP & Equalizer** - Built-in equalizer profiles, ReplayGain / loudness normalization, limiter, and gapless playback.
- **On-device recommendations** - Personalized home rows and mixes calculated directly on your device from what you listen to.
- **Library, stats & scrobbling** - Browse by playlists, artists, albums, songs, and genres, track detailed listening stats, and scrobble to Last.fm and ListenBrainz.
- **Backup & bilingual UI** - Full local backup/restore for playlists and settings, home screen widget, and built-in English & French support.

## Known Issues & Work in Progress

Wisp is actively being improved. Things currently being worked on include:

- **Screen sizes & layout** - Wisp was originally designed specifically for the **iKKO Mind One Pro** (`1080×1240`), so some layouts and proportions are still being adapted to fit other phone aspect ratios cleanly.
- **Queue & Lyrics pages** - Both pages are functional and work well, but their design and polish are still under construction.
- **Performance & animations** - Occasional frame drops or micro-stutters can still happen on some screens and transitions, especially when loading online content.
- **Online sources & metadata** - Rare matching, artwork, or loading quirks can occur depending on the online source.
- **Automix** - Beat-grid detection and transition timing are still being refined on certain tracks.
- **Polish & placeholders** - A few UI elements, edge cases, and visual details are still work-in-progress.

Bug reports and feedback are welcome in [Issues](https://github.com/dooorians/wisp-player/issues).

## Data Sources

Recommendations, home rows, and mixes rely on third-party services. Many thanks to them:

- [ReccoBeats](https://reccobeats.com) - 30-second preview audio analysis (energy, acousticness, mood, tempo)
- [MusicBrainz](https://musicbrainz.org) - artist and album identity
- [Deezer](https://www.deezer.com) - cover art, discographies, genre charts, and 30-second previews
- [ListenBrainz](https://listenbrainz.org) - tags and similar artists

## Privacy

Your taste profile, listening history, and metrics stay on your device. Only artist and track names, along with public 30-second previews provided by Deezer (sent to ReccoBeats for audio analysis), are transmitted to the services listed above - and only if personalized recommendations are enabled in settings.

## License

Wisp is free software licensed under the [GNU GPL version 3](https://www.gnu.org/licenses/gpl-3.0.html), provided without any warranty. It reuses code from [BitChord](https://github.com/kushagrasinghx/BitChord) and other projects - see [NOTICE.md](NOTICE.md).
