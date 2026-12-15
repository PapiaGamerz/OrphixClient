# ORPHIX website

This is a static, responsive site. It has no build step: serve this directory as the web root with Nginx, Apache, or any static host. Keep the `assets` directory beside `index.html`.

The Windows button points to the latest GitHub release installer. The Android card links to the debug-signed preview APK attached to the GitHub release; it is for testing, not production distribution. Update the version label and APK asset link in `index.html` when publishing a newer launcher release.

To publish on the VPS, copy the contents of this directory to the configured site document root and reload the web server. Publishing is intentionally a separate action.
