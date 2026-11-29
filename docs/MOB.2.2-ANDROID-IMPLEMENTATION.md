# MOB.2.2 — Networking, autenticación y ajustes Android

**Fecha:** 2026-11-29
**Estado:** integración local completada; QA PASS y Security GO técnico limitado a pruebas locales. No publicar ni integrar.
**Rama:** `codex/mob-2-2-android-networking-auth`
**Base:** `develop` / `origin/develop` en `6b00fa31d77b8843d4ac287749118e41cf79b9d2`.

## Alcance ejecutado

Se implementó networking y autenticación móvil sobre los contratos OpenAPI de LuminoWeb integrados en `2f858626e15c316f03eb952f32812c2122e6d179` y la especificación visual registrada en `Mobile/MOB.2.2-ANDROID-VISUAL-ADJUSTMENTS.md`. LuminoWeb y LuminoIOS no se modificaron.

Contratos consumidos bajo `api/v1/`:

- `POST auth/mobile/login`, solo con `email` y `password`; el cliente no envía rol, institución ni scope.
- `POST auth/refresh` con refresh token opaco rotativo.
- `POST auth/mobile/logout` con `{refreshToken}` y respuesta 204, sin depender de access token. `POST auth/logout-all` mantiene Bearer y no lleva body.
- `GET auth/me` como fuente de perfil, membresías y roles vigentes. No se añadieron endpoints de selección ni se adelantaron dashboards.

La app verifica que los tokens emitidos correspondan a scope `MOBILE` y que el perfil tenga estado, membresías y roles autorizados. Los roles administrativos o desconocidos fallan cerrados. La lógica de autorización sigue siendo autoridad del backend.

## Arquitectura y seguridad

- Kotlin, Retrofit, OkHttp, Coroutines, Kotlin Serialization, Hilt, MVVM y Clean Architecture. DTOs, modelos de dominio y repositorio permanecen separados.
- Dependencias agregadas: Retrofit `2.11.0`, OkHttp `4.12.0`, Coroutines `1.10.2`, Kotlin Serialization `1.8.1`, Hilt `2.60.1`, KSP `2.3.6` y MockWebServer `4.12.0`. Se conservaron AGP `9.5.1`, Kotlin `2.2.10`, compile/target SDK `37` y min SDK `26`.
- Configuración de ambientes centralizada. Development usa `http://10.0.2.2:3215/api/v1/`; Staging y Production requieren `luminoStagingApiUrl` y `luminoProductionApiUrl`. Si falta una URL, el cliente presenta `NotConfigured`, no crea Retrofit ni emite tráfico a un host de respaldo.
- Cleartext se permite únicamente en el flavor `dev` para `10.0.2.2`; manifests de Staging y Production conservan `usesCleartextTraffic=false`.
- Access token solo en memoria. El refresh token se cifra con AES-GCM y clave no exportable de Android Keystore; las preferencias seguras están excluidas de backups.
- El logout móvil conserva temporalmente el refresh únicamente en una cola AES-GCM separada, protegida por otra clave Keystore; vence a las 24 horas, admite hasta 20 entradas y solo se entrega a `POST auth/mobile/logout`. Al llegar al límite, intenta revocar en línea sin encolar y conserva las entradas existentes; si no hay red, muestra la falta de confirmación y no descarta silenciosamente revocaciones previas. La cola no se consulta desde interceptor, authenticator ni restauración de sesión. Se limpia tras 204 y se reintenta al recuperar la red o al iniciar la app.
- El callback de conectividad reintenta cuando la red obtiene `INTERNET` y `VALIDATED`, además de revisar la cola al iniciar la app. El callback no es un job durable: si el proceso termina, el siguiente intento sucede al reabrir la aplicación.
- Refresh single-flight bajo exclusión mutua y rotación persistida. Solo las solicitudes idempotentes de perfil usan OkHttp Authenticator; las operaciones POST de login, refresh y logout no se reintentan automáticamente.
- Un fallo transitorio de refresh se diferencia del 401 original. Timeout, desconexión, 408, 429 o 5xx conservan tokens y permiten reintentar; rechazo terminal 401/403 o perfil inválido limpia la sesión.
- No se almacenan contraseñas ni se registran tokens. No se instaló un proveedor de correo, APNs o FCM.

## Interfaz

Se aplicaron los ajustes visuales de MOB.2.2 a Splash y Login: logo vectorial maestro derivado como `VectorDrawable`, original claro y variante oscura que aclara únicamente los trazados marinos, preservando los turquesas y el fondo transparente; etiquetas externas, placeholders, iconos de correo/candado, campos redondeados, jerarquía de “ACCESO SEGURO”, sombra clara reducida y tokens accesibles para CTA/enlaces. Se retiraron las credenciales de demostración de la UI y el repositorio demo.

Login conserva la acción que informa que la recuperación de contraseña aún no está disponible; no se implementó un contrato de recuperación. La pantalla de sesión solo confirma la sesión y permite logout/logout-all; selectores, navegación completa y dashboards quedan para MOB.2.3.

`logout-all` mantiene el contrato Bearer sin body. Cuando el dispositivo está desconectado, se cierra la sesión local, pero no se simula logout-all con el endpoint de logout individual; el contrato actual no ofrece una revocación de todas las sesiones que pueda reintentarse sin access válido. La cola durable cubre únicamente logout individual MOBILE.

Safe areas, desplazamiento por IME, campos Compose con tamaños escalables `sp` y targets táctiles de al menos 48 dp se verificaron por revisión estática. La prueba interactiva completa no pudo concluirse: al activar TalkBack, Android mostró “Process system isn’t responding”. TalkBack llegó a enlazarse; no se cerró ni reinició el sistema. Se restauraron los ajustes observados previamente: `enabled_accessibility_services=null`, `accessibility_enabled=0`, `font_scale=1.0`. La validación interactiva de teclado, escala tipográfica y safe areas queda pendiente.

## Validaciones

| Comando o evidencia | Resultado |
|---|---|
| `./gradlew :app:testDevDebugUnitTest` | PASS, 38/38 |
| `./gradlew :app:connectedDevDebugAndroidTest` | PASS, 7/7 antes del fix del callback; tras el fix, transición a red validada PASS 1/1. `LoginScreenTest` posterior pasó 3/3 e incluyó ambas capturas finales |
| `./gradlew :app:assembleDevDebug :app:assembleStagingRelease :app:assembleProductionRelease` | PASS, corrida final posterior al fix |
| GET desde emulador a `http://10.0.2.2:3215/api/v1/health` | PASS, HTTP 200 en `Pixel_8_API_36` / Android API 36 |
| E2E HTTP sintético del runtime PR84 | PASS: STUDENT, GUARDIAN, TEACHER, multirrol y multiinstitución autenticaron, consultaron `/auth/me`, renovaron y revocaron; logout repetido 204/204 y refresh revocado 401. Cuenta admin-only rechazada HTTP 401; la ruta global SUPER_ADMIN denegó la sesión multirrol. Las credenciales se leyeron en memoria y no se registraron. |
| `git diff --check` | PASS |

Los tests JVM con MockWebServer cubren forma de los contratos, DTO de errores, configuración ausente sin tráfico, refresh concurrente y rotativo, restauración `/auth/me`, fallos transitorios y terminales, revocación/logout/logout-all, retry único, errores de red/timeout y mensajes de reintento. Las pruebas HTTP simuladas no son pruebas de integración autenticada con LuminoWeb.

Capturas finales del AVD conservadas fuera del commit en `evidence/mob-2.2-final/`:

- Splash claro: `splash-light.png`, SHA-256 `ff1dca363baadf9fcdde0828fbd23f49bc7b0bb291eaadbf1fd84ad516470451`.
- Splash oscuro: `splash-dark.png`, SHA-256 `340e41c23c9f7138b859bdd0c0669c254de63257ac67d8cf7c05a5c76f2435cf`.
- Login claro: `login-light.png`, SHA-256 `677e237c362aa788f830e00ef7ce9430ada6c46e3ebe8eddfb38e489c4218397`.
- Login oscuro: `login-dark.png`, SHA-256 `54fe09c5c8c63b235bb49332bfc94a0bbfc93e96889a294f0e3e4992c8f2ed9a`.

Las cuatro capturas finales son PNG `1080×2400` creados con `captureToImage()` en el AVD Pixel 8 API 36, conservan los árboles Compose de Splash/Login claro y oscuro y no incluyen las barras del sistema. Las capturas anteriores no se sobrescribieron ni se incluyen en el commit.

## Dictámenes y límites

- **QA:** PASS final focal: 38/38 JVM, instrumentación 7/7 antes del fix, callback 1/1 y LoginScreenTest 3/3 posteriores; `git diff --check` PASS.
- **Security:** GO técnico solo para integración local. No se observó elevación por scope ni reutilización de un token pendiente como autenticación; no se auditó la plataforma completa.
- **Limitaciones de sesión:** la cola dura 24 horas y 20 entradas. Si un token expira, la cola está llena o el token no se puede persistir y falla el intento inmediato, el refresh puede permanecer válido en backend hasta su expiración (30 días). `logout-all` requiere Bearer y no puede encolarse con semántica correcta si access expiró o no hay red. El access emitido puede seguir válido unos 15 minutos. La cola se reprocesa al recuperar red mientras el proceso vive o al próximo inicio; no hay job durable. Falta una prueba integrada del `AndroidPendingMobileLogoutRevoker` real con fallo de red y posterior 204.
- **Autenticación real:** el smoke HTTP con perfiles sintéticos validó los contratos backend en el runtime local; no se operó el formulario visual Android con credenciales reales. El emulador confirmó conectividad al health endpoint y las pruebas del cliente móvil usan MockWebServer/test doubles.
- **S-03** sigue siendo requisito obligatorio antes de exponer públicamente el login móvil. Este GO no permite exposición pública ni despliegue.

No se modificó backend, DB, AWS, LuminoWeb ni LuminoIOS. No se reiniciaron servicios ni el AVD. El commit base `1b5101894aa0350cbb4f55940aabd3ee404a586d` permanece intacto; el cierre se guardará en un commit local posterior. Push, merge y MOB.2.3 no se iniciaron. S-03 sigue bloqueando login público; el GO local no identifica el binario cliente y no autoriza exposición pública.

## Agentes

- PM/Supervisor: GPT-6 Luna High.
- Developer: GPT-6 Luna High.
- QA: GPT-6 Luna Medium.
- Security: GPT-6 Luna High.
