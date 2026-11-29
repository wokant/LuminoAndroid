# Lumino Study Android

MOB.2.1 provides the initial native foundation with Compose Splash and Login screens. Authentication is a deterministic local demonstration only: it does not contact LuminoWeb, create tokens or sessions, or persist credentials.

Demo accounts (password `LuminoDemo26!`):

- `estudiante@lumino.test`
- `acudiente@lumino.test`
- `profesor@lumino.test`

Run the app from Android Studio or with `./gradlew :app:assembleDebug`. Run local JVM tests with `./gradlew :app:testDebugUnitTest`; the Compose UI test is under `:app:connectedDebugAndroidTest`.
