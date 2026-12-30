# Hörraum website

Static landing page for Hörraum in German and English, published with GitHub Pages at <https://xbeurre.github.io/hoerraum/> and <https://xbeurre.github.io/hoerraum/en/>.

The page presents the current release, real Android captures, the player tools and the integrated FAZ+ sign-in flow. It uses Plus Jakarta Sans, the typeface of the app, public show artwork and the app's public screenshots. Version 2.0 brings adjustable liquid glass, a player that grows out of the mini player, touch vibration and eight accent colours. The site leads with real captures from the app.

The site has no framework, analytics, cookies or remote scripts. It loads its font, styles and images from this repository.

- index.html contains the German page, en/index.html the English one. Change both together.
- styles.css contains the responsive layout and reduced-motion rules.
- app.js handles the hero scroll movement, the film, the pinned feature images on wide screens and checksum copying.
- assets/video contains the film. film-scroll-wide.mp4 and film-scroll-tall.mp4 are silent and follow the scroll position, hoerraum-film.mp4 is the 30-second film with sound behind the button. Add #film-ton to the address to open it directly.
- assets/images contains the screenshots, the detail crops used in the feature section and the social card. English versions are in assets/images/en. The car interior in auto.webp and auto-hoch.webp was made with AI, the player on its display is a real screenshot.

Preview the page by opening index.html in a browser. No build step is required.

Run `./version-assets.sh` before every commit that changes styles.css or app.js. GitHub Pages lets browsers cache files for ten minutes, and without a new version in the link returning visitors get the new page with the old styles.

Before publishing a release, update the download links, size, checksum and copy together, also in llms.txt, llms-full.txt, index.html.md and the structured data in index.html. Do not commit signing keys, account data or private captures.

Hörraum is an independent Android client and has no affiliation with F.A.Z.
