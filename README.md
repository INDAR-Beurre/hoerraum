# Hörraum website

Static German landing page for Hörraum, published with GitHub Pages at <https://indar-beurre.github.io/hoerraum/>.

The page presents the current release, real Android captures, the player tools and the integrated FAZ+ sign-in flow. It uses Plus Jakarta Sans, the typeface of the app, public show artwork and the app's public screenshots. Version 1.7.1 adds one-step downloads from Heute, complete cleanup when a download is removed, Voice Boost and formatted Shownotes. The site leads with real captures from the app.

The site has no framework, analytics, cookies or remote scripts. It loads its font, styles and images from this repository.

- index.html contains the page and release details.
- styles.css contains the responsive layout and reduced-motion rules.
- app.js handles the hero scroll movement, the pinned feature images on wide screens and checksum copying.
- assets/images contains the 1.7.1 screenshots, the detail crops used in the feature section, the social card and unused historical artwork.

Preview the page by opening index.html in a browser. No build step is required.

Run `./version-assets.sh` before every commit that changes styles.css or app.js. GitHub Pages lets browsers cache files for ten minutes, and without a new version in the link returning visitors get the new page with the old styles.

Before publishing a release, update the download links, size, checksum and copy together. Do not commit signing keys, account data or private captures.

Hörraum is an independent Android client and has no affiliation with F.A.Z.
