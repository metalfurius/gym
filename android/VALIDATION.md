# Evidencia y límites del piloto Android

Fecha de preparación: 2026-12-26. Base de la rama:
`3b1bb8d882748854ac4b1f68f05800e2db8d2c70`.
El objetivo 8 permanece **en curso**. Los resultados de la rama y los artefactos
de CI deben asociarse al commit revisado; esta hoja no acredita una publicación.

## Incidencia real de 0.1 y corrección 0.1.1

El propietario informó un rechazo de servidor inmediatamente después del login
en un Pixel 10a con Android 17. Se reprodujo con una cuenta de pruebas nueva:
login correcto, GET de política global 200, GET de política propia inexistente
404 y consulta de rutinas 200, frente a `BeginTransaction` 403
`PERMISSION_DENIED`. Los Commit `verify` de una lectura existente y de una
ausencia devolvieron 200 con el mismo tipo de token Firebase de cliente.

La corrección usa transacciones optimistas completas como el SDK web. Verifica
todo el conjunto leído, no solo los documentos escritos; en particular conserva
el cerrojo de `session_revision` al congelar resultados semanales. Los reintentos
CAS son acotados y no convierten un rechazo de permisos en éxito.

El recorrido manual con código Kotlin real y editor JS real ha completado
**17/17 fases contra Firebase real**, con credenciales privadas y datos
sintéticos. Los APK 0.1.1/versionCode 2, el recorrido instalado y las nuevas
revisiones están en validación. La evidencia histórica de 0.1 que figura debajo
se conserva; no se interpreta como aceptación de la corrección.

| Comprobación | Evidencia disponible / estado |
| --- | --- |
| Web: app, offline, no-skips, lint | Ejecuciones locales pasadas sobre la base web conservada; repetir lint si cambia tooling JS |
| Web: cobertura completa | 122 suites, 1.765 tests; sentencias 86,02 %, gate ≥70 % pasado |
| Web: contrato de release | Verificado v2.8.10 y dos builds deterministas; no se cambian assets cacheados |
| Android: suite completa | 45 pruebas, 0 fallos, 0 errores y 0 omitidas en 7 suites; ejecución local completa pasada |
| Android↔editor web con reglas Firestore reales locales | 11 casos pasados: cola/replay, edición, conflictos, metadatos, backup, borrado y aislamiento; no equivale a Firebase real |
| UI y recreación | 4 recorridos Compose/ActivityScenario pasados: edición de rutina, corrección, avisos repetidos y guardar durante recreación sin duplicar; simulación Robolectric API 28 |
| Android lint y APK | lintDebug y lintVitalRelease pasados; assembleRelease pasado; APK personal firmado y alineado a 16 KiB verificado |
| UI instalada y actualización con datos intactos | Pendiente de dispositivo; emulador sin KVM tuvo limitación de recursos durante arranque |
| Pixel 10a y alarmas repetidas offline/bloqueo/Doze | Pendiente de acceso al dispositivo, versión Android y mediciones |
| Cuenta real Android↔PC/PWA | Pendiente; no se han usado datos ni credenciales de producción en las pruebas locales |
| Dos jueces independientes sobre el mismo head final | Requeridos en la propuesta #130, referidos al SHA exacto; la supervisión iterativa no los sustituye |

La suite local cruzada utiliza el cliente REST Kotlin, SQLite, el editor JS
existente y las reglas del repositorio sin relajarlas. Comprueba guardado y
reapertura de cola, edición en ambos sentidos, cambios concurrentes,
dependencias, tombstone de borrado, metadatos semanales desconocidos, backup y
rechazo de otro propietario. Los datos y tokens son sintéticos y el destino
está limitado a un proyecto `demo-` en loopback.

El piloto de alarmas mide varios descansos manuales consecutivos de 60–180 s.
Con permiso se usa una alarma visible `setAlarmClock`; sin él la entrega es
inexacta y se advierte al usuario. Registrar desfase objetivo/entrega real,
permisos, DND, ahorro, Doze, conectividad, pantalla y resultado por repetición.
Umbral de aceptación con permisos: ≤5 s. No se infiere este resultado de
Robolectric ni de una sola notificación en un emulador.

Pruebas físicas adicionales: revocar permiso, pausar/reanudar, sustituir,
cancelar, pulsar el aviso más de una vez, eliminar proceso, reiniciar, cambiar
reloj y actualizar el APK con la misma clave, conservando borrador y outbox.
Force-stop y No molestar mantienen las restricciones de Android.

## Artefacto personal preparado

APK `0.1.0-pilot`, versionCode 1, minSdk 26 y targetSdk 35. Tamaño: 11.807.158 bytes.
SHA-256: `862e32756f23779f7ec1e78fec3f024f51081d43287236760590873cbc63aa2b`.
Firma v2/v3 verificada, certificado RSA 3072; huella SHA-256 del certificado:
`8c92ae3e5eccea1326bffac2fde54bc9b1772e2faf955ca8bcc40fe1cd52bdee`.
Clave y contraseña se conservan fuera de Git; no se adjuntan al repositorio.
La preparación y firma de este artefacto no acreditan instalación, publicación
ni aceptación física. El código de aplicación coincide con `2a464e5`; los
cambios posteriores de preparación afectan a pruebas, documentación y firma.
