# `BDIX CloudStream3 Plugin Repo`

ICC FTP + all BDIX supported websites that can be accessed from BDIX providers or Bangladeshi websites.

## <a href="https://raw.githubusercontent.com/khadimsorder2-hue/BDIX-CloudStream/main/repo.json">Install Repo</a>

### Add in CloudStream
1. Open **CloudStream** → **Settings** → **Extensions**
2. Tap **Add repository**
3. Paste: `https://raw.githubusercontent.com/khadimsorder2-hue/BDIX-CloudStream/main/repo.json`

Plugins are auto-built on every push via GitHub Actions and published to the `builds` branch.

### Live-tested 2026-12-31 (round 2)

Every provider's site was probed live; healthy sites verified selector-by-selector, moved sites updated, dead sites removed.

- **(BDIX) ICC Ftp** — ICC FTP (10.16.100.244) with all 36 categories, search, session gate handling (BDIX LAN only — not reachable from outside)
- **Fojik** (v7 best-of-repo build) — https://fojik.site — Hindi dual audio 480p-4K. Live-verified end-to-end: all 49 categories (Latest first, series last), paginated search, site IMDb score, Similar-titles recommendations, dub/sub badges, [Complete] series status, per-server view counters + speed class, season packs → per-episode direct GDrive/R2 files, screenshot backdrops, YouTube trailers, full cast
- **Mlsbd** (v6) — ✅ https://mlsbd.co verified live: You-May-Also-Like recommendations (`.related-post`), IMDb score from the ratings block, screenshot backdrop, genres/year from the meta line ("N/A | Comedy, Drama, Romance | 03 Dec 2026") added on top of the existing savelinks chain (gdflix.vip→new12.gdflix.io dynamic domain, gdxfiles, multicloudlinks, filepress.lat all live) and 480p/720p/1080p quality buttons
- **MovieLinkBD** (v7) — 🔄 poster FIX: the redesigned site serves every image as .avif, which cannot decode on most Android builds — the filenames are TMDb hashes, so all posters (cards, info, search) now map to their TMDb jpeg originals on image.tmdb.org (6/6 verified live). Plus v6: vx-theme card parser, You-May-Also-Like recommendations, Tamil/Telugu/Malayalam/Kannada/MCU/Animation/Web-Series rows, hub search API + vircloud sign verified live
- **BanglaPlex** (v2) — 🔄 https://banglaplex.one — old .biz is dead (NXDOMAIN); new site (registered 2026-12) keeps the same theme classes, all **29 genre pages** added to mainPage, search + `?page=` pagination verified live
- **FullyMaza** (v8) — 🔄 https://blackwhiz.com — fullymaza.qpon dead, fullmaza.net 301s to the rebranded BlackWhiz; multi-base auto-resolve added, plugin revived from `status = 0`
- **SouthFreak** (v4) — ✅ FIXED: southfreak.homes is behind Cloudflare's modern challenge platform (not solvable without JS — every in-app request failed); the SAME site runs on **southfreak.app** with no Cloudflare (REST API, post pages, techzed links, TMDb jpg posters all verified live 2027-01-01). Multi-base auto-resolve prefers .app, .homes stays as fallback. Plus v3: recommendations, IMDb score chip, title year, backdrop
- **MmsVibeX** (18+, v7 full wiring) — ✅ https://mmsvibex.live verified live: instant quick search wired to the site's own search-suggest API, new AI category (19 cards), views/likes on the info page, per-link quality parsing, CDN host fix (.fit → .live accepted in every fallback), per-source speed class + persistent view counters on streams, reference stills / photo galleries / album videos all intact
- **Krx18** (18+, v6 full-flow) — ✅ https://krx18.com verified live end-to-end: real server names on every link (Server 1 / playkrx18.site), true quality labels (the 9stream getplay URL carries the file's native /hls/<q>/ — one signed rendition per file: some 720p, some 1080p), full cast with roles + headshots, Similar-titles recommendations, year from post date; Server 2/3 (mov18plus.cloud = abyss v5) remains service-worker + iframe locked by design
- **Mp4Moviez** — ✅ verified live (`.fl` cards + `.moviename` intact)
- **MoviPK** — ✅ verified live (`.ml-mask.jt` cards, `mvic-desc` detail)
- **WatchMoviesPk** — ✅ verified live (`.postbox` cards, detail on watchonline-movies.com.pk)
- **StreamingVerticals** — ✅ verified live (`search-index.json` serving 1.3MB index)
- **DirectDrama** — ✅ verified live (API responds; needs its `dd_view` cookie flow as designed)
- **Pompom / MovieBox(+Clean) / FullReplays** — kept as-is: region-locked or JS-gated from outside BDIX/BD networks (all four aoneroom API hosts — api3/4/5/6 — answer "Service not available in current region" from here; the crypto/token flow is left untouched rather than changed blind), so they could not be re-verified from this sandbox
- **Bdix* TV/FTP providers** — BDIX LAN/CDN hosts, only reachable inside BDIX networks

> **Removed (dead sites, DNS NXDOMAIN verified 2026-12-31):** TheMoviesFlix (themoviesflix.email dead; official successor themoviesflix.video is a TMDb demo catalog with no playable streams), EmwBD (emwbd1.fun dead; imwbd.online is an empty Blogger shell), FootReplays (no successor found).

> **Note:** MmsVibeX and Krx18 are adult (NSFW) plugins — enable **adult content** in CloudStream settings (Settings → General → Show adult content) to see them.
