# Cover sources for Tiggidy Taggidy: evaluation

Researched 2026-12-05. Every fact carries the URL it was read from, all read on 2026-12-05 unless marked otherwise. "Not found" means I looked and did not find it. "Not read" means the official page refused automated reading, so the fact comes only from a search-engine excerpt or a secondary source. A human should open those pages in a browser before the owner decides.

The question for each source: may a free GPL app on the owner's phone download a cover and embed it permanently in the owner's own audio file, with no server of ours, the key (if any) shipped in a public APK and public source?

## Summary table

| Source | Access | Key | Max size | Terms verdict | F-Droid flag (my reading, see end) |
|---|---|---|---|---|---|
| Cover Art Archive | Official open API | None (User-Agent for MusicBrainz) | Original upload; thumbnails 250/500/1200 | **Usable** (no licence on images; "use at your own risk") | None expected (open service, CC0 core data) |
| Deezer | Public JSON API answers without a key | None for public endpoints; new app sign-ups for individuals stopped (Oct 2025) | 1000x1000 (`cover_xl`) | **Not usable**: terms forbid "any local copy of any Content" | NonFreeNet if used |
| Apple iTunes Search API | Official, keyless | None | Documented 60/100 px; URL can be rewritten to 1200x1200 (undocumented) | **Not usable**: album art "only to promote store content" | NonFreeNet if used |
| Discogs | Official API | Per-user token or app key/secret; images need auth (secondary source) | Not confirmed | **Not usable as far as can be read**: release images are "Restricted Data" (official page not readable by tools) | NonFreeNet if used |
| Spotify Web API | Official, OAuth | Client ID + secret; dev mode needs a Premium owner, max 5 users | Not checked | **Not usable**: no indefinite storage; only temporary caching of cover art | NonFreeNet + NonFreeDep risk |
| Last.fm | Official API | Key; Pro account required | Not checked | **Not usable**: licence "excludes all images, artwork" | NonFreeNet if used |
| fanart.tv | Official API | Project key (app) + optional personal key (user) | Original upload; album cover size not found | **Usable with conditions, unverified**: official terms not readable by tools; commercial use needs consent; must tell users | NonFreeNet likely |
| TheAudioDB | Official API (v1 key in URL) | Free test key "123" (no app-store publishing); Premium $8/month per user | Album thumb 700x700 | **Usable only with a user-paid Premium key**, below the size target | NonFreeNet likely |
| Bandcamp | No catalogue API (API is for labels/merch partners only) | n/a | n/a | **Not usable**: Acceptable Use Policy forbids scraping | n/a |
| MusicBrainz URL relationships | Through the MusicBrainz API | None | n/a | "cover art link" type is deprecated; other links (Amazon ASIN, Discogs, streaming) only point to sources whose own terms apply | n/a |
| Amazon (Creators API, formerly PA-API 5) | Official, affiliate-only | Associates account with qualifying sales | Not checked | **Not usable**: affiliate account with sales; images cached 1 day | NonFreeNet if used |
| Qobuz | Official API by request | App ID + secret, "shall not in any circumstance be shared" | Not checked | **Not usable**: the secret cannot ship in an open APK; content only for Qobuz users | NonFreeNet if used |
| TIDAL | Official API | Client ID + secret, TIDAL login | Not checked | **Not usable**: temporary caching only; no "permanent copies" | NonFreeNet if used |
| YouTube Music | No official API (ytmusicapi is unofficial) | n/a | n/a | **Not usable** | n/a |
| Wikipedia (beets source) | Wikipedia/DBpedia | None | "Low-resolution" by policy | **Not usable**: non-free covers allowed "only in articles" | n/a |
| COV (covers.musichoarders.xyz) | Web site; internal API "not condoned" | None | Varies | **Not usable for automation**; a manual "open in web view" pick is allowed with attribution | NonFreeNet possible |

Bottom line: only the Cover Art Archive is clearly usable as it stands. fanart.tv and TheAudioDB are the only other candidates, and both have open questions (see their sections).

---

## 1. Cover Art Archive (CAA)

- **Terms.** No licence is given for the images. On coverartarchive.org: "All images are copyrighted by their respective copyright owners." (https://coverartarchive.org/). On the MusicBrainz page: "Use the images at your own risk." and "Be respectful of the rights of the artists and labels." (https://musicbrainz.org/doc/Cover_Art_Archive). There is no rule against downloading, caching or embedding. Storage is governed by the Internet Archive's terms (http://archive.org/about/terms.php, linked from the MusicBrainz page; not read).
- **Access.** Open API, no key. The API page says: "There are currently no rate limiting rules in place." Yet several endpoints document a 503 response for exceeding a rate limit, so the page contradicts itself (https://musicbrainz.org/doc/Cover_Art_Archive/API). The CAA page has no User-Agent rule. The MusicBrainz web service (needed for matching) requires a User-Agent of the form "Application name/<version> ( contact-url )" and allows on average 1 request per second per source IP (https://musicbrainz.org/doc/MusicBrainz_API/Rate_Limiting).
- **Pictures.** `/release/{mbid}/front` returns the original upload. Thumbnails: "The current supported thumbnail sizes are 250px, 500px, and 1200px." `/release-group/{mbid}/front[-250|-500|-1200]` (https://musicbrainz.org/doc/Cover_Art_Archive/API). Observed today: `front-1200` for a famous example album redirects to archive.org and returns `image/jpeg`, 67,851 bytes. Originals can be very large: beets warns that "high_resolution" art can exceed 20 MB (https://beets.readthedocs.io/en/stable/plugins/fetchart.html).
- **Matching.** MusicBrainz search by `barcode`, `artist`, release title, or release-group title (https://musicbrainz.org/doc/MusicBrainz_API/Search), then CAA by release MBID, with release-group MBID as a fallback.
- **Maintenance.** The service is alive. Planned downtime for the 2026-05-11 schema change included the CAA (https://blog.metabrainz.org/). An Internet Archive datacenter power outage took services offline in August 2026 (https://blog.archive.org/2026/08/17/service-restored-from-overnight-power-outage/; known from a search excerpt, not read).
- **Verdict: usable.** It is the only source with no rule against embedding.

## 2. Deezer API

- **Terms** (https://developers.deezer.com/termsofuse, "Last updated: 27 October 2026"):
  - III(4): "The Developer is not authorised either to make any local copy of any Content available through the Services".
  - III(2): "The Developer shall not combine any Content with visual or audiovisual images."
  - VI: the "packaging visuals of the Content" are owned by Deezer or its right holders.
  - III(1): use must be "private, personal and non-commercial".
  - II(c): credentials "must not share, sell, sublicense or transfer them to any third party."
- **Access.** Public endpoints answered today without a key (`api.deezer.com/search/album`, `/album/upc:<upc>`). On Oct 19, 2025 a Deezer Community Manager said Deezer stopped new API access for private individuals because of "Too many abuses and misappropriations of the possibilities offered by our API" (https://en.deezercommunity.com/features-feedback-44/api-auth-impossible-80857). Official rate limit: not found. Third parties cite 50 requests per 5 seconds, unverified.
- **Pictures.** Observed today: `cover_small` 56, `cover_medium` 250, `cover_big` 500, `cover_xl` 1000x1000 JPEG.
- **Matching.** Text search (`artist:"…" album:"…"`); UPC lookup `/album/upc:…` (observed, HTTP 200).
- **Verdict: not usable.** Embedding a cover is a local copy, which the terms forbid. This answers the 2026-11-28 note that Deezer's cover terms were "not found".

## 3. Apple iTunes Search API

- **Terms** (https://performance-partners.apple.com/search-api, read with curl because WebFetch could not resolve the host):
  - "Developers may use promotional content in the API, including previews of songs, music videos, album art and App icons only to promote store content and not for entertainment purposes."
  - The Legal section requires Promo Content to be "placed only on pages that promote the content on which the Promo Content is based", "proximate to a 'Download on iTunes' … badge", and "not used for independent entertainment value apart from its promotional purpose."
  - The archived copy says the same (https://developer.apple.com/library/archive/documentation/AudioVideo/Conceptual/iTuneSearchAPI/index.html, updated 2017-09-19).
- **Access.** No key. "The Search API is limited to approximately 20 calls per minute (subject to change)."
- **Pictures.** Documented sizes are only `artworkUrl60` and `artworkUrl100`. Observed today: rewriting the URL suffix to `1200x1200bb.jpg` returns a 1200 px JPEG (279,942 bytes). This is undocumented.
- **Matching.** Text search; documented UPC lookup `https://itunes.apple.com/lookup?upc=…`.
- **Verdict: not usable.** Embedding a cover is not promotion of the store. This confirms the 2026-11-28 note.

## 4. Discogs API

- **Official pages refuse automated reading** (HTTP 403 for www.discogs.com/developers and the terms at support.discogs.com/hc/en-us/articles/360009334593). A browser-like User-Agent would have been a workaround; it was denied and I did not pursue it. **A human should read the terms.**
- **Terms, from search-engine excerpts of the official terms page (not read):**
  - Content is split into CC0 Data and "Restricted Data". "Release Images" are defined as images depicting the release used in the catalogue and Marketplace.
  - Restricted Data comes with a "limited, personal, non-sublicensable, non-transferable, non-exclusive, revocable license".
  - Forbidden: "Transfer Restricted Data to any third party" and "Use Restricted Data for any commercial purposes".
  - Unverified secondary reports mention a 6-hour freshness rule for restricted data (https://github.com/johnzastrow/myvinyl/issues/18). Another project chose to take covers only from the CAA and "never Discogs" (https://github.com/isstiaung/nalanda/pull/104).
- **Access.**
  - From an OpenAPI mirror of the docs: "Requests are throttled by the server by source IP to 60 per minute for authenticated requests"; "Your application must provide a User-Agent string"; image URLs "are signed URLs" (https://repo.rock-n-code.com/rock-n-code/discogs-service/raw/tag/v0.6.0/Sources/DiscogsService/openapi.yaml).
  - Secondary source: 25 requests per minute without credentials and "no image URLs"; images "need authentication" (https://sonovault.now/resources/discogs-api-alternative, values as of 2026-09-25).
  - Taggers use a user token: OneTagger has a "How to obtain Discogs token" guide (https://onetagger.github.io/). Mp3tag reportedly injects credentials through a proxy on its own server (forum excerpt via search, not read).
- **Pictures.** Not confirmed.
- **Matching.** `/database/search` with `barcode`, `release_title`, `artist`, `type` (OpenAPI mirror above). MusicBrainz releases link to Discogs (https://musicbrainz.org/relationships/release-url).
- **Verdict: not usable as far as can be read.** Release images are restricted data under a personal, revocable licence, and we would need our own server or a per-user token. Confirms the 2026-11-28 note.

## 5. Spotify Web API

- **Terms** (https://developer.spotify.com/terms, version 10, effective 15 May 2025):
  - "Do not store Spotify Content indefinitely."
  - Caching "limited to the temporary caching of: metadata and cover art".
  - "Do not locally cache any Spotify Content, except as strictly necessary".
  - Security codes must be "embedded in your SDA … in a secure manner not accessible by third parties".
- **Design rules** (https://developer.spotify.com/documentation/design): "Artwork must be kept in its original form"; metadata including artwork "must always link back to the Spotify Service"; "you must always attribute content from Spotify with the logo."
- **Access** (https://developer.spotify.com/documentation/web-api/concepts/quota-modes):
  - Development mode: "Up to 5 authenticated Spotify users"; "The app owner must have a Spotify Premium account".
  - Extended quota: "Spotify only accepts applications from organizations (not individuals)", "at least 250k MAUs".
  - From 2026-02-11, new development-mode client IDs need Premium, one per developer, five users (https://developer.spotify.com/blog/2026-02-06-update-on-developer-access-and-platform-security; search excerpt, not read).
- **Verdict: not usable.** A permanent embedded copy breaks the storage rule, and the client secret cannot be kept secret in an open APK.

## 6. Last.fm API (album.getInfo)

- **Terms** (https://www.last.fm/api/tos, read with curl; no date on the page):
  - "the licence granted under this Agreement excludes all images, artwork, audio recordings and audiovisual content, even where such materials, or links to them, are returned by or otherwise accessible through the API."
  - "You must not use, download, cache, reproduce, display, distribute or otherwise exploit any images, artwork … made available through the API, including by embedding or linking directly to such materials in your application."
  - A Pro account is required: "If you wish to access and use the API and Last.fm Data, other than for scrobbling, then you are required to have an active Pro account."
  - Limits: "two requests per second … and no more than 50,000 requests per calendar month".
- **Verdict: not usable.** The terms exclude images in plain words.

## 7. fanart.tv

- **Official pages refuse automated reading** (HTTP 403 for fanart.tv/terms-and-conditions/, /get-an-api-key/, api.fanart.tv; HTTP 502 for the apiary docs). **A human should read them.**
- **Terms, from search-engine excerpts of the official pages (not read):**
  - "Do not use our API for commercial use without written consent."
  - "If you have a publicly available program, you must inform your users of this website and the images you use."
  - "Do not perform more requests than are necessary for each user."
  - The terms page reportedly says "all copyrights are retained by their respective owners and we do not claim to hold the copyright on any images".
  - Not found: any rule on storing or embedding images.
- **Access.**
  - Project key (identifies the app) plus an optional personal key (user). New images appear after 7 days with the project key, 2 days with a personal key, at once for VIP. The rate limit is applied per key (https://github.com/fanart-tv/fanart.tv-api).
  - The Picard plugin says "you have to register a personal API key" (https://picard.musicbrainz.org/plugins/). beets says a personal key is "not strictly necessary" (https://beets.readthedocs.io/en/stable/plugins/fetchart.html).
  - Not found: whether a project key may be published in open source. F-Droid would publish it anyway (see the F-Droid section).
- **Pictures.** Original upload, or previews of at most 200 or 400 px (github repository above). The album cover size spec was not found.
- **Matching.** By MusicBrainz release-group ID (github repository above; https://emby.media/learn/articles/metadata-discovery/services/Metadata-Fanart.html). The cover represents the release group, not the exact release (https://picard-docs.musicbrainz.org/en/latest/config/options_cover.html).
- **Maintenance.** The client repository is dated 2024 (MIT licence). Service status was not checked.
- **Verdict: usable with conditions, unverified.** Three conditions: non-commercial (we are), the app tells users about fanart.tv, and a project key, possibly with a user's personal key. Open questions: the exact terms text, embedding, publishing the key.

## 8. TheAudioDB

- **Terms** (https://www.theaudiodb.com/docs_terms_of_use.php, "Last updated: 01/07/2025"):
  - "You can scrape, copy and modify any content returned from the API, as long as you use the official end points."
  - "You may use our API to lookup data and artwork for your development projects. You cannot publish apps to an appstore unless you are a paid subscriber."
  - Paid use: "You may use our API to develop apps and services as long as you stay within the rate limit. You can use our custom artwork in your projects but must mention us as the source of the data."
  - "Most of our artwork is custom and is created by our users, you must not pass it off as your own and should link back to our website where appropriate."
- **Access** (https://www.theaudiodb.com/free_music_api):
  - Free test key "123". Premium costs $8 per month, and the key appears on the subscriber's profile. In v1 the key sits in the URL ("the key is visible to anyone").
  - Rate limits: "Free users 30 requests per minute. Premium 100 per minute".
  - "V2 is only for premium subscribers and will be the only version developed going forward."
- **Pictures** (https://www.theaudiodb.com/docs_artwork): "Album Thumb Full 700x700px". CD art is 1000x1000.
- **Matching.** Artist and album text search, or `album-mb.php?i={MusicBrainz release-group ID}` (free_music_api page).
- **Verdict: usable only with conditions.** Each user would need a paid Premium key, entered by the user (publishing via GitHub/Obtainium/F-Droid probably counts as "an appstore"; this is my reading). The source must be credited. The 700 px album thumb is below the 1000-1200 px target.

## 9. Bandcamp

- **API.** The only API is for "Labels and merchandise fulfillment partners", it needs a contact request, and "Bandcamp will not provide API support to users using shared credentials" (https://bandcamp.com/developer). There is no catalogue or search API. robots.txt disallows `/api/` and `/search` (https://bandcamp.com/robots.txt).
- **Terms.** Acceptable Use Policy: "Not to scrape any text, media, or other data or content from the site, including through the use of scripts, robots, bots, spiders, scrapers, crawlers, or other automated means" (https://get.bandcamp.help/articles/15263124-bandcamp-s-acceptable-use-and-moderation-policy). The Terms of Use (effective May 07, 2026) let artists allow users "to reproduce the Artist's Music and Artworks on any and all devices owned or controlled by the user for non-commercial purposes" (https://bandcamp.com/terms_of_use). This covers purchased downloads, which already carry their cover. It does not cover fetching.
- **Verdict: not usable.**

## 10. MusicBrainz-linked sources

Source: https://musicbrainz.org/relationships/release-url.
- "cover art link": "This relationship type is deprecated! Please upload covers on the cover art tab for the release." Picard's "Allowed Cover Art URLs" provider relies on it: "This relationship type is now deprecated in MusicBrainz, and is no longer used" (https://picard-docs.musicbrainz.org/en/latest/config/options_cover.html).
- Live link types include "amazon asin", "discogs", "purchase for download", "free streaming" and "streaming". They give exact IDs at Amazon, Discogs, Bandcamp, Spotify, TIDAL and others, which helps matching. Each target's own terms still apply, and none of those allows embedding.
- **Verdict:** useful for matching only. Not a picture source of its own.

## 11. Amazon

- **Status.** "The Amazon Product Advertising API 5.0 (PA-API 5) has been **deprecated** and is being replaced by the **Creators API**" (https://affiliate-program.amazon.com/creatorsapi/docs/en-us/paapiv5-deprecation; no date on the page). Search excerpts of Amazon's own PA-API docs give 2026-05-15 as the deprecation date.
- **Access.**
  - An account "will lose access to Creators API if it has not generated qualified referring sales for a consecutive 30-day period". The initial limit is one request per second and 8,640 per day (https://affiliate-program.amazon.com/creatorsapi/docs/en-us/concepts/api-rates).
  - Caching: "All other Fields/Nodes/Resources (example: … Images …) | 1 day"; responses may be cached "under the guidelines defined in the License Agreement" (https://affiliate-program.amazon.com/creatorsapi/docs/en-us/concepts/best-programming-practices). The licence agreement was not read.
  - beets' "amazon" source and Picard's Amazon plugin need no key (https://beets.readthedocs.io/en/stable/plugins/fetchart.html, https://picard.musicbrainz.org/plugins/). How they build image URLs was not checked; it is not a documented Amazon API.
- **Verdict: not usable.** Access requires an affiliate account with sales, and images may be kept for 1 day only.

## 12. Qobuz

- **Terms** (https://static.qobuz.com/apps/api/QobuzAPI-TermsofUse.pdf, "Effective as from 1st September 2011", the version linked by API listings today):
  - "The application ID and the Application secret shall not in any circumstance be shared, whether voluntarily or no, to a third party."
  - "Content" includes "album art".
  - Forbidden: "making the API, Service or Content available to any person who is not a User".
  - The app must display "This application uses the Qobuz API but is not certified by Qobuz."
- **Access.** App ID and secret come by request (api@qobuz.com, per third-party listings via search; not read).
- **Verdict: not usable.** The secret cannot ship in an open APK, and content is for Qobuz subscribers only.

## 13. TIDAL

- **Terms.** TIDAL Developer Terms of Service, "Version 3.0 as of May 6, 2024", the version the portal currently serves. Read from the portal's page bundle at https://developer.tidal.com/documentation/guidelines/guidelines-developer-terms, a JavaScript-only page.
  - "TIDAL Content may include, among other things, album art".
  - "You may use the Developer Tools for the sole purpose of developing and distributing non-commercial applications".
  - "Do not store TIDAL Content indefinitely."
  - Forbidden: "locally host any TIDAL Content, except as strictly necessary … limited to the temporary caching of metadata and cover art".
  - Forbidden: "facilitate 'stream ripping' or other functionalities that make it easier for users to capture or otherwise make permanent copies of TIDAL Content".
- **Access.** Client credentials, plus "You must have TIDAL Platform login credentials". Album lookup by barcode exists (third-party API listings via search; not read).
- **Verdict: not usable.**

## 14. YouTube Music

- There is no official YouTube Music API. ytmusicapi says: "This project is not supported nor endorsed by Google" and "it emulates web requests" (https://ytmusicapi.readthedocs.io/en/stable/).
- The YouTube API policies forbid caching or storing copies of YouTube audiovisual content without prior written approval, and limit stored API data to 30 days (https://developers.google.com/youtube/terms/developer-policies).
- **Verdict: not usable.**

## 15. Others used by open-source taggers

- **beets fetchart** sources: filesystem, coverart (CAA), itunes, amazon, albumart (AlbumArt.org), google (key, "limited to 100 queries per day"), fanarttv, lastfm (key), spotify, cover_art_url, wikipedia (https://beets.readthedocs.io/en/stable/plugins/fetchart.html). Their terms are covered above where they matter. AlbumArt.org and Google Custom Search were not evaluated: the first has no API terms documented in beets, and the second is a web image search with no rights to the images.
- **Picard**, built in: CAA release, CAA release group, Allowed Cover Art URLs (deprecated), Local Files. As plugins: fanart.tv, TheAudioDB, Amazon, Deezer (https://picard-docs.musicbrainz.org/en/latest/config/options_cover.html, https://picard.musicbrainz.org/plugins/).
- **Kid3:** gnudb.org, MusicBrainz, Discogs, Amazon (https://kid3.kde.org/).
- **Mp3tag:** Discogs and MusicBrainz built in. Apple Music and Deezer are community scripts (search excerpts of https://docs.mp3tag.de/tag-sources and community.mp3tag.de; not read).
- **OneTagger:** Beatport, Traxsource, Juno, Discogs (user token), iTunes, MusicBrainz, Beatsource, Spotify (account), Bandcamp, Musixmatch, Deezer, BPM Supreme (https://onetagger.github.io/).
- **MusicBee, foobar2000:** not researched, out of time. Both are closed-source Windows apps and their sources are mostly the services above.
- **Wikipedia:** non-free content must be "Low-resolution" and "Non-free content is allowed only in articles" (https://en.wikipedia.org/wiki/Wikipedia:Non-free_content_criteria). **Not usable.**
- **COV** (covers.musichoarders.xyz), integration rules in its page bundle: "Use of the internal API is not condoned", "Integrations must not be used for fully automating the process of obtaining artwork", "Integrations must open the official covers website in any compatible web view and let the user interact with it", "Integrations must include visible text mentioning that they are using this project". **Not usable for automatic fetching.** A manual "find a cover" button that opens COV in a web view would follow these rules; the rights in the picked image are a separate question.

## F-Droid anti-features

- NonFreeNet: "This Anti-Feature is applied to apps that promote or depend entirely on a proprietary network service." Tethered Network Services: "depend entirely on a service which is impossible (or not easy) to replace", but it "would not be applied if there is a simple configuration option that allows pointing the app to" another server (https://f-droid.org/docs/Anti-Features/).
- Inclusion Policy: "F-Droid does not sign up for any API keys. Even if provided by a third party, we include them in both binary and source code releases." Also: "Applications must not infringe third party rights, including third party intellectual property rights such as copyright" (https://f-droid.org/docs/Inclusion_Policy/).
- My reading, not stated by F-Droid for these services:
  - CAA and MusicBrainz run free software with open data, so no flag is expected.
  - Any proprietary source (fanart.tv, TheAudioDB, and every store API) used by default could earn NonFreeNet ("promote"). Making them optional and off by default lowers that risk, but the page does not say so outright.
  - Any key shipped in the APK is public in the F-Droid source and binary release by policy, so a key that the terms require to be secret rules a source out.
