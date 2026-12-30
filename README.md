# Hörraum website

Static German landing page for Hörraum, published with GitHub Pages at <https://indar-beurre.github.io/hoerraum/>.

The page presents the current release, real Android captures, the player tools and the integrated FAZ+ sign-in flow. It uses Plus Jakarta Sans, the typeface of the app, public show artwork and the app's public screenshots. Version 2.0 brings adjustable liquid glass, a player that grows out of the mini player, touch vibration and eight accent colours. The site leads with real captures from the app.

The site has no framework, analytics, cookies or remote scripts. It loads its font, styles and images from this repository.

- index.html contains the page and release details.
- styles.css contains the responsive layout and reduced-motion rules.
- app.js handles the hero scroll movement, the film, the pinned feature images on wide screens and checksum copying.
- assets/video contains the film. film-scroll-wide.mp4 and film-scroll-tall.mp4 are silent and follow the scroll position, hoerraum-film.mp4 is the 30-second film with sound behind the button. Add #film-ton to the address to open it directly.
- assets/images contains the 2.5 screenshots, the detail crops used in the feature section and the social card.

Preview the page by opening index.html in a browser. No build step is required.

Run `./version-assets.sh` before every commit that changes styles.css or app.js. GitHub Pages lets browsers cache files for ten minutes, and without a new version in the link returning visitors get the new page with the old styles.

Before publishing a release, update the download links, size, checksum and copy together. Do not commit signing keys, account data or private captures.

Hörraum is an independent Android client and has no affiliation with F.A.Z.
