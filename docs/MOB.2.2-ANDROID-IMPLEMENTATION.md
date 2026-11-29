# MOB.2.2 — Networking, autenticación y ajustes Android

**Fecha:** 2026-11-29
**Estado:** implementación local completa; QA PASS y Security GO limitados a integración con el backend local. Revisión visual y técnica final del propietario pendiente antes de publicar o integrar.
**Rama:** `codex/mob-2-2-android-networking-auth`
**Base:** `develop` / `origin/develop` en `6b00fa31d77b8843d4ac287749118e41cf79b9d2`.

## Alcance ejecutado

Se implementó networking y autenticación móvil sobre los contratos OpenAPI de LuminoWeb integrados en `2f858626e15c316f03eb952f32812c2122e6d179` y la especificación visual registrada en `Mobile/MOB.2.2-ANDROID-VISUAL-ADJUSTMENTS.md`. LuminoWeb y LuminoIOS no se modificaron.

Contratos consumidos bajo `api/v1/`:

- `POST auth/mobile/login`, solo con `email` y `password`; el cliente no envía rol, institución ni scope.
- `POST auth/refresh` con refresh token opaco rotativo.
- `POST auth/logout` con Bearer y refresh token; `POST auth/logout-all` con Bearer y sin body.
- `GET auth/me` como fuente de perfil, membresías y roles vigentes. No se añadieron endpoints de selección ni se adelantaron dashboards.

La app verifica que los tokens emitidos correspondan a scope `MOBILE` y que el perfil tenga estado, membresías y roles autorizados. Los roles administrativos o desconocidos fallan cerrados. La lógica de autorización sigue siendo autoridad del backend.

## Arquitectura y seguridad

- Kotlin, Retrofit, OkHttp, Coroutines, Kotlin Serialization, Hilt, MVVM y Clean Architecture. DTOs, modelos de dominio y repositorio permanecen separados.
- Dependencias agregadas: Retrofit `2.11.0`, OkHttp `4.12.0`, Coroutines `1.10.2`, Kotlin Serialization `1.8.1`, Hilt `2.60.1`, KSP `2.3.6` y MockWebServer `4.12.0`. Se conservaron AGP `9.5.1`, Kotlin `2.2.10`, compile/target SDK `37` y min SDK `26`.
- Configuración de ambientes centralizada. Development usa `http://10.0.2.2:3212/api/v1/`; Staging y Production requieren `luminoStagingApiUrl` y `luminoProductionApiUrl`. Si falta una URL, el cliente presenta `NotConfigured`, no crea Retrofit ni emite tráfico a un host de respaldo.
- Cleartext se permite únicamente en el flavor `dev` para `10.0.2.2`; manifests de Staging y Production conservan `usesCleartextTraffic=false`.
- Access token solo en memoria. El refresh token se cifra con AES-GCM y clave no exportable de Android Keystore; las preferencias seguras están excluidas de backups.
- Refresh single-flight bajo exclusión mutua y rotación persistida. Solo las solicitudes idempotentes de perfil usan OkHttp Authenticator; las operaciones POST de login, refresh y logout no se reintentan automáticamente.
- Un fallo transitorio de refresh se diferencia del 401 original. Timeout, desconexión, 408, 429 o 5xx conservan tokens y permiten reintentar; rechazo terminal 401/403 o perfil inválido limpia la sesión.
- No se almacenan contraseñas ni se registran tokens. No se instaló un proveedor de correo, APNs o FCM.

## Interfaz

Se aplicaron los ajustes visuales de MOB.2.2 a Splash y Login: logo vectorial maestro derivado como `VectorDrawable`, original claro y variante oscura que aclara únicamente los trazados marinos, preservando los turquesas y el fondo transparente; etiquetas externas, placeholders, iconos de correo/candado, campos redondeados, jerarquía de “ACCESO SEGURO”, sombra clara reducida y tokens accesibles para CTA/enlaces. Se retiraron las credenciales de demostración de la UI y el repositorio demo.

Login conserva la acción que informa que la recuperación de contraseña aún no está disponible; no se implementó un contrato de recuperación. La pantalla de sesión solo confirma la sesión y permite logout/logout-all; selectores, navegación completa y dashboards quedan para MOB.2.3.

Safe areas, desplazamiento por IME, campos Compose con tamaños escalables `sp` y targets táctiles de al menos 48 dp se verificaron por revisión estática. La validación interactiva con TalkBack, fuente ampliada y teclado queda pendiente.

## Validaciones

| Comando o evidencia | Resultado |
|---|---|
| `./gradlew :app:testDevDebugUnitTest` | PASS, 35/35 |
| `./gradlew :app:connectedDevDebugAndroidTest` | PASS, 6/6 en `Pixel_8_API_36` / Android API 36 |
| `./gradlew :app:assembleDevDebug` | PASS |
| `./gradlew :app:assembleStagingRelease` | PASS |
| `./gradlew :app:assembleProductionRelease` | PASS |
| GET desde emulador a `http://10.0.2.2:3212/api/v1/health` | HTTP 200; backend sin cambios |
| `git diff --check` | PASS |

Los tests JVM con MockWebServer cubren forma de los contratos, DTO de errores, configuración ausente sin tráfico, refresh concurrente y rotativo, restauración `/auth/me`, fallos transitorios y terminales, revocación/logout/logout-all, retry único, errores de red/timeout y mensajes de reintento. Las pruebas HTTP simuladas no son pruebas de integración autenticada con LuminoWeb.

Capturas del AVD conservadas fuera de Git en `evidence/mob-2.2/`:

- Splash claro: `splash-light.png`, SHA-256 `ff1dca363baadf9fcdde0828fbd23f49bc7b0bb291eaadbf1fd84ad516470451`.
- Splash oscuro: `splash-dark.png`, SHA-256 `340e41c23c9f7138b859bdd0c0669c254de63257ac67d8cf7c05a5c76f2435cf`.
- Login claro: `login-light.png`, SHA-256 `eede977dc0e5686b0e5ea60b8a2711c5727fc392ee3236878f230f4b5c310ee6`.
- Login oscuro: `login-dark.png`, SHA-256 `4222444aaad79424d8b1002fb47e567ea7e3f310103849a97150a2d87bcbb3fc`.

Las capturas Splash son imágenes de `captureToImage()` del árbol Compose renderizado en el AVD y no incluyen barras del sistema; las capturas Login muestran el AVD completo.

## Dictámenes y límites

- **QA:** PASS técnico focal para integración local.
- **Security:** GO limitado a integración local; no se auditó toda la plataforma.
- **E2E autenticado por rol pendiente:** no se ejecutó login real para STUDENT, GUARDIAN o TEACHER, rechazo administrativo, multirrol ni revocación real porque no hay cuentas sintéticas autorizadas documentadas. No se consultaron bases de datos ni fixtures para obtener credenciales.
- **Riesgo residual:** logout/logout-all limpian tokens locales antes de solicitar revocación remota. Si el access token ya venció, el backend puede no confirmar la revocación del refresh; la UI informa esa condición. Revisar antes de lanzamiento comercial.
- **S-03** sigue siendo requisito obligatorio antes de exponer públicamente el login móvil. Este GO no permite exposición pública ni despliegue.

No se modificó backend, DB, AWS, LuminoWeb ni LuminoIOS. No se reiniciaron servicios ni el AVD. La rama conserva un commit local de cierre; push e integración permanecen pendientes de aprobación visual y técnica del propietario.

## Agentes

- PM/Supervisor: GPT-6 Luna High.
- Developer: GPT-6 Luna High.
- QA: GPT-6 Luna Medium.
- Security: GPT-6 Luna High.
