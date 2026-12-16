# SK Vision: installable app build

This folder is the SK-Vision repo (https://github.com/Sudhakaran7/SK-Vision, main, commit 6497e94) turned into an
installable phone app. Nothing here is deployed; it is served locally for testing.

## Files
- `index.html`: the app (edited, see "What changed").
- `manifest.webmanifest`: name, icons, standalone display, start URL.
- `sw.js`: service worker. Caches the app shell plus the libraries and the hand-tracking model, so the app opens
  and the camera/hand tracking still start with no network.
- Icons sit at the root next to `index.html`: `icon-192.png`, `icon-512.png`, `icon-maskable-512.png`, `apple-touch-icon-180.png`, `favicon-32.png`, `favicon.ico`. GitHub's web upload cannot create a subfolder, so the package is flat and the manifest, the link tags and the service worker all point at the root.
- `cast.html`: unchanged, the PS5 cast page.
- `LICENSE`: unchanged (from the repo).

## What changed
1. Installable: manifest, icons, theme colour, service worker, install button on the start screen and in the menu.
2. Start screen and error copy are device-aware. It no longer says "open this in Safari" on Android; it names the
   browser it is actually running in, and the camera-blocked message tells him where to allow the camera on that device.
3. Browser panel: up to four tabs, a real address box, Back/Reload, and an "Open in Chrome" button. A typed address
   loads in the tab. A search goes to Bing in the phone browser, because search engines do not render their results
   inside another app's frame (measured, see the test report).
4. Sites that refuse to be embedded (Netflix, X, Instagram, Google, Reddit, GitHub, LinkedIn, Pinterest, ChatGPT,
   Spotify web, TradingView, Hacker News and more) now show a card naming the site with an "Open in Chrome" button
   instead of a blank rectangle. The ring icons for Instagram, X and Netflix open the real site in the browser.
5. Camera and secure-context messages are explicit: if the page is opened over plain http on a LAN address, it says
   the camera needs https instead of failing silently.

## How to host it (needs Asad's go-ahead, not done)
Any static https host works, root or subfolder: GitHub Pages, Netlify, Cloudflare Pages. Camera, motion sensors,
service worker and install all require https (localhost is the only exception). Serve the folder as-is; no build step.

## Known limits
- Sites that send X-Frame-Options or CSP frame-ancestors cannot be shown in the in-app browser at all. That is a
  browser rule, not a bug, and the app now says so instead of showing a blank frame.
- Hand tracking was exercised with a fake camera and a hand photograph on a desktop Chrome; the real quality on the
  Oppo A5x camera can only be judged on the phone.
- PS5 cast needs a Mac running cast.html, unchanged from the original.
