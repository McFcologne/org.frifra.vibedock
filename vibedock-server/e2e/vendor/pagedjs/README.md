# Paged.js browser distribution

`paged.js` is the unmodified browser distribution from Paged.js 0.4.3. The
manual PDF generator loads it in Chromium to implement CSS paged-media
features which Chromium does not provide itself: page margin boxes, running
strings and page targets in the table of contents.

It is intentionally versioned here rather than installed through npm. The
published package declares the retired `@babel/polyfill` and `core-js` 2
dependency chain although the browser distribution used by the manual runs
directly on the supported Chromium version. Keeping this exact file with its
upstream license makes the renderer reproducible without installing those
deprecated packages.

Source: <https://gitlab.coko.foundation/pagedjs/pagedjs>

Version and source/build detail: `VERSION`. License: `LICENSE.md` (MIT).
