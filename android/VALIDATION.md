# Evidencia y límites del piloto Android

Fecha de preparación: 2026-12-26. Base de la rama:
`3b1bb8d882748854ac4b1f68f05800e2db8d2c70`.
El objetivo 8 permanece **en curso**. Los resultados de la rama y los artefactos
de CI deben asociarse al commit revisado; esta hoja no acredita una publicación.

| Comprobación | Evidencia disponible / estado |
| --- | --- |
| Web: app, offline, no-skips, lint | Ejecuciones locales pasadas sobre la base web conservada; repetir lint si cambia tooling JS |
| Web: cobertura completa | 122 suites, 1.765 tests; sentencias 86,02 %, gate ≥70 % pasado |
| Web: contrato de release | Verificado v2.8.10 y dos builds deterministas; no se cambian assets cacheados |
| Android: dominio, SQLite, auth, HTTP y temporizador | Primera ejecución de 26 pruebas sin fallos/omitidas; suite ampliada pendiente de cierre |
| Android↔editor web con reglas Firestore reales locales | Suite implementada; ejecución y correcciones en curso; no equivale a Firebase real |
| Android lint y APK | Compilación debug previa y lint pasados; build final firmado pendiente |
| UI instalada y actualización con datos intactos | Pendiente; emulador sin KVM tuvo limitación de recursos durante arranque |
| Pixel 10a y alarmas repetidas offline/bloqueo/Doze | Pendiente de acceso al dispositivo, versión Android y mediciones |
| Cuenta real Android↔PC/PWA | Pendiente; no se han usado datos ni credenciales de producción en las pruebas locales |
| Dos jueces independientes sobre el mismo head final | Pendiente; la supervisión iterativa no sustituye estas aprobaciones |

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
