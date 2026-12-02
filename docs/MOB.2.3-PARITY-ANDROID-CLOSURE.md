# MOB.2.3.PARITY — cierre local Android y sincronización móvil

**Fecha:** 2026-11-30 (America/Bogota)
**Estado técnico:** GO técnico local focal, con QA PASS y Security GO.
**Aprobación visual Android:** pendiente del propietario para Login.
**Publicación:** sin push, PR, merge ni despliegue.
**Rama:** `codex/mob-2-3-parity`.
**Base de fase:** `353de06fbc8f7b2956917106fc82ada97365305a`; commit de cierre se registra en el estado central después de crearlo.
**Referencia iOS:** `Luminoios`, rama `codex/mob-1-3-ios-navigation-context`, commit `f28502d529455df4ec707a2aaf5c6e1594bf367f`, consultado solo en lectura.

## Alcance y conclusión

Se completó el cierre focal de MOB.2.3 en Android: paridad de navegación/selección y shells de los tres roles, retoques visuales pendientes, recursos de texto localizables y revisión de seguridad/sesión. No se añadieron destinos académicos funcionales ni datos académicos ficticios. La matriz `MOBILE-PARITY-MATRIX.md` clasifica las equivalencias y las diferencias pendientes de ambas plataformas.

El backend sigue siendo la autoridad para login, perfil, instituciones, roles y permisos. Solo se admiten los perfiles móviles STUDENT, GUARDIAN y TEACHER. La restauración y selección consultan el contexto vigente; la preferencia local no otorga permisos. No se cambiaron contratos ni otros repositorios.

**GO técnico local** no concede aprobación visual final ni expone la aplicación: la aprobación del Login Android corresponde al propietario y **S-03 continúa NO-GO para exposición pública**.

## Estado inicial

- Rama local creada para la fase: `codex/mob-2-3-parity`.
- HEAD de base: `353de06fbc8f7b2956917106fc82ada97365305a` (MOB.2.3 local anterior).
- Se preservaron los cambios/versiones existentes. El directorio `evidence/` preexistente y sus capturas permanecen sin versionar.
- Emulador autorizado: `Pixel_8_API_36`; backend sintético de referencia: `http://10.0.2.2:3215/api/v1`. La evidencia de integración usa únicamente credenciales autorizadas y no registra secretos.
- iOS fue leído como referencia MOB.1.3 aprobada; no se modificó su repositorio. LuminoWeb, backend, base de datos, infraestructura AWS y servicios tampoco se modificaron.

## Diferencias y correcciones

1. Se alinearon selectores de institución/perfil y los shells de Estudiante, Acudiente y Profesor con la jerarquía móvil aprobada, manteniendo Material 3, navegación nativa, ambos temas, targets accesibles y system insets.
2. Se completó iconografía/etiquetado de destinos. El tab de profesor usa “Notas” para evitar recorte; el título de pantalla conserva “Calificaciones”. iOS mantiene `TabView` con su etiqueta completa: se acepta como diferencia nativa de espacio, conservando el mismo destino.
3. Los shells no presentan información académica de ejemplo como información real.
4. Los textos Android afectados se sirven desde `strings.xml` y `values-en`; no se inicia la fase integral de internacionalización.
5. Splash/Login conserva la identidad gráfica y el logo maestro. Login recibió los retoques autorizados previamente y se conserva en claro/oscuro. **No tiene aún GO visual definitivo del propietario.**
6. La persistencia del contexto es preferencia; cambio, restauración y respuestas tardías revalidan contra `/auth/me` y no superponen una nueva sesión.
7. Security encontró un defecto en el `finally` de `logoutAll`: refresh 401 vaciaba tokens e incrementaba generación, por lo que el guard dejaba el perfil/contexto anterior. Se corrigió la limpieza condicionada a la misma época cuando la generación continúa igual o el token manager quedó vacío. La condición no limpia una generación nueva. La prueba ahora crea perfil/contexto activos y verifica refresh 401 + fallback de logout-all en respuestas 204 y 401; ambos limpian perfil, contexto y tokens.

## Arquitectura y contratos

Se conservaron Kotlin, Jetpack Compose, MVVM, Clean Architecture, Hilt, Retrofit/OkHttp, Coroutines/StateFlow, Kotlin Serialization, Keystore y Navigation Compose. Las responsabilidades por capa y la testabilidad se conservan; las implementaciones nativas no se fuerzan a compartir clases con SwiftUI.

Se utilizaron los contratos existentes de MOB.0.3.R3/R4: login móvil, refresh, `/auth/me`, logout móvil, logout-all y datos de membresías/roles derivados del perfil. No se inventaron endpoints, campos o permisos. El runtime se utilizó localmente y solo con cuentas sintéticas.

Logout distingue revocación remota confirmada, revocación en cola, revocación no encolada con sesión preservada, imposibilidad de revocar remotamente sin refresh y ausencia de sesión. La revocación offline sigue separada del contexto/sesión, limitada temporalmente y no utilizable para login o refresh. No se cambiaron sus límites de MOB.2.2.

## Validaciones

### QA final

La ejecución QA completa previa al último fix registró:

- Unitarias JVM: **60/60 PASS**.
- Android instrumentadas en `Pixel_8_API_36`: **19/19 PASS**, incluidas navegación, accesibilidad semántica y smoke sintético.
- Build `DevDebug`: PASS.
- Build `StagingRelease`: PASS.
- Build `ProductionRelease`: PASS.
- Smoke contra backend sintético: login/perfil para STUDENT, GUARDIAN, TEACHER, cuenta multirrol y multiinstitución; logout remoto confirmado y refresh revocado rechazado; usuario admin-only rechazado.
- `git diff --check`: PASS.
- Secrets: fixture sintético instalado temporalmente para el smoke y eliminado al finalizar; no se detectó en repositorio/logs.

Después de corregir el defecto hallado por Security, QA ejecutó en modo focal `:app:testDevDebugUnitTest --tests com.wokant.luminostudy.auth.SessionNetworkingTest`: **31/31 PASS, cero fallos/errores/omitidas**, incluida la regresión ampliada; `git diff --check`: PASS. Los builds y suites no afectados no se repitieron.

### Accesibilidad

- TalkBack se activó desde UI Android, se aceptó su confirmación y el foco accesible recorrió el campo de correo; el árbol expuso etiquetas como “Logo de Lumino Study”, “Correo electrónico” y “Mostrar”.
- Navegación por teclado y ampliación de fuente `fontScale=1.3` se comprobaron sin enviar formulario; no se observaron textos cortados en Login.
- Pruebas instrumentadas comprobaron labels, descripciones, roles de acción, selección/hittability y títulos/etiquetas en selectores y shells. Escalado tipográfico fue probado también en dichos componentes.
- No se registró un clip de anuncio audible de TalkBack; por ello no se afirma una validación independiente de síntesis de voz. iOS todavía no acredita recorrido interactivo de VoiceOver; queda `IOS_PENDING` en la matriz.
- No ocurrió ANR durante esta validación. Ajustes temporales del AVD fueron restaurados (`font_scale=1.0`, servicios de accesibilidad desactivados y `accessibility_enabled=0`).

### Estados de pruebas

- **Aprobadas:** 60 JVM y 19 instrumentadas completas; 31 JVM focal después del fix; tres builds; smoke sintético; accesibilidad observada indicada arriba; `git diff --check`.
- **Fallidas:** una primera ejecución local del test nuevo falló por una aserción de orden de solicitudes (esperaba refresh antes de login). Se corrigió la aserción para consumir login/perfil primero. La ejecución focal posterior pasó. No se trata de un fallo funcional.
- **Omitidas/bloqueadas:** ninguna en el conjunto final informado por QA. No se volvió a emitir un conjunto completo posterior al fix porque solo era necesario ejecutar la clase afectada; builds/suites completos previos siguen vigentes para cambios no tocados.
- **Pendientes:** revisión visual del propietario; VoiceOver interactivo iOS; S-03 para eventual exposición pública.

## Evidencia visual

Doce capturas Android reales, recién tomadas en el emulador, 1080×2400. Incluyen solo contexto/datos sintéticos:

| Pantalla | Claro | Oscuro |
|---|---|---|
| Login | `evidence/mob-2-3-parity/login-light.png` | `evidence/mob-2-3-parity/login-dark.png` |
| Selector de institución | `evidence/mob-2-3-parity/institution-selector-light.png` | `evidence/mob-2-3-parity/institution-selector-dark.png` |
| Selector de perfil | `evidence/mob-2-3-parity/role-selector-light.png` | `evidence/mob-2-3-parity/role-selector-dark.png` |
| Portal Estudiante | `evidence/mob-2-3-parity/portal-student-light.png` | `evidence/mob-2-3-parity/portal-student-dark.png` |
| Portal Acudiente | `evidence/mob-2-3-parity/portal-guardian-light.png` | `evidence/mob-2-3-parity/portal-guardian-dark.png` |
| Portal Profesor | `evidence/mob-2-3-parity/portal-teacher-light.png` | `evidence/mob-2-3-parity/portal-teacher-dark.png` |

Las capturas se quedan fuera del commit, junto con las evidencias locales preexistentes. La referencia aprobada iOS está en `/Users/leomendez/Documents/Wokant/QA-Evidence/Mobile/MOB.1.3-iOS/` y se preservó intacta.

## Matriz y diferencias pendientes

La matriz compartida adjunta clasifica 15 criterios. El resumen de pendientes es:

- `VALIDATION_PENDING`: aprobación visual final del Login Android, reservada al propietario.
- `IOS_PENDING`: interacción VoiceOver por completar desde la sesión/equipo iOS.
- `NATIVE_DIFFERENCE`: TabView vs. NavigationBar, URLSession vs. Retrofit/OkHttp y Keychain vs. Keystore; se preservan las implementaciones propias de cada OS.
- `NOT_IN_SCOPE`: internacionalización Android completa y módulos académicos.
- S-03: requisito de seguridad independiente que bloquea la exposición pública.

No hay un defecto bloqueante Android de navegación/contexto/sesión identificado en este alcance. No se declara paridad total en accesibilidad de VoiceOver ni aprobación visual de Login.

## Archivos y repositorios

Los archivos fuente exactos modificados se registran en Git. Los grupos incluyen configuración de dependencia de íconos Compose, presentación/contexto y login, gestión de logout/sesión, cadenas españolas/inglesas, pruebas unitarias e instrumentadas, además de esta matriz y este informe. No hay migraciones de base de datos.

No se modificaron Luminoios, LuminoWeb, backend, bases de datos, AWS ni servicios compartidos. No se hizo push, merge, PR, workflow remoto o despliegue. No se inicia MOB.2.3.I18N ni MOB.2.4.

## Dictámenes y equipo

- **QA focal final: PASS.** Incluye validación de regresión posterior al último fix (31/31 clase afectada). Las corridas completas previas de la ejecución permanecen vigentes y se documentan por separado.
- **Security focal: GO técnico local.** No detecta otro hallazgo en el fix. **S-03: NO-GO para exposición pública.**
- **PM/Supervisor:** coordinación y consolidación.
- **Developer:** perfil solicitado GPT-6 Luna High.
- **QA:** perfil solicitado GPT-6 Luna Medium.
- **Security:** perfil solicitado GPT-6 Luna High.
- Especialistas utilizados secuencialmente y máximo uno activo. No hubo delegación recursiva. La telemetría no expone un modelo efectivo por inferencia; se consigna el perfil/configuración solicitada.

## Cierre local

Commit local de implementación/cierre: `f049002145b12eba4014971a6cfbba67e3c1dcac` (`feat(android): close MOB.2.3 parity`). Rama `codex/mob-2-3-parity`, basado en `353de06fbc8f7b2956917106fc82ada97365305a`. No se publica ni integra hasta aprobación posterior. Tras el commit, el árbol versionado quedó limpio; solo permanecen las capturas de `evidence/` sin versionar y excluidas del commit.

**Ejecución activa estimada:** aproximadamente 2 horas, incluidas las revisiones focales y la consolidación documental; el dato es aproximado.
