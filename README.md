# Hörraum website

Static German landing page for Hörraum, published with GitHub Pages at <https://indar-beurre.github.io/hoerraum/>.

The page presents the current release, real Android captures, the player tools and the integrated FAZ+ sign-in flow. It uses Plus Jakarta Sans, public show artwork and the app's public screenshots. Version 1.5.1 adds personal RSS subscriptions and an adaptive launcher icon. Version 1.5 removed the illustrated home hero from the app, so the site now leads with real captures.

The site has no framework, analytics, cookies or remote scripts. It loads its font, styles and images from this repository.

- index.html contains the page and release details.
- styles.css contains the responsive layout and reduced-motion rules.
- app.js handles the screenshot tour, keyboard controls, touch gestures and checksum copying.
- assets/images contains the 1.5 screenshots, the social card and unused historical artwork.

Preview the page by opening index.html in a browser. No build step is required. Before publishing a release, update the download links, size, checksum and copy together. Do not commit signing keys, account data or private captures.

Hörraum is an independent Android client and has no affiliation with F.A.Z.
