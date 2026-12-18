# One Melody redesign

Screen mockups for the web player, admin panel and mobile app. They use real data from the Neon
`one-melody-spring` database and real ImageKit media. Lyrics lines and a few labels are placeholders.

Style: white accent on a violet-black base (`#0B0A10` / `#15131C`), lavender `#9B8CFF` for secondary
highlights, Plus Jakarta Sans for listeners, Geist for the admin panel.

## web/ (listener website, 1440 × 900)

| File | Screen |
|---|---|
| `01-home.png` | Home: featured artist card, jump back in, shorts |
| `02-search.png` | Search results for "alka": top result, songs, artists |
| `03-your-library.png` | Your library: liked songs, user playlists, saved playlists, followed artist |
| `04-liked-songs.png` | Liked songs (12 songs) |
| `05-playlist.png` | Road Trip system playlist with its loop video in the hero |
| `06-artist.png` | Artist page: Alka Yagnik |
| `07-now-playing-lyrics.png` | Synced lyrics (same style as the live site) with the More menu open |
| `08-shorts.png` | Shorts player: details, like and share on the video (sample content) |
| `09-full-video.png` | Full-screen video player |
| `10-full-video-settings.png` | Full-screen video player with the settings menu open |
| `11-home-scrolled.png` | Home scrolled down: search stays on top, shorts, artists, made for you |

## admin/ (admin panel, 1440 × 900)

| File | Screen |
|---|---|
| `01-dashboard.png` | Catalog overview, recent uploads, most streamed |
| `02-songs.png` | Songs table with genre filters and canvas status |
| `03-upload-jobs.png` | Upload jobs: ingestion / cascade delete, stage bars, timings |
| `04-artists.png` | Artists: cards, bio warnings, followers chart |
| `05-playlists.png` | Playlists Studio with the Road Trip teaser |
| `06-shorts.png` | Shorts moderation (empty state) |
| `07-users.png` | Users: sign-ups by month, roles (emails hidden) |
| `08-catalog-health.png` | Catalog health: issues, bulk retry and re-index |

## mobile/ (Expo app, 390 × 844)

| File | Screen |
|---|---|
| `01-home.png` | Home: logo and profile, featured artist card, jump back in, shorts |
| `02-now-playing.png` | Player with the canvas video full-screen in the background |
| `03-now-playing-details.png` | Player scrolled down: lyrics preview, about the artist, about the track |
| `04-search.png` | Search with artists, recent songs, genres |
| `05-artist.png` | Artist page |
| `06-playlist.png` | Playlist with its loop video |
| `07-shorts.png` | Shorts feed: details, like and share on the video (sample content) |
| `08-home-scrolled.png` | Home scrolled down: logo bar stays on top, shorts, artists, made for you |

## source/

HTML for every screen plus the media it uses. Open any `.html` file in a browser to see the canvas
and playlist videos playing. `build_mockups.py` regenerates the HTML:

```bash
python3 design/source/build_mockups.py design/source
```
