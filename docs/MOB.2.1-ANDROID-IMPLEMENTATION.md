# MOB.2.1 — Implementación inicial Android

Fecha: 2026-11-29
Estado: MOB.2.1 cerrada tras aprobación visual definitiva del propietario (2026-11-29). MOB.2.2 requiere autorización independiente.

## Resultado

Se implementaron Splash y Login nativos con Kotlin y Jetpack Compose, siguiendo la especificación aprobada MOB.0.2.B/C y usando LuminoWeb como referencia visual principal. La estructura inicial separa presentación, dominio, datos y composición de dependencias. El repositorio conserva una sola aplicación Gradle modularizable; no se añadió un módulo ni una dependencia nueva en esta fase.

El propietario aprobó definitivamente Splash, Login y los modos claro y oscuro el 2026-11-29. La aprobación visual cierra MOB.2.1; no autoriza por sí sola iniciar MOB.2.2.

El `minSdk` se fijó en Android API 26. El tema claro y oscuro usa los tokens Lumino; la selección sigue el tema del sistema. Se reutilizó el logo original de Lumino Study convertido a `VectorDrawable` conservando sus paths y colores. El Login presenta campos accesibles de correo y contraseña, mostrar/ocultar contraseña, validación local, botón con azul corporativo y acción de recuperación que explica que el flujo aún no está disponible.

## Demostración local

Un repositorio sintético determinista acepta tres cuentas de demostración, una por rol `STUDENT`, `GUARDIAN` y `TEACHER`. Los valores están en el `README.md` y en la interfaz local. Este flujo no llama a LuminoWeb, no produce tokens ni sesiones y no persiste credenciales. No se implementaron selector de institución, selector de rol, dashboards, recuperación real ni autenticación backend.

## Validación

| Validación | Resultado |
|---|---|
| `:app:assembleDebug` | Aprobada; APK debug generado |
| `:app:testDebugUnitTest` | 8/8 pruebas aprobadas |
| `:app:connectedDebugAndroidTest` | 2/2 pruebas aprobadas en `Pixel_8_API_36` |
| `git diff --check` | Aprobado |
| QA focal | PASS, sin hallazgos bloqueantes |

Capturas observadas del emulador Pixel 8 API 36 (1080 × 2400): [Splash Compose](</Users/leomendez/Documents/Wokant/LuminoAndroid/evidence/emulator/splash.png>), [Login claro](</Users/leomendez/Documents/Wokant/LuminoAndroid/evidence/emulator/login.png>) y [Login oscuro](</Users/leomendez/Documents/Wokant/LuminoAndroid/evidence/emulator/login-dark.png>). Las tres corresponden a pantallas Compose del APK final; la captura Splash no es el splash transitorio del sistema Android.

## Alcance y límites

- No se modificaron LuminoWeb, LuminoIOS, backend, OpenAPI, bases de datos ni infraestructura.
- No se instalaron dependencias ni se accedió a AWS.
- No se integró autenticación real ni se implementaron APNs/FCM o entrega productiva de correos.
- S-03 continúa siendo requisito antes de exponer públicamente el login móvil.
- Los siguientes contratos/pantallas móviles requieren aprobación y validación funcional antes de integrarse.

## Estado de Git

Rama `develop`, HEAD base `3302e7b44970a4b3cddcb6b65581d63f62ba8050`; cambios MOB.2.1 locales sin commit. No se cambió la rama ni el HEAD. La lista exacta está en `git status --short` del repositorio.

## Participación

- PM/Supervisor: GPT-6 Luna High.
- Developer: GPT-6 Luna High.
- QA: GPT-6 Luna Medium.
- Security no se activó: no se implementó autenticación real, manejo de tokens ni cambios de seguridad.
