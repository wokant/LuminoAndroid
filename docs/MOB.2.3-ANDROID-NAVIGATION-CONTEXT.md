# MOB.2.3 — Navegación y contexto móvil Android

**Fecha:** 2026-11-29
**Estado:** implementación local completada; QA PASS y Security GO técnico local. Sin push ni merge.
**Rama:** `codex/mob-2-3-android-navigation-context`
**Base:** `8a754d7fd50aa661c4ddbcca596c9bf08e6ed280` (cierre Android MOB.2.2).

## Alcance y arquitectura

Se implementó navegación Jetpack Compose/Navigation Compose para Splash/Login, obtención del perfil mediante el contrato existente `/auth/me`, selector de institución y rol, y estructuras iniciales de los portales STUDENT, GUARDIAN y TEACHER. LuminoWeb, LuminoIOS, backend, base de datos y AWS no se modificaron. El formulario Splash/Login se preservó; la aprobación visual final del Login de MOB.2.2 sigue pendiente.

La respuesta vigente de `/auth/me` es la única autoridad para las instituciones activas y sus roles móviles. El mapper limita el cliente a STUDENT, GUARDIAN y TEACHER y excluye ADMIN, SUPER_ADMIN y roles desconocidos. No se incorporaron endpoints ni headers de selección de rol. La elección local solo dirige la presentación; las operaciones futuras deberán seguir autorizándose en backend.

`MobileContextViewModel` selecciona automáticamente la institución y rol cuando cada conjunto contiene una única opción; en otro caso presenta el selector. Cada selección se valida de nuevo con `/auth/me`. El último par usuario/institución/rol se guarda localmente como preferencia sin autoridad de permisos y se vuelve a validar al restaurar sesión. Cambios, logout y contexto revocado limpian la selección; solicitudes antiguas se cancelan y generaciones impiden que una respuesta tardía sobrescriba el contexto vigente. No se almacenan datos académicos.

La navegación contiene rutas de selección y shells iniciales para los tres roles, con cinco destinos de navegación según la terminología aprobada. Los shells no presentan calificaciones, tareas, asistencia ni datos simulados como reales. No se envían solicitudes académicas ni se implementa MOB.2.4.

## Manejo de estado

- Sesión expirada o revocada: el repositorio invalida sesión/contexto local según los contratos existentes y vuelve a Login.
- Institución o rol ausente, suspendido o revocado: el contexto guardado se descarta y se vuelve a consultar el perfil; si no queda contexto móvil autorizado, se presenta el estado sin acceso móvil válido.
- Desconexión y error de servidor: se muestran estados recuperables con acción de reintento; la selección nunca sustituye la comprobación del backend.
- Cambio de institución o rol: cancela trabajos observables del contexto anterior, limpia selección/caché local de contexto y verifica el destino antes de mostrar su shell.

La cola de revocación offline existente de MOB.2.2 queda sin cambios: está separada de sesión/contexto, sirve solo para revocación, no autentica ni alimenta navegación, y conserva sus límites temporales y de tamaño ya documentados en `MOB.2.2-ANDROID-IMPLEMENTATION.md`.

## Cambios principales

- `MainActivity.kt`, `app/LuminoStudyApp.kt`: conexión del flujo y NavHost.
- `auth/domain/model/SessionUser.kt`, `auth/domain/model/AuthMeMapper.kt`: membresías con roles asociados y allow-list móvil.
- `auth/domain/MobileContextStore.kt`, `auth/data/security/PreferencesMobileContextStore.kt`: preferencia de contexto persistida sin permisos; excluida de backups.
- `auth/presentation/MobileContextViewModel.kt`, `MobileContextScreens.kt`: selección, restauración, errores y portales iniciales.
- `auth/data/repository/AuthRepositoryImpl.kt`, `auth/data/security/SessionTokenManager.kt`: sincronización de perfil/sesión y protección frente a operaciones tardías.
- Pruebas unitarias e instrumentadas para selección, navegación, accesibilidad semántica, regresión de sesión y smoke sintético.

Se añadió Navigation Compose y `kotlinx-coroutines-test` usando las versiones compatibles con el catálogo actual; no se actualizaron Gradle, Kotlin, SDK ni dependencias ajenas a la fase.

## Validaciones

| Validación | Resultado |
|---|---|
| JVM focal | PASS, 51/51 reportadas por Developer y corroboradas por QA focal. Incluye selección, cancelación, concurrencia y respuestas tardías A→logout y A→logout→B. |
| Android instrumentado, `:app:connectedDevDebugAndroidTest --rerun-tasks` | PASS, 16 aprobadas y 1 omitida de 17; la omisión es el smoke real que necesita aprovisionar el fixture sintético. XML final: 2/2 tests y 14/15 tests, cero fallos/errores. |
| Integración HTTP con runtime local PR #84, `http://10.0.2.2:3215/api/v1` | PASS reportado por Developer, 1/1 con las seis cuentas sintéticas: perfiles Student/Guardian/Teacher, multirrol, multiinstitución y rechazo admin-only. El fixture temporal fue eliminado en `finally`; no se registraron credenciales/tokens. QA no repitió el smoke ni inspeccionó el fixture. |
| `assembleDevDebug`, `assembleStagingRelease`, `assembleProductionRelease --rerun-tasks` | PASS, corrida final completa, 145 tareas. |
| `git diff --check` | PASS, revisión final QA/Security. |
| Accesibilidad interactiva | Limitada: la activación de TalkBack produjo el diálogo del sistema “Process system isn’t responding”. Se restauraron los ajustes observados y no se reinició ni cerró el emulador. TalkBack interactivo, teclado, escalado tipográfico y safe areas quedan pendientes. Semántica accesible, escalado `sp` y targets táctiles se cubren/revisan en código y pruebas. |

El test sintético instrumentado no se ejecutó en la corrida final porque requiere instalar el archivo secreto en el AVD. La prueba HTTP real anterior se completó con los datos sintéticos autorizados. La suite final no escribió datos backend.

## Evidencia visual

Capturas reales de pantallas Compose en AVD `Pixel_8_API_36`:

- Selector de institución claro/oscuro: `evidence/mob-2.3/institutions-light.png`, `institutions-dark.png`.
- Selector de rol claro/oscuro: `evidence/mob-2.3/roles-light.png`, `roles-dark.png`.
- Shells iniciales estudiante, acudiente y profesor, ambos temas: `evidence/mob-2.3/portal-{student,guardian,teacher}-{light,dark}.png`.

Las capturas se mantienen fuera del commit. QA confirmó que “Calificaciones” aparece completo en dos líneas y que la barra del portal de acudiente usa la superficie correcta en ambos temas.

## Dictámenes y límites

- **QA:** PASS técnico focal. Corroboró 51/51 JVM, fix de sesión tardía y corrección de navegación/contraste del shell de acudiente. Instrumentación final reportada como 16 PASS/1 SKIP; quedó limitada la verificación independiente de fixture/smoke.
- **Security:** GO técnico local. Revisó `sessionEpoch` y generación de tokens; publicación, error y limpieza solo mutan estado cuando la operación y sesión siguen vigentes. Las regresiones A→logout, A→logout→B y refresh 401 cubren los casos relevantes.
- No se autoriza publicación ni exposición pública. S-03 sigue siendo bloqueo obligatorio antes de exponer login móvil.
- La cola de revocación offline conserva los límites MOB.2.2: no es un job durable tras muerte del proceso, puede no cubrir revocaciones si vence o alcanza su límite y falta la prueba integrada del revoker Android ante desconexión y recuperación.
- La navegación de cinco tabs es estructura únicamente; pantallas/datos académicos reales y contratos de rol/institución para operaciones futuras pertenecen a fases posteriores.
- La aprobación visual definitiva del Login de MOB.2.2 permanece pendiente.

No se detuvieron servicios saludables, ni se modificaron repositorios distintos, no hubo push/merge y no se inició MOB.2.4.

## Agentes

- PM/Supervisor: GPT-6 Luna High.
- Developer: GPT-6 Luna High.
- QA: GPT-6 Luna Medium.
- Security: GPT-6 Luna High.
- Especialistas coordinados secuencialmente, máximo uno activo; sin delegación recursiva.
