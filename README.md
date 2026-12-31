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
- **Mlsbd** (v5) — https://mlsbd.co — ✅ verified live: `.single-post` cards, `savelinks.me` chain, GDFlix dynamic domain (now new12.gdflix.io via SaurabhKaperwan urls.json), gdxfiles + multicloudlinks + filepress.lat all live. No changes needed
- **MovieLinkBD** (v6) — 🔄 site got a full Dec-2026 "vx-" theme redesign (old ml-item-card markup gone — home rows would return empty). v6 rebuilt: new card parser (28 cards verified), You-May-Also-Like recommendations, Tamil/Telugu/Malayalam/Kannada/MCU/Animation/Web-Series rows, `/page/N/` pagination + hub search API + vircloud sign (200) all re-verified live
- **BanglaPlex** (v2) — 🔄 https://banglaplex.one — old .biz is dead (NXDOMAIN); new site (registered 2026-12) keeps the same theme classes, all **29 genre pages** added to mainPage, search + `?page=` pagination verified live
- **FullyMaza** (v8) — 🔄 https://blackwhiz.com — fullymaza.qpon dead, fullmaza.net 301s to the rebranded BlackWhiz; multi-base auto-resolve added, plugin revived from `status = 0`
- **SouthFreak** (v2) — 🔄 https://southfreak.homes — .vip 301s here; Cloudflare-fronted now
- **MmsVibeX** (18+, v6) — 🔄 https://mmsvibex.live — .fit 301s here; CDN (cdn.mmsvibex.fit) unchanged and verified
- **Krx18** (18+, v6 full-flow) — ✅ https://krx18.com verified live end-to-end: real server names on every link (Server 1 / playkrx18.site), true quality labels (the 9stream getplay URL carries the file's native /hls/<q>/ — one signed rendition per file: some 720p, some 1080p), full cast with roles + headshots, Similar-titles recommendations, year from post date; Server 2/3 (mov18plus.cloud = abyss v5) remains service-worker + iframe locked by design
- **Mp4Moviez** — ✅ verified live (`.fl` cards + `.moviename` intact)
- **MoviPK** — ✅ verified live (`.ml-mask.jt` cards, `mvic-desc` detail)
- **WatchMoviesPk** — ✅ verified live (`.postbox` cards, detail on watchonline-movies.com.pk)
- **StreamingVerticals** — ✅ verified live (`search-index.json` serving 1.3MB index)
- **DirectDrama** — ✅ verified live (API responds; needs its `dd_view` cookie flow as designed)
- **Pompom / MovieBox(+Clean) / FullReplays** — kept as-is: region-locked or JS-gated from outside BDIX/BD networks (MovieBox answers "Service not available in current region"), so they could not be fully re-verified from here
- **Bdix* TV/FTP providers** — BDIX LAN/CDN hosts, only reachable inside BDIX networks

> **Removed (dead sites, DNS NXDOMAIN verified 2026-12-31):** TheMoviesFlix (themoviesflix.email dead; official successor themoviesflix.video is a TMDb demo catalog with no playable streams), EmwBD (emwbd1.fun dead; imwbd.online is an empty Blogger shell), FootReplays (no successor found).

> **Note:** MmsVibeX and Krx18 are adult (NSFW) plugins — enable **adult content** in CloudStream settings (Settings → General → Show adult content) to see them.
