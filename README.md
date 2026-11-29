# Lumino Study Android

Native Android application built with Kotlin, Jetpack Compose, MVVM and Clean Architecture. MOB.2.2 adds local-development networking and mobile authentication against the documented LuminoWeb API contracts.

The development variant points to `http://10.0.2.2:3215/api/v1/`. Staging and production require the Gradle properties `luminoStagingApiUrl` and `luminoProductionApiUrl`; those environments reject cleartext traffic. Do not place credentials, tokens, or production secrets in this repository. Authorized local synthetic credentials are supplied outside Git at `/private/tmp/lumino-mobile-pr84-android-credentials.json`.

Build the local development app with `./gradlew :app:assembleDevDebug`. Run JVM checks with `./gradlew :app:testDevDebugUnitTest` and emulator checks with `./gradlew :app:connectedDevDebugAndroidTest`.
