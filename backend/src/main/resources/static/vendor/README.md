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
| `easymde-2.21.0/` | EasyMDE 2.21.0 (`dist/easymde.min.js`, `dist/easymde.min.css`; the dark-theme overrides are in `style4.css`, the toolbar is built in `admin-script-4.js` with Material Symbols icons, so EasyMDE never loads Font Awesome) | https://registry.npmjs.org/easymde/-/easymde-2.21.0.tgz |
| `coloris-0.26.0/` | Coloris 0.26.0 (`dist/coloris.min.js`, `dist/coloris.min.css`; the admin overrides are in the `layout4` head) | https://github.com/mdbassit/Coloris/archive/refs/tags/v0.26.0.tar.gz |
| `ol-10.11.0/` | OpenLayers 10.11.0 (legacy full build `dist/ol.js`, `ol.css`) | https://registry.npmjs.org/ol/-/ol-10.11.0.tgz |
| `qr-scanner-1.4.2/` | qr-scanner 1.4.2 by Nimiq (`qr-scanner.min.js`, an ES module, and `qr-scanner-worker.min.js`, which it imports from its own folder) | https://registry.npmjs.org/qr-scanner/-/qr-scanner-1.4.2.tgz |
| `qrcode-generator-2.0.4/` | qrcode-generator 2.0.4 by Kazuhiko Arase (`dist/qrcode.js`; MIT, the license is in the file header, the package ships no license file) | https://registry.npmjs.org/qrcode-generator/-/qrcode-generator-2.0.4.tgz |
| `tabulator-6.7.1/` | Tabulator 6.7.1 (`dist/js/tabulator.min.js`, `dist/css/tabulator_simple.min.css`; the dark admin theme is `static/tabulator_custom.css`, loaded after it) | https://registry.npmjs.org/tabulator-tables/-/tabulator-tables-6.7.1.tgz |
| `roboto-5.3.0/` | Roboto, variable (weight 100–900), latin and latin-ext subsets (`files/roboto-latin{,-ext}-wght-normal.woff2`); `roboto.css` is written by hand | https://registry.npmjs.org/@fontsource-variable/roboto/-/roboto-5.3.0.tgz |
| `be-vietnam-pro-5.3.0/` | Be Vietnam Pro 200/400/600, latin and latin-ext subsets (`files/be-vietnam-pro-latin{,-ext}-{200,400,600}-normal.woff2`); `be-vietnam-pro.css` is written by hand | https://registry.npmjs.org/@fontsource/be-vietnam-pro/-/be-vietnam-pro-5.3.0.tgz |
| `material-icons-5.3.0/` | Material Icons (`files/material-icons-latin-400-normal.woff2`); `material-icons.css` is written by hand, with the class rule Google Fonts serves | https://registry.npmjs.org/@fontsource/material-icons/-/material-icons-5.3.0.tgz |
| `material-symbols-0.50.0/` | Material Symbols Outlined, cut down from `material-symbols-outlined.woff2` (see below); `material-symbols-outlined.css` is written by hand, with the class rule Google Fonts serves | https://registry.npmjs.org/material-symbols/-/material-symbols-0.50.0.tgz |

The fonts only include the latin and latin-ext subsets (enough for Hungarian). Characters outside them fall back to the
next font in the CSS stack.

## How the Material Symbols font was cut down

The full variable font (4.0 MB) has the axes FILL 0–1, wght 100–700, GRAD -50–200 and opsz 20–48. The admin CSS only
uses FILL 0/1, wght 100/400, GRAD 0 and opsz 48 (`font-variation-settings` in `style4.css`), plus the default opsz 24
for icons without those settings. So the font was instanced with fontTools 4.69.1 to keep only that range (1.45 MB):

```python
from fontTools.ttLib import TTFont
from fontTools.varLib import instancer

font = TTFont("material-symbols-outlined.woff2")
font = instancer.instantiateVariableFont(font, {"GRAD": 0, "opsz": (24, 48), "wght": (100, 400), "FILL": (0, 1)})
font.flavor = "woff2"  # needs the brotli package
font.save("material-symbols-outlined-fill-wght100-400-opsz24-48-grad0.woff2")
```

If the CSS starts using another weight, grade or optical size, redo this with a wider range.
