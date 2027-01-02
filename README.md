# Stacq

An Android app where students of Puducherry Technological University share previous year question papers and study material.

- Sign in with a college account only
- Question papers and notes for every course, semester and subject
- Upload a PDF, photos or a scan; the subject, year and exam are read from the page and filled in
- Search inside papers, see repeated questions, and see which papers are still missing in a department
- Ask for a paper nobody has shared, and be told when it comes
- Send a paper as a link that opens it in the app
- Papers from before a change of syllabus show under the subject's new name
- Bulk upload from a computer

Stacq is made by a student and is not an official app of the university.

## What is where

| Folder | What it is |
| --- | --- |
| `app` | The Android app: Kotlin, Jetpack Compose |
| `desk` | The bulk uploader for a computer |
| `server` | The Cloudflare Worker in front of the private file storage. It also keeps the list of papers all phones read and counts who opened them, shows the page of a shared link, and holds the newest app |
| `admin` | The private website for whoever runs Stacq: reports, files, feedback, students, subjects |
| `firestore.rules`, `rules_test` | Who may read and write what, and its tests |
| `art` | Draws the 3D pictures of the home banners |

## Building it

You need JDK 17, the Android SDK and your own free Firebase project.

1. Put your `google-services.json` in `app`.
2. Copy `server/wrangler.example.toml` to `server/wrangler.toml`, fill it in, and deploy the Worker with your own storage key as its `B2_SECRET`.
3. Set `stacq.files` in `gradle.properties` to the address of your Worker.
4. Make a signing key, and a `key.properties` beside this file with its `storeFile`, `keyAlias` and `password`.
5. Run `./gradlew :app:assembleDebug`.

Links to papers open in the app only if `proof()` in `server/page.js` names the SHA-256 fingerprint of your own signing key, and `AndroidManifest.xml` the address of your Worker.

To offer phones a new version, raise `versionCode`, build it, run `node release.mjs` in `server` and deploy the Worker. The folder `server/app` has to hold a version before the Worker can be deployed.

For the admin site, copy `admin/config.example.js` to `admin/config.js` and host the `admin` folder anywhere static. Put its address in the Worker's `SITE`, allow it in Firebase Authentication, and add a document named after your user ID to `admins` in Firestore. `node admin/try.mjs` shows it on your own computer with the test servers.

Tests: `./gradlew :app:testDebugUnitTest`, and `node --test` in `server`
