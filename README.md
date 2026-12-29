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

- **Local & online playback** - Combine your local music library with online sources in a single player.
- **Real Liquid Glass UI** - Refractive glass surfaces, dynamic artwork-based theming, and smooth animations.
- **On-device recommendations** - Personalized home rows and mixes calculated directly on your device from what you listen to.
- **Library & stats** - Browse by playlists, artists, albums, songs, and genres, and view built-in listening stats.

## Data Sources

Recommendations, home rows, and mixes rely on third-party services. Many thanks to them:

- [ReccoBeats](URL_RECCOBEATS) - 30-second preview audio analysis (energy, acousticness, mood, tempo)
- [MusicBrainz](https://musicbrainz.org) - artist and album identity
- [Deezer](https://www.deezer.com) - cover art, discographies, genre charts, and 30-second previews
- [Last.fm](https://www.last.fm) - tags and similar artists

## Privacy

Your taste profile, listening history, and metrics stay on your device. Only artist and track names, along with public 30-second previews provided by Deezer (sent to ReccoBeats for audio analysis), are transmitted to the services listed above - and only if personalized recommendations are enabled in settings.

## License

Wisp is free software licensed under the [GNU GPL version 3](https://www.gnu.org/licenses/gpl-3.0.html), provided without any warranty. It reuses code from [BitChord](URL_BITCHORD) and other projects - see [NOTICE.md](NOTICE.md).
