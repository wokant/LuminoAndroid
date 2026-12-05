# Lumino Study — matriz de paridad móvil

## LS-SP01-08 Calificaciones — aceptación local (2026-12-05)

QA PASS integral local y Security GO integral local para Web, iOS y Android. Android carga/filtro: `7e5eece07d9a46c8b4413e2e73c80345` (Grades HTTP 200×2, fixture filtrada, capturas); Retry: `f6585dc2461c4ee39652d2f7d41b6cfe` (503 → tap real → 200, JUnit 1/1, exit 0, cleanup propio). iOS: `1467f96c37be4abbb108384383ec6826` y `594540539f9e431f82160a313ec212bb`. Web: `5b7da0724eb0462c9e8db55bbc5d3db6` (Grades 200×2, correlación Backend y captura filtrada). La fixture sintética comparte Quiz 1, Mathematics, Period 1, 4.5/5 y comentario pedagógico; IDs son únicos por ejecución.

Limitaciones documentales no bloqueantes: el resumen Android de carga/filtro registra `testCount:0` junto con marcador JUnit PASS, `resultOk:true`, exit 0, etapa completa, capturas y HTTP 200×2; no se conservó stdout/XML y el origen del cero no es recuperable. Web tuvo un falso negativo en el registro de backend detenido; postcheck verificó puerto CLOSED y retiro del contenedor propio. Calificaciones queda técnicamente aceptada localmente, pendiente Pre-CI e integración. No acreditar 8 SP antes del merge; Asistencia no iniciada.

Evidencias restringidas bajo `QA-Evidence/Sprint01/{iOS,Android,Web}/LS-SP01-08/`.

**Corte:** 2026-11-30 (America/Bogota)
**Alcance:** punto de sincronización MOB.2.3.PARITY, con evidencia local de Android y referencia aprobada MOB.1.3 de iOS.
**Estados permitidos:** `PARITY_CONFIRMED`, `ANDROID_PENDING`, `IOS_PENDING`, `NATIVE_DIFFERENCE`, `VALIDATION_PENDING`, `NOT_IN_SCOPE`.

La paridad se determina por escenarios y resultados observables, no por cantidad de archivos, clases o pruebas. LuminoWeb mantiene autoridad visual y de negocio; la implementación iOS aprobada es la referencia móvil secundaria. Ninguna selección local concede permisos: el backend valida cada contexto.

| ID | Área | Comportamiento esperado / aceptación | iOS | Android | Evidencia | Diferencia identificada | Responsable | Acción pendiente |
|---|---|---|---|---|---|---|---|---|
| P-01 | Arquitectura | Presentación, dominio, datos, casos de uso/repositorios y estado separados y comprobables; sin exigir estructuras idénticas entre lenguajes. | `PARITY_CONFIRMED` | `PARITY_CONFIRMED` | `MOB.1.3-IOS-IMPLEMENTATION-2026-11-29.md`; `MOB.2.3-PARITY-ANDROID-CLOSURE.md` | SwiftUI/Combine frente a Compose/StateFlow; diferencia propia de plataforma. | Ninguno | Ninguna para este alcance. |
| P-02 | Identidad gráfica | Maestro SVG oficial compartido, tokens MOB.0.2, logo y superficies coherentes en ambos temas. | `PARITY_CONFIRMED` | `PARITY_CONFIRMED` | Capturas iOS MOB.1.3 y Android en `evidence/mob-2-3-parity/`; `Mobile/tokens.json` | Renderizado nativo del vector difiere por plataforma. | Ninguno | Aprobación visual final del propietario para Login Android sigue pendiente. |
| P-03 | Splash y Login | Mantener identidad aprobada, CTA `#0866C2`/blanco, contraste, estados y campos adaptables. | `PARITY_CONFIRMED` | `VALIDATION_PENDING` | Capturas `login-light.png`, `login-dark.png`; MOB.1.2 iOS aprobada | No hay aprobación visual definitiva del propietario para Login Android. | Propietario (visual) | Obtener aprobación visual Android; no bloquea la integración técnica local. |
| P-04 | Navegación | Destinos y acciones equivalentes para los tres perfiles, texto completo accesible y tabs seleccionables. | `PARITY_CONFIRMED` | `NATIVE_DIFFERENCE` | Pruebas iOS UI de MOB.1.3; `Mob23NavigationTest`; capturas portal Android | iOS usa `TabView`; Android usa `NavigationBar`. Android acorta el tab Profesor “Calificaciones” a “Notas”, conservando el título completo “Calificaciones”. | Ninguno | Mantener diferencia nativa; validar terminología con futuras fases, sin quitar destinos. |
| P-05 | Networking | Consumir contratos backend versionados, errores tipados y cancelación sin reintentos inseguros. | `PARITY_CONFIRMED` | `NATIVE_DIFFERENCE` | Informe MOB.1.3 y pruebas de red Android; contratos MOB.0.3.R3/R4 | URLSession frente a Retrofit/OkHttp y configuración Kotlin/Swift propia. | Ninguno | Ninguna para slice actual; S-03 antes de exposición pública. |
| P-06 | Autenticación | Login móvil, `/auth/me`, refresh, logout y logout-all con sesión MOBILE; sin aceptar roles administrativos. | `PARITY_CONFIRMED` | `PARITY_CONFIRMED` | Smoke sintético Android; `Mob23SyntheticProfilesIntegrationTest`; suites MOB.1.3 | Android añade cobertura instrumentada del perfil admin-only y multirrol para esta ejecución. | iOS | Considerar la cobertura de Android como mejora que puede replicarse en iOS. |
| P-07 | Gestión de sesión | Access token en memoria, refresh protegido, restauración validada y revocación/logout sin carreras ni escalamiento. | `NATIVE_DIFFERENCE` | `NATIVE_DIFFERENCE` | MOB.1.3: Keychain; Android: Keystore y pruebas de `SessionNetworkingTest` | Keychain y Android Keystore son almacenes nativos distintos; ambos aplican autoridad backend. | Ninguno | Mantener por plataforma; S-03 permanece gate público compartido. |
| P-08 | Seguridad | Sólo `STUDENT`, `GUARDIAN`, `TEACHER`; scope backend autoritativo, cola de revocación no autenticante y limpieza segura de contexto. | `PARITY_CONFIRMED` | `PARITY_CONFIRMED` | Security GO focal; smoke/test de admin, logout y revocación | S-03 sigue bloqueando exposición pública del login móvil. | Backend/plataformas antes de publicación | Cerrar S-03 antes de cualquier exposición pública; fuera de este cierre local. |
| P-09 | Instituciones | Mostrar membresías activas derivadas de `/auth/me`, autoseleccionar una opción y revalidar restauración/cambio. | `PARITY_CONFIRMED` | `PARITY_CONFIRMED` | Capturas de selectores y pruebas de contexto en ambos repositorios | Contrato no aporta logo institucional; ambos usan fallback genérico. | Ninguno | Ninguna para el alcance actual. |
| P-10 | Perfiles | Autoselección si hay un rol válido; si hay varios, selección explícita; excluir roles administrativos. | `PARITY_CONFIRMED` | `PARITY_CONFIRMED` | UI tests iOS MOB.1.3; JVM/instrumentación y smoke Android | No hay diferencia funcional relevante. | Ninguno | Ninguna para el alcance actual. |
| P-11 | Reglas de negocio | Backend decide permisos, membresías activas y perfiles; no mostrar datos académicos sintéticos como reales. | `PARITY_CONFIRMED` | `PARITY_CONFIRMED` | Mapper/contexto y shells de ambos repositorios; `/auth/me` | Los shells sólo muestran estructura, no módulos académicos. | Ninguno | Módulos académicos pertenecen a fases posteriores. |
| P-12 | Accesibilidad | Labels/acciones identificables, escalado, foco usable, áreas táctiles y contraste en ambos temas. | `IOS_PENDING` | `PARITY_CONFIRMED` | iOS Dynamic Type XXXL/labels en UI tests; Android TalkBack interactivo + fontScale 1.3 + instrumentación semántica | iOS no ha completado recorrido interactivo de VoiceOver; Android no registró evidencia independiente de anuncio audible hablado. | iOS; Android para evidencia de audio | iOS debe completar VoiceOver interactivo; si Android valida el habla, conservar la mejora como pendiente de iOS. |
| P-13 | Internacionalización | Textos de interfaz con recursos nativos, inglés localizado y longitudes ampliables; glosario compartido como fuente. | `PARITY_CONFIRMED` | `NOT_IN_SCOPE` | iOS usa recursos localizables; Android conserva cambios de texto en `strings.xml` y `values-en` | No se inició la fase integral de I18N Android coordinada. | Ambas plataformas (fase posterior) | Ejecutar I18N coordinada; no bloquea MOB.2.3.PARITY. |
| P-14 | Pruebas y calidad | Suites relevantes, builds de distribución configurables, integración sintética y regresión sin secretos. | `NATIVE_DIFFERENCE` | `PARITY_CONFIRMED` | iOS MOB.1.3: 50 unit + 18 UI; Android: 60 JVM + 19 instrumentadas; 3 variantes release/debug | Cobertura y herramientas difieren, resultados cubren escenarios equivalentes. Android añade prueba de backend real dentro de smoke autorizado. | iOS | Replicar en iOS mejoras de escenarios donde corresponda; Android pendiente solo de QA focal final registrada en el informe. |
| P-15 | Aprobación visual | Login final en ambos temas aprobado por el propietario y alineado con el Design System. | `PARITY_CONFIRMED` | `VALIDATION_PENDING` | Capturas Android y aprobación de iOS MOB.1.2 | GO visual definitivo para Login Android no otorgado. | Propietario (Android) | Revisar las capturas finales; esta decisión queda reservada al propietario. |

## Resumen de cierre

- El cierre técnico local Android se determina con la evidencia registrada en `MOB.2.3-PARITY-ANDROID-CLOSURE.md`; aprobación visual y publicación remota son decisiones separadas.
- MOB.2.3.PARITY no incorpora portales académicos funcionales ni inicia I18N completa o MOB.2.4.
- S-03 continúa en estado **NO-GO público**. No se hizo push, merge ni despliegue.

## Fuentes

- `Mobile/MOB.0.2.B-MOBILE-DESIGN-SYSTEM.md` y `Mobile/tokens.json`.
- `Mobile/MOB.1.3-IOS-IMPLEMENTATION-2026-11-29.md` y capturas aprobadas en `QA-Evidence/Mobile/MOB.1.3-iOS/`.
- `Android/Documentation/docs/MOB.2.3-ANDROID-NAVIGATION-CONTEXT.md` y `Android/Documentation/docs/MOB.2.2-ANDROID-IMPLEMENTATION.md`.
- Código de autenticación/contexto y pruebas versionadas en LuminoAndroid y Luminoios, leídos en modo lectura para iOS.
- Contratos de autenticación móvil y `/auth/me` documentados en MOB.0.3.R3/R4.
