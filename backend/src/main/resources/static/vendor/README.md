# Vendored front-end libraries of the admin panel

Third-party files used by the Thymeleaf templates are served from here instead of a CDN. Each library lives in
`<library>-<version>/`, so a new version gets a new URL (the static files are cached for a day in production). Only the
dist files the templates load are copied, unchanged, next to the license file the package ships.

To update a library: download the new package, copy the same dist files into a new `<library>-<version>/` folder,
change the paths in the templates, delete the old folder and update the table below.

| Folder | Library | Source |
|---|---|---|
| `flatpickr-4.6.13/` | flatpickr 4.6.13 (`dist/flatpickr.min.js`) | https://registry.npmjs.org/flatpickr/-/flatpickr-4.6.13.tgz |
| `luxon-3.7.2/` | Luxon 3.7.2 (`build/global/luxon.min.js`) | https://registry.npmjs.org/luxon/-/luxon-3.7.2.tgz |
| `coloris-0.26.0/` | Coloris 0.26.0 (`dist/coloris.min.js`, `dist/coloris.min.css`; the admin overrides are in the `layout4` head) | https://github.com/mdbassit/Coloris/archive/refs/tags/v0.26.0.tar.gz |
| `ol-10.11.0/` | OpenLayers 10.11.0 (legacy full build `dist/ol.js`, `ol.css`) | https://registry.npmjs.org/ol/-/ol-10.11.0.tgz |
| `qrcode-generator-2.0.4/` | qrcode-generator 2.0.4 by Kazuhiko Arase (`dist/qrcode.js`; MIT, the license is in the file header, the package ships no license file) | https://registry.npmjs.org/qrcode-generator/-/qrcode-generator-2.0.4.tgz |
