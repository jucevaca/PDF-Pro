# VARGO PDF Pro for Android

VARGO PDF Pro is an English-language Android application for working with PDFs on a phone or tablet. It runs without an account and processes documents on the device.

## Build and install

Use JDK 17 or 21, Gradle 8.11.1, Android SDK Platform 35, and Android SDK Build Tools 35.0.0. Set `ANDROID_HOME` to the SDK directory, or open this directory as a project in Android Studio and let it locate the SDK.

```sh
gradle :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
gradle :app:testDebugUnitTest
```

The debug APK uses the application ID `com.vargo.pdfpro` and requires Android 8.0 (API 26) or later. Use it for evaluation. A production build requires a release signing key.

## Work with a PDF

- Use **Open PDF** or Android's **Open with** or **Share** commands to import a document.
- Use **Tools** to search, browse thumbnails, fill AcroForm fields, place a handwritten signature, insert text and images, or organize pages. Tap the page number to jump to a page.
- Use **Tools → Annotate → Manage Page Annotations** to edit comments, move or resize inserted text and images, or remove an annotation.
- Use **File → Save a Copy** to choose a destination. **Save** asks before replacing a writable source. **Protect a Copy** uses password encryption.
- Use **Scan Document** to capture or import photos, adjust the four crop corners, and create an image PDF or a searchable PDF. OCR uses the bundled Latin model for printed English and Spanish.

Before release, verify the camera, gestures, dark theme, share workflow and password prompts on a phone and tablet. Reopen exported files in an independent PDF reader and verify annotations, filled forms and OCR text. Test large scans and documents from the intended storage providers.

PDF processing uses [PDFBox-Android](https://github.com/TomRoush/PdfBox-Android) under Apache 2.0, with Bouncy Castle for PDF encryption. The bundled on-device OCR uses [ML Kit Text Recognition](https://developers.google.com/ml-kit/vision/text-recognition/v2/android). Review Google ML Kit distribution terms before publishing a release. The Android module does not link to the desktop Qt application.
