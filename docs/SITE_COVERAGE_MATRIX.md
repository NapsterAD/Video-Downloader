# Audio & Video Sites — Parsing Coverage Matrix

Source: `audio_video_sites.xlsx` — sheet **All Sites** (281 rows). `—` = not tested yet, not a failure. ✅ = formats parsed and a download completed on device.

- ✅ parsed + downloaded on the test device
- ⚠️ parsed, download partial
- ❌ no formats (browser fallback)
- ⛔ not testable without DRM/login/live/geo
- — pending

> One public sample URL per site; a ❌ can reflect a dead/geo sample URL, not necessarily the whole site.

| # | Media | Category | Site / Platform | Rating | Region | Parsing | Evidence / reason |
|---:|---|---|---|---|---|---|---|
| 1 | Video | General video sharing | YouTube | General | Global | ✅ | Shorts + long-form MP4 downloaded (3.1 / 13.1 / 62.5 MB) |
| 2 | Video | General video sharing | Vimeo | General | Global | ⚠️ | Browser fallback; HLS sniffed but video-only (separate audio unavailable) |
| 3 | Video | General video sharing | Dailymotion | General | Global | ✅ | Adaptive HLS downloaded (16.0 MB) |
| 4 | Video | General video sharing | Rumble | General | Global | ✅ | Browser sniffer; MP4 downloaded (18.5 MB) |
| 5 | Video | General video sharing | Odysee | General | Global | — | pending |
| 6 | Video | General video sharing | Bitchute | General | Global | ❌ | Browser fallback on public sample URL (No formats) |
| 7 | Video | General video sharing | Veoh | General | Global | — | pending |
| 8 | Video | General video sharing | Metacafe | General | Global | — | pending |
| 9 | Video | General video sharing | Bilibili | General | China | — | pending |
| 10 | Video | General video sharing | Niconico | General | Japan | — | pending |
| 11 | Video | General video sharing | Youku | General | China | — | pending |
| 12 | Video | General video sharing | iQIYI | General | China | — | pending |
| 13 | Video | General video sharing | Tencent Video | General | China | — | pending |
| 14 | Video | General video sharing | VK Video | General | Russia | — | pending |
| 15 | Video | General video sharing | Rutube | General | Russia | ❌ | Browser fallback on public sample URL (No formats) |
| 16 | Video | Short-form & social | TikTok | General | Global | ❌ | Browser fallback on public sample URL (No formats) |
| 17 | Video | Short-form & social | Instagram Reels | General | Global | — | pending |
| 18 | Video | Short-form & social | Facebook Watch | General | Global | — | pending |
| 19 | Video | Short-form & social | Snapchat Spotlight | General | Global | — | pending |
| 20 | Video | Short-form & social | X (Twitter) Video | General | Global | — | pending |
| 21 | Video | Short-form & social | Likee | General | Global | — | pending |
| 22 | Video | Short-form & social | Kuaishou | General | China | — | pending |
| 23 | Video | Short-form & social | Douyin | General | China | — | pending |
| 24 | Video | Short-form & social | Moj | General | India | — | pending |
| 25 | Video | Short-form & social | Josh | General | India | — | pending |
| 26 | Video | Short-form & social | Chingari | General | India | — | pending |
| 27 | Video | Short-form & social | ShareChat | General | India | — | pending |
| 28 | Video | Short-form & social | Pinterest | General | Global | — | pending |
| 29 | Video | Short-form & social | Reddit Video | General | Global | ❌ | Browser fallback on public sample URL (No formats) |
| 30 | Video | Short-form & social | Tumblr | General | Global | — | pending |
| 31 | Video | Short-form & social | Threads | General | Global | — | pending |
| 32 | Video | Short-form & social | LinkedIn Video | General | Global | — | pending |
| 33 | Video | Live streaming | Twitch | General | Global | — | pending |
| 34 | Video | Live streaming | Kick | General | Global | — | pending |
| 35 | Video | Live streaming | YouTube Live | General | Global | — | pending |
| 36 | Video | Live streaming | Facebook Live | General | Global | — | pending |
| 37 | Video | Live streaming | Trovo | General | Global | — | pending |
| 38 | Video | Live streaming | DLive | General | Global | — | pending |
| 39 | Video | Live streaming | Caffeine | General | Global | — | pending |
| 40 | Video | Live streaming | Bigo Live | General | Global | — | pending |
| 41 | Video | Live streaming | Loco | General | India | — | pending |
| 42 | Video | Subscription streaming (SVOD) | Netflix | General | Global | ⛔ | DRM / paywall |
| 43 | Video | Subscription streaming (SVOD) | Amazon Prime Video | General | Global | ⛔ | DRM / paywall |
| 44 | Video | Subscription streaming (SVOD) | Disney+ | General | Global | ⛔ | DRM / paywall |
| 45 | Video | Subscription streaming (SVOD) | Disney+ Hotstar / JioHotstar | General | India | ⛔ | DRM / paywall |
| 46 | Video | Subscription streaming (SVOD) | Max (HBO) | General | Global | ⛔ | DRM / paywall |
| 47 | Video | Subscription streaming (SVOD) | Hulu | General | US | ⛔ | DRM / paywall |
| 48 | Video | Subscription streaming (SVOD) | Apple TV+ | General | Global | ⛔ | DRM / paywall |
| 49 | Video | Subscription streaming (SVOD) | Paramount+ | General | Global | ⛔ | DRM / paywall |
| 50 | Video | Subscription streaming (SVOD) | Peacock | General | US | ⛔ | DRM / paywall |
| 51 | Video | Subscription streaming (SVOD) | Crunchyroll | General | Global | ⛔ | DRM / paywall |
| 52 | Video | Subscription streaming (SVOD) | Funimation | General | Global | ⛔ | DRM / paywall |
| 53 | Video | Subscription streaming (SVOD) | MUBI | General | Global | ⛔ | DRM / paywall |
| 54 | Video | Subscription streaming (SVOD) | Criterion Channel | General | Global | ⛔ | DRM / paywall |
| 55 | Video | Subscription streaming (SVOD) | Shudder | General | Global | ⛔ | DRM / paywall |
| 56 | Video | Subscription streaming (SVOD) | Discovery+ | General | Global | ⛔ | DRM / paywall |
| 57 | Video | Subscription streaming (SVOD) | Viki | General | Global | ⛔ | DRM / paywall |
| 58 | Video | Subscription streaming (SVOD) | WeTV | General | Global | ⛔ | DRM / paywall |
| 59 | Video | Subscription streaming (SVOD) | iQIYI | General | Global | ⛔ | DRM / paywall |
| 60 | Video | Subscription streaming (SVOD) | Viu | General | Global | ⛔ | DRM / paywall |
| 61 | Video | India-focused OTT | JioCinema / JioHotstar | General | India | ⛔ | DRM / paywall |
| 62 | Video | India-focused OTT | SonyLIV | General | India | ⛔ | DRM / paywall |
| 63 | Video | India-focused OTT | ZEE5 | General | India | ⛔ | DRM / paywall |
| 64 | Video | India-focused OTT | Voot | General | India | ⛔ | DRM / paywall |
| 65 | Video | India-focused OTT | MX Player | General | India | ⛔ | DRM / paywall |
| 66 | Video | India-focused OTT | Hoichoi | General | India | ⛔ | DRM / paywall |
| 67 | Video | India-focused OTT | Aha | General | India | ⛔ | DRM / paywall |
| 68 | Video | India-focused OTT | Sun NXT | General | India | ⛔ | DRM / paywall |
| 69 | Video | India-focused OTT | Eros Now | General | India | ⛔ | DRM / paywall |
| 70 | Video | India-focused OTT | Lionsgate Play | General | India | ⛔ | DRM / paywall |
| 71 | Video | India-focused OTT | Hungama | General | India | ⛔ | DRM / paywall |
| 72 | Video | India-focused OTT | Airtel Xstream | General | India | ⛔ | DRM / paywall |
| 73 | Video | India-focused OTT | Discovery+ India | General | India | ⛔ | DRM / paywall |
| 74 | Video | Free ad-supported (FAST/AVOD) | Tubi | General | Mostly US | — | pending |
| 75 | Video | Free ad-supported (FAST/AVOD) | Pluto TV | General | Mostly US | — | pending |
| 76 | Video | Free ad-supported (FAST/AVOD) | Freevee | General | US | — | pending |
| 77 | Video | Free ad-supported (FAST/AVOD) | Roku Channel | General | Mostly US | — | pending |
| 78 | Video | Free ad-supported (FAST/AVOD) | Crackle | General | Mostly US | — | pending |
| 79 | Video | Free ad-supported (FAST/AVOD) | Plex | General | Mostly US | — | pending |
| 80 | Video | Free ad-supported (FAST/AVOD) | Samsung TV Plus | General | Mostly US | — | pending |
| 81 | Video | Free ad-supported (FAST/AVOD) | Xumo | General | Mostly US | — | pending |
| 82 | Video | Education & talks | Coursera | General | Global | — | pending |
| 83 | Video | Education & talks | Udemy | General | Global | — | pending |
| 84 | Video | Education & talks | Khan Academy | General | Global | — | pending |
| 85 | Video | Education & talks | edX | General | Global | — | pending |
| 86 | Video | Education & talks | TED | General | Global | ✅ | Browser sniffer; MP4 downloaded (94.9 MB) |
| 87 | Video | Education & talks | Skillshare | General | Global | — | pending |
| 88 | Video | Education & talks | LinkedIn Learning | General | Global | — | pending |
| 89 | Video | Education & talks | Udacity | General | Global | — | pending |
| 90 | Video | Education & talks | NPTEL | General | India | — | pending |
| 91 | Video | Education & talks | Unacademy | General | India | — | pending |
| 92 | Video | Education & talks | PhysicsWallah | General | India | — | pending |
| 93 | Video | Documentaries, news & sports | CuriosityStream | General | Global | — | pending |
| 94 | Video | Documentaries, news & sports | Nebula | General | Global | — | pending |
| 95 | Video | Documentaries, news & sports | DAZN | General | Global | — | pending |
| 96 | Video | Documentaries, news & sports | ESPN+ | General | Global | — | pending |
| 97 | Video | Documentaries, news & sports | Fox Sports | General | Global | — | pending |
| 98 | Video | Documentaries, news & sports | BBC iPlayer | General | UK | — | pending |
| 99 | Video | Documentaries, news & sports | ITV Hub | General | UK | — | pending |
| 100 | Video | Documentaries, news & sports | Al Jazeera | General | Global | — | pending |
| 101 | Video | Documentaries, news & sports | Vevo | General | Global | — | pending |
| 102 | Audio | Music streaming | Spotify | General | Global | ✅ | YouTube-match audio downloaded (2.6 MB); no DRM bypass |
| 103 | Audio | Music streaming | Apple Music | General | Global | — | pending |
| 104 | Audio | Music streaming | YouTube Music | General | Global | ✅ | 480p MP4 downloaded (2.0 MB) |
| 105 | Audio | Music streaming | Amazon Music | General | Global | — | pending |
| 106 | Audio | Music streaming | Tidal | General | Global | — | pending |
| 107 | Audio | Music streaming | Deezer | General | Global | — | pending |
| 108 | Audio | Music streaming | Qobuz | General | Global | — | pending |
| 109 | Audio | Music streaming | Pandora | General | Global | — | pending |
| 110 | Audio | Music streaming | SoundCloud | General | Global | ❌ | Browser fallback on public sample URL (No formats) |
| 111 | Audio | Music streaming | Bandcamp | General | Global | ❌ | Browser fallback on public sample URL (No formats) |
| 112 | Audio | Music streaming | Napster | General | Global | — | pending |
| 113 | Audio | Music streaming | iHeartRadio | General | Global | — | pending |
| 114 | Audio | Music streaming | Audiomack | General | Global | — | pending |
| 115 | Audio | Music streaming | Last.fm | General | Global | — | pending |
| 116 | Audio | Music streaming | Mixcloud | General | Global | ❌ | Browser fallback on public sample URL (No formats) |
| 117 | Audio | Music streaming | Jamendo | General | Global | ❌ | Browser fallback on public sample URL (No formats) |
| 118 | Audio | India-focused music | JioSaavn | General | India | — | pending |
| 119 | Audio | India-focused music | Gaana | General | India | — | pending |
| 120 | Audio | India-focused music | Wynk Music | General | India | — | pending |
| 121 | Audio | India-focused music | Hungama Music | General | India | — | pending |
| 122 | Audio | India-focused music | Resso | General | India | — | pending |
| 123 | Audio | India-focused music | Anghami | General | MENA | — | pending |
| 124 | Audio | Podcasts | Spotify Podcasts | General | Global | — | pending |
| 125 | Audio | Podcasts | Apple Podcasts | General | Global | — | pending |
| 126 | Audio | Podcasts | Google Podcasts | General | Global | — | pending |
| 127 | Audio | Podcasts | Pocket Casts | General | Global | — | pending |
| 128 | Audio | Podcasts | Overcast | General | Global | — | pending |
| 129 | Audio | Podcasts | Castbox | General | Global | — | pending |
| 130 | Audio | Podcasts | Podbean | General | Global | — | pending |
| 131 | Audio | Podcasts | Stitcher | General | Global | — | pending |
| 132 | Audio | Podcasts | Audioboom | General | Global | — | pending |
| 133 | Audio | Podcasts | Libsyn | General | Global | — | pending |
| 134 | Audio | Podcasts | Anchor / Spotify for Podcasters | General | Global | — | pending |
| 135 | Audio | Podcasts | Acast | General | Global | — | pending |
| 136 | Audio | Audiobooks | Audible | General | Global | — | pending |
| 137 | Audio | Audiobooks | Storytel | General | Global | — | pending |
| 138 | Audio | Audiobooks | Kuku FM | General | India | — | pending |
| 139 | Audio | Audiobooks | Pocket FM | General | India | — | pending |
| 140 | Audio | Audiobooks | Libro.fm | General | Global | — | pending |
| 141 | Audio | Audiobooks | Scribd | General | Global | — | pending |
| 142 | Audio | Audiobooks | Google Play Books | General | Global | — | pending |
| 143 | Audio | Audiobooks | Librivox | General | Global | — | pending |
| 144 | Audio | Audiobooks | Kobo | General | Global | — | pending |
| 145 | Audio | Audiobooks | Spotify Audiobooks | General | Global | — | pending |
| 146 | Audio | Audiobooks | Everand | General | Global | — | pending |
| 147 | Audio | Radio | TuneIn | General | Global | — | pending |
| 148 | Audio | Radio | Radio Garden | General | Global | — | pending |
| 149 | Audio | Radio | Radio.com | General | Global | — | pending |
| 150 | Audio | Radio | SiriusXM | General | Global | — | pending |
| 151 | Audio | Radio | Radio Mirchi | General | India | — | pending |
| 152 | Audio | Radio | Gaana Radio | General | India | — | pending |
| 153 | Audio | Radio | AIR (All India Radio) via Prasar Bharati | General | India | — | pending |
| 154 | Audio | Royalty-free & sample libraries | Freesound | General | Global | — | pending |
| 155 | Audio | Royalty-free & sample libraries | Free Music Archive | General | Global | — | pending |
| 156 | Audio | Royalty-free & sample libraries | Epidemic Sound | General | Global | — | pending |
| 157 | Audio | Royalty-free & sample libraries | Artlist | General | Global | — | pending |
| 158 | Audio | Royalty-free & sample libraries | Pixabay Music | General | Global | — | pending |
| 159 | Audio | Royalty-free & sample libraries | YouTube Audio Library | General | Global | — | pending |
| 160 | Audio | Royalty-free & sample libraries | Incompetech | General | Global | — | pending |
| 161 | Audio | Royalty-free & sample libraries | ccMixter | General | Global | — | pending |
| 162 | Video | Free tube sites | Pornhub | 18+ | Global | ✅ | 240p HLS downloaded (58.5 MB) |
| 163 | Video | Free tube sites | XVideos | 18+ | Global | ✅ | Original MP4 downloaded (62.7 MB) |
| 164 | Video | Free tube sites | XNXX | 18+ | Global | ✅ | Original MP4 downloaded (25.8 MB) |
| 165 | Video | Free tube sites | xHamster | 18+ | Global | ✅ | 480p MP4 downloaded (57.9 MB) |
| 166 | Video | Free tube sites | YouPorn | 18+ | Global | ❌ | Browser fallback on public sample URL (No formats) |
| 167 | Video | Free tube sites | RedTube | 18+ | Global | ❌ | Browser fallback on public sample URL (No formats) |
| 168 | Video | Free tube sites | Tube8 | 18+ | Global | — | pending |
| 169 | Video | Free tube sites | SpankBang | 18+ | Global | ❌ | Browser fallback on public sample URL (No formats) |
| 170 | Video | Free tube sites | Eporner | 18+ | Global | ✅ | Player-XHR handler; 240p downloaded (43.3 MB) |
| 171 | Video | Free tube sites | Beeg | 18+ | Global | ❌ | Browser fallback on public sample URL (No formats) |
| 172 | Video | Free tube sites | Tnaflix | 18+ | Global | — | pending |
| 173 | Video | Free tube sites | Porntrex | 18+ | Global | — | pending |
| 174 | Video | Free tube sites | HQPorner | 18+ | Global | — | pending |
| 175 | Video | Free tube sites | Txxx | 18+ | Global | ❌ | Browser fallback on public sample URL (No formats) |
| 176 | Video | Free tube sites | PornOne | 18+ | Global | — | pending |
| 177 | Video | Free tube sites | DrTuber | 18+ | Global | — | pending |
| 178 | Video | Free tube sites | Nuvid | 18+ | Global | — | pending |
| 179 | Video | Free tube sites | Sunporno | 18+ | Global | — | pending |
| 180 | Video | Free tube sites | HClips | 18+ | Global | — | pending |
| 181 | Video | Studio / paid networks | Brazzers | 18+ | Global | ⛔ | DRM / paywall |
| 182 | Video | Studio / paid networks | Reality Kings | 18+ | Global | ⛔ | DRM / paywall |
| 183 | Video | Studio / paid networks | Naughty America | 18+ | Global | ⛔ | DRM / paywall |
| 184 | Video | Studio / paid networks | Bang Bros | 18+ | Global | ⛔ | DRM / paywall |
| 185 | Video | Studio / paid networks | Mofos | 18+ | Global | ⛔ | DRM / paywall |
| 186 | Video | Studio / paid networks | Digital Playground | 18+ | Global | ⛔ | DRM / paywall |
| 187 | Video | Studio / paid networks | Vixen Media Group (Vixen, Blacked, Tushy, Deeper) | 18+ | Global | ⛔ | DRM / paywall |
| 188 | Video | Studio / paid networks | Evil Angel | 18+ | Global | ⛔ | DRM / paywall |
| 189 | Video | Studio / paid networks | Kink | 18+ | Global | ⛔ | DRM / paywall |
| 190 | Video | Studio / paid networks | Nubiles | 18+ | Global | ⛔ | DRM / paywall |
| 191 | Video | Studio / paid networks | Girlsway | 18+ | Global | ⛔ | DRM / paywall |
| 192 | Video | Studio / paid networks | Team Skeet | 18+ | Global | ⛔ | DRM / paywall |
| 193 | Video | Studio / paid networks | Wicked Pictures | 18+ | Global | ⛔ | DRM / paywall |
| 194 | Video | Studio / paid networks | Private | 18+ | Global | ⛔ | DRM / paywall |
| 195 | Video | Studio / paid networks | Adult Time | 18+ | Global | ⛔ | DRM / paywall |
| 196 | Video | Studio / paid networks | Jules Jordan Video | 18+ | Global | ⛔ | DRM / paywall |
| 197 | Video | Studio / paid networks | Playboy Plus | 18+ | Global | ⛔ | DRM / paywall |
| 198 | Video | Studio / paid networks | Penthouse | 18+ | Global | ⛔ | DRM / paywall |
| 199 | Video | Studio / paid networks | Hustler | 18+ | Global | ⛔ | DRM / paywall |
| 200 | Video | Studio / paid networks | Met-Art | 18+ | Global | ⛔ | DRM / paywall |
| 201 | Video | Creator & fan platforms | OnlyFans | 18+ | Global | ⛔ | Login / paywall |
| 202 | Video | Creator & fan platforms | Fansly | 18+ | Global | ⛔ | Login / paywall |
| 203 | Video | Creator & fan platforms | Fanvue | 18+ | Global | ⛔ | Login / paywall |
| 204 | Video | Creator & fan platforms | ManyVids | 18+ | Global | ⛔ | Login / paywall |
| 205 | Video | Creator & fan platforms | Clips4Sale | 18+ | Global | ⛔ | Login / paywall |
| 206 | Video | Creator & fan platforms | iWantClips | 18+ | Global | ⛔ | Login / paywall |
| 207 | Video | Creator & fan platforms | Pornhub Model Program | 18+ | Global | ⛔ | Login / paywall |
| 208 | Video | Creator & fan platforms | LoyalFans | 18+ | Global | ⛔ | Login / paywall |
| 209 | Video | Creator & fan platforms | JustFor.Fans | 18+ | Global | ⛔ | Login / paywall |
| 210 | Video | Creator & fan platforms | FanCentro | 18+ | Global | ⛔ | Login / paywall |
| 211 | Video | Creator & fan platforms | AVN Stars | 18+ | Global | ⛔ | Login / paywall |
| 212 | Video | Creator & fan platforms | MyDirtyHobby | 18+ | Global | ⛔ | Login / paywall |
| 213 | Video | Creator & fan platforms | Patreon (adult creators, restricted) | 18+ | Global | ⛔ | Login / paywall |
| 214 | Video | Live cam sites | Chaturbate | 18+ | Global | ⛔ | Live / paywall |
| 215 | Video | Live cam sites | Stripchat | 18+ | Global | ⛔ | Live / paywall |
| 216 | Video | Live cam sites | LiveJasmin | 18+ | Global | ⛔ | Live / paywall |
| 217 | Video | Live cam sites | BongaCams | 18+ | Global | ⛔ | Live / paywall |
| 218 | Video | Live cam sites | CamSoda | 18+ | Global | ⛔ | Live / paywall |
| 219 | Video | Live cam sites | Cam4 | 18+ | Global | ⛔ | Live / paywall |
| 220 | Video | Live cam sites | MyFreeCams | 18+ | Global | ⛔ | Live / paywall |
| 221 | Video | Live cam sites | Flirt4Free | 18+ | Global | ⛔ | Live / paywall |
| 222 | Video | Live cam sites | Streamate | 18+ | Global | ⛔ | Live / paywall |
| 223 | Video | Live cam sites | ImLive | 18+ | Global | ⛔ | Live / paywall |
| 224 | Video | Live cam sites | Jerkmate | 18+ | Global | ⛔ | Live / paywall |
| 225 | Video | Live cam sites | Cherry.tv | 18+ | Global | ⛔ | Live / paywall |
| 226 | Video | Live cam sites | XLoveCam | 18+ | Global | ⛔ | Live / paywall |
| 227 | Video | Animated / hentai | HAnime | 18+ | Global | — | pending |
| 228 | Video | Animated / hentai | Hentai Haven | 18+ | Global | — | pending |
| 229 | Video | Animated / hentai | Nutaku | 18+ | Global | — | pending |
| 230 | Video | Animated / hentai | Fakku | 18+ | Global | — | pending |
| 231 | Video | Social platforms with NSFW sections | Reddit (NSFW subreddits) | 18+ | Global | — | pending |
| 232 | Video | Social platforms with NSFW sections | X (Twitter) | 18+ | Global | — | pending |
| 233 | Video | Social platforms with NSFW sections | Tumblr | 18+ | Global | — | pending |
| 234 | Video | Social platforms with NSFW sections | Telegram channels | 18+ | Global | — | pending |
| 235 | Video | Social platforms with NSFW sections | Discord (NSFW servers) | 18+ | Global | — | pending |
| 236 | Video | Social platforms with NSFW sections | Bluesky (adult-labelled accounts) | 18+ | Global | — | pending |
| 237 | Video | Social platforms with NSFW sections | FetLife (community) | 18+ | Global | — | pending |
| 238 | Video | India 'bold content' OTT (blocked Jul 2025) | ALTT | 18+ | India | ⛔ | Blocked in India (MIB) / geo |
| 239 | Video | India 'bold content' OTT (blocked Jul 2025) | ULLU | 18+ | India | ⛔ | Blocked in India (MIB) / geo |
| 240 | Video | India 'bold content' OTT (blocked Jul 2025) | Big Shots App | 18+ | India | ⛔ | Blocked in India (MIB) / geo |
| 241 | Video | India 'bold content' OTT (blocked Jul 2025) | Desiflix | 18+ | India | ⛔ | Blocked in India (MIB) / geo |
| 242 | Video | India 'bold content' OTT (blocked Jul 2025) | Boomex | 18+ | India | ⛔ | Blocked in India (MIB) / geo |
| 243 | Video | India 'bold content' OTT (blocked Jul 2025) | Navarasa Lite | 18+ | India | ⛔ | Blocked in India (MIB) / geo |
| 244 | Video | India 'bold content' OTT (blocked Jul 2025) | Gulab App | 18+ | India | ⛔ | Blocked in India (MIB) / geo |
| 245 | Video | India 'bold content' OTT (blocked Jul 2025) | Kangan App | 18+ | India | ⛔ | Blocked in India (MIB) / geo |
| 246 | Video | India 'bold content' OTT (blocked Jul 2025) | Bull App | 18+ | India | ⛔ | Blocked in India (MIB) / geo |
| 247 | Video | India 'bold content' OTT (blocked Jul 2025) | Jalva App | 18+ | India | ⛔ | Blocked in India (MIB) / geo |
| 248 | Video | India 'bold content' OTT (blocked Jul 2025) | Wow Entertainment | 18+ | India | ⛔ | Blocked in India (MIB) / geo |
| 249 | Video | India 'bold content' OTT (blocked Jul 2025) | Look Entertainment | 18+ | India | ⛔ | Blocked in India (MIB) / geo |
| 250 | Video | India 'bold content' OTT (blocked Jul 2025) | Hitprime | 18+ | India | ⛔ | Blocked in India (MIB) / geo |
| 251 | Video | India 'bold content' OTT (blocked Jul 2025) | Feneo | 18+ | India | ⛔ | Blocked in India (MIB) / geo |
| 252 | Video | India 'bold content' OTT (blocked Jul 2025) | ShowX | 18+ | India | ⛔ | Blocked in India (MIB) / geo |
| 253 | Video | India 'bold content' OTT (blocked Jul 2025) | Sol Talkies | 18+ | India | ⛔ | Blocked in India (MIB) / geo |
| 254 | Video | India 'bold content' OTT (blocked Jul 2025) | Adda TV | 18+ | India | ⛔ | Blocked in India (MIB) / geo |
| 255 | Video | India 'bold content' OTT (blocked Jul 2025) | HotX VIP | 18+ | India | ⛔ | Blocked in India (MIB) / geo |
| 256 | Video | India 'bold content' OTT (blocked Jul 2025) | Hulchul App | 18+ | India | ⛔ | Blocked in India (MIB) / geo |
| 257 | Video | India 'bold content' OTT (blocked Jul 2025) | MoodX | 18+ | India | ⛔ | Blocked in India (MIB) / geo |
| 258 | Video | India 'bold content' OTT (blocked Jul 2025) | NeonX VIP | 18+ | India | ⛔ | Blocked in India (MIB) / geo |
| 259 | Video | India 'bold content' OTT (blocked Jul 2025) | Fugi | 18+ | India | ⛔ | Blocked in India (MIB) / geo |
| 260 | Video | India 'bold content' OTT (blocked Jul 2025) | Mojflix | 18+ | India | ⛔ | Blocked in India (MIB) / geo |
| 261 | Video | India 'bold content' OTT (blocked Jul 2025) | Triflicks | 18+ | India | ⛔ | Blocked in India (MIB) / geo |
| 262 | Video | India 'bold content' OTT (blocked Jul 2025) | ShowHit | 18+ | India | ⛔ | Blocked in India (MIB) / geo |
| 263 | Video | India 'bold content' OTT (other, status unverified) | Kooku | 18+ | India | — | pending |
| 264 | Video | India 'bold content' OTT (other, status unverified) | Hotshots | 18+ | India | — | pending |
| 265 | Video | India 'bold content' OTT (other, status unverified) | Nuefliks | 18+ | India | — | pending |
| 266 | Video | India 'bold content' OTT (other, status unverified) | Cineprime | 18+ | India | — | pending |
| 267 | Video | India 'bold content' OTT (other, status unverified) | Primeshots | 18+ | India | — | pending |
| 268 | Video | India 'bold content' OTT (other, status unverified) | Fliz Movies | 18+ | India | — | pending |
| 269 | Video | India 'bold content' OTT (other, status unverified) | Rabbit Movies | 18+ | India | — | pending |
| 270 | Video | India 'bold content' OTT (other, status unverified) | Besharams | 18+ | India | — | pending |
| 271 | Video | India 'bold content' OTT (other, status unverified) | Gupchup | 18+ | India | — | pending |
| 272 | Video | India 'bold content' OTT (other, status unverified) | Chikooflix | 18+ | India | — | pending |
| 273 | Audio | Erotic audio apps | Dipsea | 18+ | Global | ⛔ | Subscription / DRM |
| 274 | Audio | Erotic audio apps | Quinn | 18+ | Global | ⛔ | Subscription / DRM |
| 275 | Audio | Erotic audio apps | Ferly | 18+ | Global | ⛔ | Subscription / DRM |
| 276 | Audio | Erotic audio apps | Emjoy | 18+ | Global | ⛔ | Subscription / DRM |
| 277 | Audio | Erotic audio apps | Beducated | 18+ | Global | ⛔ | Subscription / DRM |
| 278 | Audio | Erotic audio apps | Audible (romance & erotica section) | 18+ | Global | ⛔ | Subscription / DRM |
| 279 | Audio | Community audio | Reddit r/gonewildaudio | 18+ | Global | — | pending |
| 280 | Audio | Community audio | Patreon & Fansly audio creators | 18+ | Global | — | pending |
| 281 | Audio | Community audio | Literotica (text, some audio) | 18+ | Global | — | pending |

## Summary

- Total: **281**
- ✅ **11**  |  ⚠️ **1**  |  ❌ **13**  |  ⛔ **109**  |  — **147**

## Verified downloads

- YouTube, YouTube Music, Dailymotion, Spotify (YouTube match), Pornhub, XVideos, xHamster, XNXX, Eporner, Rumble, TED.
- Eporner: player XHR JSON (hash → base36 → signed MP4). Spotify: no DRM bypass; YouTube match + 30 s preview fallback.
- Vimeo: video-only HLS; download correctly blocked.
- Failed with public sample URLs: YouPorn, RedTube, SpankBang, SoundCloud, TikTok, Reddit, Bitchute, Bandcamp, Mixcloud, Jamendo, Rutube, TXXX, Beeg — live URLs may still work.
- 147 pending: the xlsx has site names only, no video URLs.