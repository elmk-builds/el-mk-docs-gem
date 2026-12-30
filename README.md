# EL MK Docs Gem

A from-scratch Android document app, written by **Google Gemini** from a written spec,
then compiled here exactly as written.

- Package: `com.elmk.docsgem` — installs beside `com.elmk.docs` and `com.elmk.docspro`
- Version: 1.0.0 (versionCode 1)
- minSdk 23, targetSdk 34
- Plain Java, no Gradle, no AndroidX, no third-party libraries
- Signed with the same EL MK key as the other two apps

## What it does

- **Library**: PDFs found in Downloads, sections and folders, import, rename, delete
- **Reader**: `PdfRenderer` pages on a canvas, annotations with a pen, two-page landscape view
- **Scanner**: `MediaStore.ACTION_IMAGE_CAPTURE`, automatic document-edge detection,
  perspective crop, scan modes (document, book, whiteboard, ID front+back, exam paper,
  slides, large format) and seven filters
- **PDF tools**: merge, split, compress, watermark, page to PNG

## What it does not do

Written down honestly, because the spec asked for more than this build delivers:

- no pinch zoom in the reader
- no torch and no front/back camera switch
- no printing
- no launcher icon (the system default is used)
- no OCR and no Word/Excel export
- no whiteboard, calculator or laser pointer
- the scanner uses the phone's own camera app, so edge detection is not live in the preview

## Build

No Gradle. `tools/build.sh` runs aapt2 → javac → d8 → zipalign → apksigner and needs
`android.jar` (API 34), build-tools and a JDK, all pointed at by variables at the top of
the script. The signing key is not in this repository.

## Fixes applied to Gemini's output

Only what was needed to make it compile:

1. It imported `androidx.core.content.FileProvider`; replaced with `SimpleFileProvider`
   (a ~60-line `ContentProvider`) and the manifest provider entry updated.
2. Its lambdas would not compile against `android.jar` on this toolchain; the build now
   compiles against the JDK platform classes and lets d8 desugar them.
