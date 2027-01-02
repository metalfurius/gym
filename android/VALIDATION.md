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
sintéticos. La preparación anterior de la corrección completó **46 pruebas
en 7 suites**, sin fallos, errores ni omisiones, además de lint y
assembleRelease. Ese resultado no sustituye los del head final actual.

La ejecución instalada [51991931139](https://github.com/metalfurius/gym/actions/runs/51991931139),
del commit `a54282547a64ec7d1fc592360f8b05c3bf27b592`, ha comprobado el alta
real, el 403 de la 0.1, el borrador y la cola offline, la actualización a código
2 con autenticación/datos conservados y la sincronización inicial corregida.
El proceso permaneció ausente durante 108.893 ms antes del aviso: la alarma
llegó **91 ms después del objetivo**, sin red, con pantalla apagada y Doze
forzado. Se usaron APK release y una misma clave efímera, separada de la firma
personal. Esta ejecución se detuvo después al localizar el botón de descanso
por su texto exacto; no acredita el segundo aviso ni el recorrido web.

El selector se ha corregido sin cambiar el código de la app. El recorrido
completo y sus informes redactados se registran en las
[ejecuciones manuales de Browser Gates](https://github.com/metalfurius/gym/actions/workflows/browser-gates.yml?query=event%3Aworkflow_dispatch+branch%3Acodex%2Fandroid-native-app).
Cada artefacto identifica el commit, los APK y el dispositivo de su ejecución.
El resultado de Actions y sus artefactos son la evidencia de cada fase; un
paso fallido no acredita los posteriores. La segunda alarma se mide con
instrumentación activa y no se presenta como otra entrega desde proceso frío.

El emulador es API 36: estos resultados no acreditan el Pixel 10a con Android
17 indicado por el propietario. Permanecen abiertas las mediciones físicas y
los casos de permisos, reinicio y demás condiciones del protocolo. Las dos
revisiones independientes deben referirse al mismo head final del PR.

## APK personal de la corrección

APK `0.1.1-pilot`, versionCode 2, minSdk 26 y targetSdk 35. Tamaño: 11.807.158 bytes.
SHA-256: `72d19b99fb365c2f92ad974ece3f1eee603d6d80f90e1fb76507a9b588aa947d`.
Firma v2/v3 y alineado de 16 KiB verificados. Mantiene el certificado de 0.1:
`8c92ae3e5eccea1326bffac2fde54bc9b1772e2faf955ca8bcc40fe1cd52bdee`.
La actualización debe instalarse sobre 0.1 sin desinstalar ni borrar datos.
La clave y la contraseña permanecen fuera de Git.

## Evidencia histórica de 0.1

Los resultados siguientes corresponden a la preparación inicial de 0.1;
no sustituyen los de la corrección ni la aceptación física pendiente.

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

## Recuperación del recorrido instalado

La ejecución del head `c19ff9b45bf65752f1e77db5dc2bf04ae64ebc3a`,
[51995105000](https://github.com/metalfurius/gym/actions/runs/51995105000),
volvió a comprobar la actualización conservando borrador/cola y una alarma
offline desde proceso ausente durante 109.432 ms, con 79 ms de retraso.
El recorrido se detuvo después: el árbol de interfaz todavía mostraba Inicio
al buscar el ejercicio inmediatamente después de pulsar «Continuar
entrenamiento». Esta evidencia no acredita el segundo aviso ni las fases web.
La prueba ahora exige el destino real visible y la misma captura conservada
antes de buscar el control; no modifica la navegación ni los datos desde el test.
Los resultados finales se deben verificar sobre el nuevo head, sin reutilizar
una aprobación anterior ni presentar este ajuste como un resultado pasado.

La ejecución de diagnóstico del head `26dfc216368acfba8c0572a437b4ae1da58b7597`,
[52019207105](https://github.com/metalfurius/gym/actions/runs/52019207105),
comprobó de nuevo la alarma fría offline (59 ms; 109.197 ms con proceso ausente),
pero no estableció en 15 s la condición compuesta de navegación/captura/campo
visible. No permite identificar cuál de sus predicados falló ni afirmar que
Inicio fuese todavía la pantalla actual. La nueva instrumentación separa
destino y captura de la visibilidad del campo tras desplazamiento normal,
registra el motivo preciso y exige que la única pulsación real no esté cubierta
por un snackbar. No aumenta tiempos ni omite la comprobación del valor 70.
Una regresión local sintética adicional cubre reanudar la captura guardada
desde Inicio tras recarga y recreación. Sus resultados quedan pendientes de
la nueva ejecución; no se presenta como causa del fallo una hipótesis sin
evidencia de la interfaz real.

El diagnóstico del head `88f954044930b56f53e9bc66e089a5f95a2d54c4`,
[52021006621](https://github.com/metalfurius/gym/actions/runs/52021006621),
ya identifica la obstrucción real: Inicio conservaba la cuenta y captura
correctas, con Activity reanudada y foco de ventana, pero el snackbar offline
cubría el centro del botón «Continuar entrenamiento». La prueba se detuvo
antes de pulsar, tras comprobar las coordenadas, sin atribuirlo a pérdida
del borrador ni a un fallo de navegación. La alarma fría pasó otra vez
(95 ms; 105.575 ms con proceso ausente).

La ejecución del head `fc58c44f2e5cd0f31511cbde73e31f1ba40a2e9d`,
[52022727983](https://github.com/metalfurius/gym/actions/runs/52022727983),
comprobó la alarma fría offline (88 ms; 108.937 ms con proceso ausente). Un
único gesto normal descubrió el botón, pero sus coordenadas aún variaron
antes del toque: la prueba volvió a detenerse sin pulsar. La captura, cuenta,
foco y Activity se conservaron. Esa evidencia no acredita navegación ni las
fases posteriores, ni distingue por sí sola inercia de scroll de una recarga
de la disposición mientras cambia el estado de sincronización.

La corrección de usabilidad coloca la acción principal de Inicio justo
después de la fecha, seguida del aviso de sincronización, antes de las
métricas secundarias. Conserva textos, callback, estado offline y todas las
funciones. Su altura mínima de 56 dp permite crecer con texto grande sin
recortarlo. No es un cambio de temática ni modifica datos o servicios.

El recorrido instalado exige ahora el botón inicialmente visible, sin
scroll para descubrirlo. Mantiene los límites originales de 5 s para foco,
visibilidad y estabilidad geométrica, un único toque físico libre de
obstrucciones, 15 s para el destino/captura y la comprobación del valor 70,
el segundo aviso y el recorrido web. La nueva regresión local sintética usa
320 dp y fuente al 150 %, comprueba el aviso offline realmente visible,
texto sin recorte y toque real a la misma captura sin descartar el aviso.
Las nuevas pruebas y artefactos siguen pendientes del head final; no se
presenta la ejecución fallida como una aprobación ni como aceptación física.

La suite del head `055301fa0c3896fcfa91ebfbf5b321df11d32355`,
[52024669155](https://github.com/metalfurius/gym/actions/runs/52024669155),
completó las 47 regresiones anteriores, pero falló en la nueva comprobación
de texto sin desbordamiento a 320 dp y fuente al 150 %. La anchura real,
fuente, visibilidad del aviso y punto de toque libre sí se verificaron. No
se omite el requisito: el diagnóstico registra tamaño, restricciones,
párrafo y líneas del texto fusionado y no fusionado para distinguir una
limitación de medidas de un recorte real antes de modificar el diseño.

El recorrido instalado de ese mismo head,
[52024731610](https://github.com/metalfurius/gym/actions/runs/52024731610),
comprobó el botón inicialmente visible sin scroll, un toque físico y la
misma captura con valor 70. La alarma fría llegó a los 99 ms después del
objetivo tras 106.973 ms con proceso ausente. También superó la comprobación
de la segunda alarma offline con instrumentación activa, pero no conservó
su desfase exacto en el artefacto porque el informe final era posterior.
Falló al intentar forzar `ActivityScenario.moveToState(RESUMED)` desde Inicio
del sistema tras apagar/encender pantalla. No se acreditan guardado ni web.

La prueba usa ahora la entrada registrada MAIN/LAUNCHER de la app, sin extras
de captura ni flags que borren la tarea, y comprueba paquete en primer plano,
Activity reanudada/con foco, sesión/cuenta/captura y valor 70 antes de guardar.
No equivale a una pulsación física del icono ni del aviso; sí ejerce la entrada
normal y sus callbacks reales en lugar de fijar el estado del ciclo de vida.
Se conservan los límites de alarmas y las fases de sincronización/web. Los
informes parciales solo contienen geometría, fases, tiempos y booleanos
sintéticos y sobreviven a un fallo posterior; no sustituyen el éxito completo.

El diagnóstico del head `a3a395d6a98e6c87a2069d4d10d481a82fc672a6`
([52026460070](https://github.com/metalfurius/gym/actions/runs/52026460070),
segundo intento tras un 429 de dependencias) midió el texto de 23 caracteres
como una línea de 23 px, caja 24×36 y párrafo 200×36. Solo falló el eje
horizontal; no había límite de altura. Coincide exactamente con el código
oficial Robolectric 4.14.1: su modo gráfico LEGACY predeterminado sustituye
la medida de texto por el número de caracteres. El test de accesibilidad,
únicamente ese método, usa ahora GraphicsMode.NATIVE y conserva todas las
comprobaciones de 320 dp, 150 %, aviso real, texto sin desbordamiento y toque.
Se registran también medidas correctas al pasar; no se reduce tipografía ni
se modifica la app para acomodar una medida simulada. La nueva prueba y el
recorrido instalado completo deben aprobar antes de cualquier entrega.

Una fase instalada separada verifica además el texto real del emulador API 36
con viewport de 320×640 dp y fuente al 150 %. Exige aviso offline visible,
control inicial estable, completo y libre de obstrucciones, texto sin
recorte y un toque físico a la misma captura/valor 70; guarda métricas y dos
capturas de pantalla sintéticas. Se restauran y verifican los overrides
originales de tamaño, densidad y fuente, incluso ante fallo, antes del
recorrido principal y de medir su segunda alarma. Un fallo al restaurar
impide continuar. No se cambia reloj, producto, identidad ni cuenta personal.
Esta nueva evidencia sigue pendiente del head final.


## Piloto de fiabilidad aceptado y siguiente corte de chrome (2026-12-27)

El head final `b5f96e16eff885871de5899f85476deb59b9effa` aprobó las 48
pruebas nativas y los cuatro recorridos instalados requeridos. Se integró
como `7041b6099fb49da786757b4cdd53f74a47f2d738`, con árbol completo idéntico.
Los ocho workflows de main, Pages y dos barridos canónicos fueron positivos;
el APK sin firmar de main es idéntico byte a byte al candidato aprobado.
La [evidencia exacta y sus capturas](evidence/2026-12-27-pilot-reliability.md)
distingue emulador, alarma fría/caliente, entrada launcher y límites físicos.

Sus capturas reales de 320 dp / 150 % muestran una acción principal ya
legible y libre, pero iconos de estado oscuros sobre fondo oscuro y etiquetas
de navegación partidas dentro de palabras. El corte 0.1.2 no cambia la
identidad visual ni el backend: usa el detector del tema propio en
SystemBarStyle.auto, manteniendo los scrims/contraste de AndroidX, y un
contenedor Material3 sin huecos fijos solo bajo 360 dp. Conserva los
NavigationBarItem estándar, tamaño tipográfico, etiquetas y semántica.

Las regresiones sintéticas usan el renderizador NATIVE para texto real a
320 dp / 150 %, destinos completos de al menos 48 dp y toques a las cinco
pestañas en ES/EN. Los casos API 28 verifican el tema de la app frente a cada
tema del sistema, colores de scrim, cambio desde Ajustes y recreación.
Una nueva fase instalada independiente verifica en API 36 las mismas
etiquetas/destinos, iconos y contraste mantenido, con dos capturas reales de
Inicio en claro y oscuro. Cambia idioma/tema por sus controles normales y
los devuelve a ES/oscuro. El recorrido original de actualización, entrada
principal sin scroll, alarma fría y repetida, captura, sincronización y web
sigue siendo obligatorio con sus límites intactos. Se restauran y verifican
los overrides originales antes de la segunda alarma.

Cada nuevo head requiere CI, los cinco recorridos instalados y dos jueces
independientes sobre ese SHA. La evidencia 0.1.1 no es aceptación 0.1.2 ni
valida el Pixel físico, una pulsación real del aviso o un APK firmado
personalmente. La firma conserva la identidad existente y queda separada.


### Diagnóstico de navegación y asignación medida

El head `5d1cb14d3f7d0b78ce8ebbf9f07790577f7fd84b` mantuvo el gate estricto y
registró las cinco etiquetas antes de fallarlo. Native
[52034436794](https://github.com/metalfurius/gym/actions/runs/52034436794),
segundo intento después de 429 antes de tests, completó 50/51. Artefacto
`17945469261`, 47.997 bytes, SHA-256
`5f073d1225b88ef84ef29f450fefb553b816f5252cfeaaaa5fcea4cd828ec612`.
Instalado [52034462928](https://github.com/metalfurius/gym/actions/runs/52034462928),
artefacto `17946261422`, 37.293 bytes, SHA-256
`1134a2a5cb2d17b5df703154ebadf3c6446ecb77bf4247f652cb40679429d117`.
Su captura real de Inicio a 320 dp / 150 % tiene SHA-256
`dedffc8a36e3f9adb943f87519188fc7994d8a77b400a61ff4eb5b7dfd0f5e71`.
Los iconos de sistema ya son blancos y legibles. La alarma fría midió 221 ms
tras 106.199 ms sin proceso; la configuración se restauró exactamente. El tour
falló después, por tanto no acredita los cinco recorridos.

Se distinguieron dos causas. Progreso realmente parte 7+1 caracteres en API 36:
intrínseco 68,5 px frente a ranura de 64 px. En Robolectric también Historial
parte 8+1 (65,5 px). Las etiquetas cortas Hoy/Rutinas/Ajustes sí están completas
con tamaños 30/56/57 px y todos sus caracteres visibles, pero la semántica crea
párrafos de 64 px y marca overflow de anchura. Coincide con el código fijado de
Compose 1.8.0: `ParagraphLayoutCache.slowCreateTextLayoutResultOrNull` recompone
MultiParagraph con el maxWidth original y devuelve el layoutSize estrecho;
`TextLayoutResult.didOverflowWidth` compara ambos. Fuentes primarias exactas:
[foundation 1.8.0](https://dl.google.com/dl/android/maven2/androidx/compose/foundation/foundation-android/1.8.0/foundation-android-1.8.0-sources.jar)
y [ui-text 1.8.0](https://dl.google.com/dl/android/maven2/androidx/compose/ui/ui-text-android/1.8.0/ui-text-android-1.8.0-sources.jar).

La corrección productiva asigna ranuras compactas a partir de TextMeasurer con
el mismo labelMedium de 10 sp y escala actual, mínimo 48 dp. Conserva primero
el ancho medido, reparte el sobrante sin perder píxeles, y mantiene cada item
Material3 original dentro de un Row de anchura propia. La etiqueta ocupa su
ranura y se centra; no cambia texto, tipografía, tamaño ni el gate de overflow.
La nueva comprobación exige además todos los caracteres visibles sin ellipsis
y límites de glifos dentro de la caja real. Los tamaños insuficientes permiten
envolvimiento honesto en lugar de reducir texto o forzar una línea falsa.

La suite añade el viewport normal de 411 dp / 100 %, el límite de 360 dp /
150 % sin discontinuidad, cuatro escenarios puros
de asignación y los tours ES/EN en claro/oscuro. El test instalado conserva
cinco fases y sus límites; repite el tour de chrome en anchura normal dentro
del preludio de verificación de actualización, después de restaurar display
y antes de cronometrar la segunda alarma. Registra ocho capturas de Inicio
sin datos de cuenta en pantalla, dos JSON de chrome y todos los recorridos
previos. Estos nuevos criterios requieren resultados del candidato exacto;
no se convierten los fallos anteriores en aprobación ni se renueva la firma.


### Separación explícita de QA nativa y matriz de navegador

El head `78e30e71971dffa161ae5df71b30847421b32a16` completó los diez
workflows ordinarios, incluido Firefox/Windows, y las cinco fases instaladas
con los tours de chrome. Su ejecución manual
[52038495484](https://github.com/metalfurius/gym/actions/runs/52038495484)
conserva estado global fallido: la copia redundante de Firefox/Windows falló
al arrancar Gecko antes de abrir el contexto de la app, tanto en el intento
inicial como en el único reintento autorizado. Los artefactos se conservan y
no se reclasifican como aprobados. El recorrido nativo correcto no se repitió
en ese reintento.

Para separar ámbitos sin reducir cobertura, `browser` omite su matriz solo
cuando coinciden `workflow_dispatch`, la rama exacta
`codex/android-native-a11y`, `android_native_qa=true` y las otras dos opciones
QA en `false`. Ese resultado es no aplicable al modo nativo, no ocho tests
aprobados. PR y push conservan todos los casos, y un manual predeterminado,
otra rama o indicadores mixtos no usa la exclusión. Se mantienen byte a byte
el cuerpo de la matriz, sus comandos, sandbox, navegadores fijados, permisos,
los otros opt-ins y el workflow nativo llamado. La regresión evalúa la
expresión real en las 160 combinaciones de cinco eventos, cuatro referencias
con grafía canónica y tres booleanos; exactamente una omite la matriz y exige el gate nativo.

Este cambio de workflow no cambia código, versión, alarmas ni firma de la
app. La aceptación requiere diez workflows ordinarios nuevos, los ocho
browsers reales y las cinco fases instaladas en el nuevo SHA, además de dos
revisiones independientes. No reutiliza un resultado anterior ni acredita la
prueba física en Pixel/Android 17 o una distribución firmada.


## Crono, primer corte de diseño (2026-12-27)

El piloto de accesibilidad 0.1.2 quedó aprobado con los diez workflows de PR
y las cinco fases instaladas en el SHA `4e00648854d3f257d6ab116e613fae1fe3ec8745`,
[run nativo exclusivo 52042122761](https://github.com/metalfurius/gym/actions/runs/52042122761).
El merge `68afd2117b4df14f6713150485b0e3b66c403425` conservó el árbol completo
`ecf5a963c1c2e8cb511ab7543721f194860ad82e`, los ocho workflows de main y Pages.
Native main necesitó un único reintento por 429 de Maven antes de compilar o
probar; su intento 2 verificó 57 casos y el mismo APK sin firmar
`9b2e04a1c5543b68a6339bb98048a636834ae1541b653569a7f1d9ec2d85ec1c`.
El piloto no acredita firma personal ni el Pixel físico.

El siguiente candidato 0.1.3/código 4 aplica el concepto Crono elegido por el
propietario. Oscuro bosque/lima y claro coherente, cabecera compacta, navegación
accesible sin indicador morado, Inicio orientado al entrenamiento y cifras
numéricas reales. Los campos diferencian explícitamente peso corporal, carga
por serie y repeticiones. El arco representa tiempo restante real; el texto
medido, estado pausado/cumplido y las acciones se conservan. Sin animación
continua nueva, fuente externa, cambio de identidad, esquema o lógica de alarma.

El gate manual se traslada exclusivamente a `codex/android-native-crono` en los
dos predicados originales, sin ampliar ninguna autorización ni omitir la matriz
ordinaria. Las regresiones mantienen los hashes del cuerpo original y de los
otros jobs; se actualiza el hash del prefijo por la única rama sustituida.
Los cinco recorridos instalados mantienen el cold/warm, límites, datos y
round-trip. Se añaden capturas de consola y arco activo, toque real y modificación temporal
de valores sintéticos restaurados antes del round-trip,
las cuales necesitan resultados de este SHA; no se anticipa su aprobación.


### Diagnóstico de CI del primer candidato Crono

El SHA `bd5ef66c49e4ff8e7490526eedc1213613386d1c`, ejecución ordinaria Native
[52060322492](https://github.com/metalfurius/gym/actions/runs/52060322492),
compiló las clases y produjo 61 casos. Intento 1, artefacto `17956910040`
SHA-256 `ece3cd28e9eb9d0c73e82cab40084f54135da923f0057ad8e7e5a460d0d43c37`:
20 aprobados (incluidos los dos CronoStyle), 41 fallidos durante la descarga
de `android-all-instrumented:9-robolectric-4913185-2-i7` por HTTP 429. No hubo
APK ni verificación del render para esos 41 casos.

El único reintento autorizado, artefacto `17956437281` SHA-256
`d7076e73bb0843514f38394d950b6cdbb000cf1d54b8be5492abb0c670a25f97`,
ejecutó 61/6 fallos reales: tres pruebas antiguas de chrome encontraron la
preferencia clara en vez de oscura antes de medir etiquetas; una prueba antigua
no encontró la pestaña Rutinas en ES. El nuevo recorrido EN/claro había
cambiado preferencias persistentes en el mismo fixture y el teardown solo
restauraba fuente. El botón Entrenar del recorrido normal medía 223×40 dp;
el compacto sí alcanzó los valores de entrenamiento persistidos pero agotó
5 s tras el toque de confirmar descanso. Ese artefacto no registró la geometría
ni estado del diálogo, por lo que no demuestra la causa del timeout.

La corrección aísla la base de datos de las pruebas Crono en un directorio
sintético distinto y restaura idioma/tema/descanso/borrador aun ante fallo.
El botón Entrenar tiene mínimo visible 48 dp. El diálogo de descanso conserva
advertencias y callbacks pero permite desplazar su cuerpo limitado y deja sus
acciones visibles con targets mínimos. Se toca el campo de duración, se comprueba
el valor editable y se usa el token de **la ventana del diálogo** para ocultar
el teclado (no el de Activity). Se exige un único toque a la confirmación
completa, cierre y estado real persistido; la prueba instalada verifica insets
reales y conserva la referencia al temporizador y su plazo original. Se recogen
diagnósticos sintéticos si vuelve a fallar. No se cambia la lógica de temporizador,
no se reduce ningún gate ni se reclasifican los intentos fallidos.


La siguiente verificación `6118d8d1fa98967804a91cefd31aeb9c19f06d09`, Native
[52061983049](https://github.com/metalfurius/gym/actions/runs/52061983049),
artefacto `17957290962` (SHA-256
`852a324e37655d837affc1aaec8dffea10d30e953a889e3271138b993e334912`),
produjo 55/61: el nuevo diagnóstico compacto demuestra confirmación real
(190×48 dp dentro de diálogo 320×522), temporizador persistido de 45 s en
marcha y VM de 45 s, sin error de aplicación; el árbol posterior era Activity
sin el diálogo. La espera compuesta no pasó y no se verificó pausa/continuación.
En normal EN/claro se llegó a la acción de descanso pero el `waitForIdle`
global posterior a abrir el modal detectó `AppNotIdleException` durante 60 s;
el propio teardown, que usaba `runOnIdle`, también agotó 60 s y no pudo
restaurar estado. Los cuatro tests antiguos volvieron a observar preferencias
iniciales distintas de las esperadas. El hecho de aislar el fichero Crono no
prueba aún el origen exacto de ese estado en otras pruebas; no demuestra una
regresión de contraste, navegación o reloj.

La corrección siguiente es solo del harness sintético: antes de congelar el
reloj virtual se revela la acción real; se avanzan frames finitos y solo se drenan
mensajes ya vencidos del looper de Robolectric, sin adelantar su reloj, durante el
modal y temporizador, se comprueba cada cláusula persistida y publicada en
hilo UI sin esperar idle global, el cierre de la ventana original y ausencia
de semántica del diálogo. Se usa desplazamiento normal del listado a su panel
de descanso y toques reales con target/viewport/overlay comprobados; arco
muestreado, pausa, reanudación con generación nueva y cancelación se validan
contra el estado real, sin modificarlo por test. El teardown usa hilo UI sin
idle y preserva el error original. Las suites sintéticas anteriores fijan ES y
oscuro una sola vez antes del recorrido, no durante recreación, y mantienen
los mismos criterios de estado y render. No se cambian los límites de espera
ni ningún byte de la aplicación respecto de `6118d8d`; los cinco recorridos
instalados y respectivas capturas siguen pendientes de prueba nueva.


El SHA `37a3dafe5a5a7e4ab3a9c63580e661704c2a3e2f`, ejecución Native
[52063740704](https://github.com/metalfurius/gym/actions/runs/52063740704),
artefacto `17958055779` (SHA-256
`a3150250c5e7a254b6a17c401060567994680b9767f73703de128bc60439747d`),
produjo 56/61 casos en 11 suites. El recorrido Crono compacto completo
(320 dp, 150 %, ES/oscuro) pasó los campos, confirmación real de 45 s,
arco, pausa, reanudación y cancelación. En el normal EN/claro, después del
toque para abrir el modal y el avance de frames finitos, la lectura de
semántica de su raíz en línea 153 produjo `AppNotIdleException` (60 s), antes
de editar la duración. Cuatro casos antiguos abortaron su precondición
explícita: su ViewModel recibió `CronoApplication` y no la clase configurada
`EditorApplication`. Esto acredita contaminación real del fixture en el
proceso de test reutilizado, no un fallo de contraste o datos de producción.

Aislamiento del siguiente gate: Gradle `Test.forkEvery=1` con el límite de
un proceso concurrente ya existente. Ambos recorridos Crono usan exactamente
el mismo harness, ahora en dos clases concretas con su configuración gráfica,
qualifiers y aplicación explícitos. Se añade la precondición de identidad
entre la aplicación del VM y la de Robolectric en las tres suites afectadas,
además del propietario y base Crono aislada. Se registran IDs del worker
y clase sintética para acreditar procesos distintos (y dimensiones Crono),
sin datos de cuenta reales. Se conservan los 61 casos (ahora 12 suites) y cada assertion,
plazo, callback y datos observados. No se filtran pruebas ni se cambia el
workflow, el producto o la prueba instalada. La documentación oficial de
Gradle describe el aislamiento por clase para estado estático del framework
que no se reinicializa; el resultado de un worker separado para EN/claro
todavía debe demostrar que su modal es estable.


El SHA `f328c85170ada64d4619e34d8132376a873db4b6`, Native
[52064755775](https://github.com/metalfurius/gym/actions/runs/52064755775),
artefacto `17957284392` SHA-256
`8bb5b8b8751b08d72840796c797d6c89ec72efa7f6cb0af34a67a8165b4d8b53`,
produjo 53/61 en 12 suites. Los workers 1 y 3 confirman separación de las dos
variantes Crono; compacto pasó por segunda vez, EN/claro en worker aislado
falló exactamente en el acceso a semántica del diálogo (109526 intentos en
60 s). Los siete fallos nuevos de identidad de suites antiguas son instancias
distintas de la misma clase EditorApplication: varias ejecuciones reutilizan
el mismo objeto previo en el VM mientras RuntimeEnvironment informa una
nueva aplicación. No se retira esa comprobación. La revisión de fuentes
fijadas Lifecycle 2.9.0 y Activity 1.10.1 identificó la causa: el factory
SavedStateViewModelFactory por defecto delega en AndroidViewModelFactory
getInstance(application), singleton que captura la primera Application;
GymViewModel tiene solo constructor Application. MainActivity usa el
constructor público del factory para su Application actual, sin cambiar el
ViewModelStore ni la retención. Las recreaciones comprueban ahora identidad
del VM, aplicación real y propietario retenidos. Los workers y las 61
pruebas ordinarias se conservan. El harness EN registra estado real de
ventana/attach/layout antes del acceso que falla, sin modificar idleness.

Diagnóstico instalado adicional autorizado, no sustitución de una prueba roja:
la sexta fase ocurre **después** de los dos avisos offline originales, guardado
y hash local confirmados, **antes** del readback/edición/cleanup web existente.
Sobre la misma cuenta de QA y rutina sintéticas, sin nuevas cuentas ni
escrituras en servidor, crea por UI otro borrador sin enviar; EN/claro real,
anchura normal, toques y campos 70/12,5/8, ventana enfocada y teclado oculto,
confirmación única de 45 s, plazo de 5 s para disco/VM e identidad del
temporizador, arco muestreado, pausa estable durante al menos un segundo real,
reanudación con generación nueva y cancelación. Los controles nucleares de
entrenamiento tienen targets de 48 dp o más; los de preparación/restauración
de preferencias conservan el toque físico visible y no obstruido del gate
chrome existente. Descarta solo ese borrador
por UI, restaura preferencias por UI y rest.duration/red del fixture; verifica
que el registro guardado, cola y fichero congelado exactos no cambiaron. Se
guardan diagnósticos incluso ante fallo y cuatro PNG+JSON requeridos ante
éxito. No se adelanta ni sustituye el aviso warm original; no se guarda la
segunda captura. El readback, edición y limpieza web siguen siendo obligatorios.
Un fallo de fase conserva el resultado rojo y los artefactos parciales;
como hasta ahora, no acredita la limpieza remota que todavía no ocurrió.
No se anticipa ningún resultado de la sexta fase ni se acepta un gate
ordinario rojo; toda entrega sigue sujeta a dos jueces y CI exacta.


El SHA `022111aef8d656d477869f2710611b805d271b84`, Native ordinaria
[52066493097](https://github.com/metalfurius/gym/actions/runs/52066493097),
artefacto `17958757504` SHA-256
`d28fca084dd47911568b6dcd99f98ca9c862e4fdf25937b9ea23224c927f277c`,
produjo 60/61 en 12 suites. Los 6 Editor y 5 Chrome pasaron los nuevos
guards de identidad, dueño y retención tras cambiar el factory. Solo EN/claro
falló en la lectura de semántica de raíz: diálogo nuevo y mostrado, root real
adjunto/resumed de 411×316, `layoutRequested=false` pero
`hasPendingMeasureOrLayout=true`; root Activity 411×891 no tenía trabajo
pendiente. La revisión de fuentes fijadas Compose UI1.8 y Robolectric4.14.1
explica el desajuste: el idling de Robolectric solicita layout pero no tiene
el draw real que completa la colocación pendiente. La API pública exclusiva
de pruebas `RootForTest.measureAndLayoutForTest()` de Compose ejecuta el
measure/layout real pendiente con las restricciones actuales, sin fabricar
medidas ni reiniciar el registro. Se invoca **una vez**, solo si la raíz
del diálogo nuevo mostrado/adherido/resumed tiene dimensiones reales no
cero y trabajo pendiente; se exige que siga siendo válida y no tenga layout
pendiente antes de las mismas assertions de semántica, toques y temporizador
del recorrido completo. Sin ampliar esperas, inyectar foco, tocar producto
ni eludir idleness.

El diagnóstico instalado del mismo SHA
[52066568663](https://github.com/metalfurius/gym/actions/runs/52066568663),
artefacto `17958164632` SHA-256
`edeb4fd2cf14eeeda0373ded94d0550b7686874da6969692db06afd2522293f0`
(1.328.617 bytes), se completó con los seis `OK (1 test)` en API36, candidato
código4, misma firma efímera de QA para candidato/base/instrumentación.
Cold 83 ms tras 105471 ms de proceso ausente, warm 7 ms; round-trip del hash
`66e93b08fbaf9387c75f66031d7bd33f7c794cb896cf0f24e17769e5ba8cbf57`,
reapertura launcher, sincronización, edición web y limpieza verificados.
EN/claro real 411 dp/1.0: confirmación focalizada 45 s y arco real
0,99556 frente a fracción calculada 0,98891; pausa estable 1,1 s, reanudación
con generación nueva, cancelación, descarte y restauración de preferencias,
duración/red y sesión original. Esto confirma el modal real frente al fallo
exclusivo del harness anterior; **no acepta el test ordinario que falló**.

La inspección efectiva de los PNG de ese artefacto encontró dos defectos de
evidencia (no de los recorridos de interacción que pasaron):
`native-live-qa-compact-workout.png` todavía mostraba Inicio tras la transición
a entrenamiento, y `native-live-qa-en-crono-fields.png` aún mostraba el teclado
sobre los números pese al check de insets. Las capturas no se retocan ni se
reclasifican. Para la siguiente prueba real se exige la misma sesión/captura,
título y valores visibles con bounds reales en la ventana de accesibilidad
de Android, dos observaciones estables, y callback público de frame
commit del decor hardware real tras una única invalidación normal. El frame
commit prueba envío al swap chain, no se presume scanout; se comprueba de
nuevo la sesión/texto y se toma el PNG completo para revisión visual de los
dos jueces. En EN se exige ventana real de aplicación, ausencia de ventana
IME e insets ocultos; como máximo un Back si la IME sigue visiblemente
presente tras el asentamiento normal, y se restaura el flag de ventanas.
Los nuevos recibos de frame/IME son obligatorios y cada comprobación de
preparación de captura queda en 5 s, sin cambiar los gates de interacción,
plazos de alarma o datos.

Próximos candidatos de polish independientes (no bloquean este corte ni
son funcionalidades nuevas): el punto de parada Material a la derecha de
la barra semanal con 00/03 puede sugerir avance; en rutina sin objetivo
de repeticiones aparece «Objetivo: 1 series · reps» / «Goal: 1 sets · reps».
Se ven respectivamente en `native-live-qa-default-dark.png` y
`native-live-qa-en-crono-running.png` del artefacto anterior, solo datos de
fixture. Corregir representación de objetivo vacío/pluralización y punto
de progreso de manera acotada en siguiente revisión tras aceptar Crono.


La prueba ordinaria `92aebd8e688977725432019f5f4c0fdc4aadd0ce` Native
[52068744174](https://github.com/metalfurius/gym/actions/runs/52068744174),
artefacto `17960285503` SHA-256
`e23f1c1a250c6cb5bc0e1424e600c7726ff93d07890f3afe99a0c935337045d6`
produjo 60/61. El método público sí completó el layout inicial real
(pendiente true→false, mismas 411×316). Pasaron lectura de semántica del
diálogo, campo duración mostrado y geometría; el siguiente `AppNotIdleException`
se produjo en `assertIsFocused` después del toque físico al campo y frame
finito (línea 194), antes de escribir el valor. No se ha omitido ni declarado
aprobada esa interacción. El harness aplica el método documentado pendiente-only
una sola vez por transición real conocida: apertura, toque de foco, edición y
ocultación IME, siempre la misma raíz del diálogo real aún mostrado/adherido
y con geometría existente, prueba de pending antes y después y sin forzar
foco, medir otra ventana, repetir toques, modificar plazos o saltar idleness.
Los checks originales de foco, valor editable, geometría, tiempo, resto de
controles y los 61 casos siguen intactos; compacto no usa el helper. La nueva
prueba instalada de las capturas sincronizadas sigue pendiente del SHA final.


El SHA `dcba0796dbe93717b8b2c9ee1941b9fcf1472efc` obtuvo 61/61 casos
ordinarios sin skips en 12 suites, los cuatro eventos con pending real
true→false y las diez workflows ordinarias / ocho browsers verdes. Native
[52069768274](https://github.com/metalfurius/gym/actions/runs/52069768274),
artefacto `17959199945` SHA-256
`bcd4a5c4d7e17ea77fc562f70afa67ecbc8386013073a9ed9c52439ddab3d008`.
APK sin firma 11.804.331 bytes,
`62f14e9f4c963710ae35d4e494cf2a011c4f38796066c9f233396570ac197136`,
paquete es.codeoverdose.gym código4/0.1.3-pilot.

La siguiente ejecución instalada
[52070883856](https://github.com/metalfurius/gym/actions/runs/52070883856),
artefacto `17960104913` SHA-256
`b047ad5c22e9c2472215829045f2c6a0357ed1707a7f55036003389fe0a33ea3`,
acreditó las cuatro primeras fases, frame real compact + título/70 visibles
(`native-live-qa-compact-workout.png`, revisado visualmente: entrenamiento
y 70 arriba de snackbar), cold95 ms tras110980 ms ausente, warm11 ms,
launcher y guardado original. EN falló antes de la captura de campos en
`check(device.pressBack())` (línea886). Había ventana IME observada por
accesibilidad, después del check original de insets ocultos. El retorno
booleano de UiDevice es acuse de evento de ventana, no prueba del destino
del toque; esta ejecución no demuestra ni cierre de teclado ni ausencia
de navegación. Tampoco acredita readback/edición/cleanup web siguientes.

Se corrige exclusivamente la preparación de captura: si los insets ya
indican IME oculta y aún hay ventana accesible saliente, **no enviar Back**;
esperar desaparición real. Único Back solo con app visible, ventana IME
real visible e insets actuales confirmando IME visible, después de asentarse.
Se espera naturalmente bajo el mismo plazo hasta ausencia real o dos
observaciones estables de IME visible e insets activos; solo con una última
comprobación inmediata del mismo workout y geometría real se usa la API pública
síncrona UiAutomation.injectInputEvent para el único par BACK DOWN/UP,
sin la espera implícita ni el acuse ambiguo de UiDevice. Ambos retornos
deben ser true y se exige estado posterior independiente del mismo
workout/capture y ausencia de IME real e insets ocultos; no segundo Back.
Sin Back, ambos retornos permanecen null. Se registran estados reales
ventana/insets antes/después y el host exige esos recibos. Se registra el resultado parcial
de campos persistidos antes de la captura para distinguir el gate visual.
El plazo total de 5 s, frame comprometido, geometría y PNG real se mantienen,
sin cambios de producto ni pérdida de los seis recorridos.

## Candidato urgente: flujo normal del reloj (0.1.4, código 5)

La revisión del código 4 detectó por qué el ensayo anterior no demostraba
un descanso funcional en la lista: el único contador vivo era el ítem 1
del LazyColumn; el control junto a la serie mostraba la medida persistida
(00:00 hasta pausar/reemplazar/terminar), sin contador vivo. El gate instalado
volvía explícitamente arriba y leía una fracción antes del primer segundo
completo. También la misma serie volvía a abrir el diálogo, y quitar cualquier
serie o intentar un guardado inválido podía detener un descanso. Una alarma
offline recibida a tiempo no acreditaba estos comportamientos.

Se mantiene separado el corte de referencia de sesiones (#134), no incluido
en el candidato del reloj. Su último SHA
`6c1c1df94824c661cfb26553f462103d31c73472` tuvo las diez workflows
ordinarias y 83/83 pruebas, pero el instalado [52084818431](https://github.com/metalfurius/gym/actions/runs/52084818431)
(artefacto 17966263454, SHA-256
`f64a53e59c6e4beb46971854bb62e2ccb29f34d3e5bf7ccbe9cda47d25e78892`)
falló en la comprobación combinada de layout del hint anterior al tocar;
las primeras cuatro fases y alarma cold 83 ms/warm 6 ms sí fueron verificadas.
No se conoce qué subcondición de texto falló, no se reintenta a ciegas ni se
declara la funcionalidad entregada. Queda pendiente volver a revisar y rebasar
tras el arreglo prioritario del contador.

El candidato parte del main `06b45e4ad0629fd130941ca7a49b6a6637666717`.
Reutiliza solo las mejoras independientes de harness: baseline histórico
en clase separada (cuerpo @Before + prepareBaseline, 4067 bytes, SHA-256
`13b4d9e41f966a45e2deaaac5c07e6594a938bf2afbf1926898fcad66bf390ba`),
diagnóstico cerrado/allowlist sin fixture, y verificación de raíz/ventana real.
El archivo histórico APK no cambia; nuevo código 5 no sustituye firma ni
reglas. La rama de opt-in exacta pasa a codex/android-native-rest-flow,
manteniendo todas las demás opciones y matriz byte a byte.

La aceptación de temporizador requiere el recorrido descrito en
TESTING-PLAN.md (siete fases lógicas/ocho invocaciones), incluidas
cinco lecturas distintas reales consecutivas, el texto actual plenamente
visible, pausa, medición, alerta, teclado, lock/resume, cambios de duración
y rechazo de guardado. No bastan las pruebas de reloj simulado ni la lógica
interna. Guardado con medición y limpieza de timer comparte la transacción
de cola, con pruebas de rollback por trigger de outbox y de borrado del
estado activo. No hay nuevos cambios cloud. La verificación actual de este
SHA y sus artefactos permanece pendiente.

### Diagnóstico exacto previo al nuevo recorrido

El head `2974c5877fee661266cb4a92b3b3b24f76702666` compiló tanto Kotlin
normal como el candidato release y la instrumentación. El instalado
[52091560708](https://github.com/metalfurius/gym/actions/runs/52091560708),
artefacto 17968819192, ZIP de 775901 bytes, SHA-256
`1a84e5b9a3b486e01e09cbf4face742fa1aa9b80ab2124f6cd3ef4aabb449140`,
verificó baseline frío (97 ms), chrome compacto, entrada compacta y datos
preservados, chrome/inputs normales y el cierre explícito del descanso
histórico. Falló antes de tocar Volver (líneas 697→60 del harness): rectángulo
semántico real 105×105 px a densidad 2,625 equivale a 40 dp, por debajo de
48 dp del contrato. No se presume el área invisible de toque ni se rebaja
el gate. Se da 48 dp explícitos al control de navegación accionable, mantiene
icono 24/barra 56 y callback, y añade recibos visibles propios tanto en
compacto como en normal con toque auténtico y misma captura. Todavía no
hay prueba de la alarma warm ni de tres series de este head.

La ordinaria [52090384817](https://github.com/metalfurius/gym/actions/runs/52090384817)
job 161067542023 fue cancelada por el límite configurado de 25 minutos.
El último paso era testDebugUnitTest, sin resultado individual; artefacto
17969343609, ZIP212, SHA-256
`e46a957a39f0ce891f217792d990cfb51c13194b9f046a617d0aae9964c49a6a`,
solo output.bin vacío, sin XML. No se conoce el test o fase internos.
Se añade exclusivamente testLogging con nombres/estado de worker, suite y
caso STARTED/PASSED/FAILED/SKIPPED, sin stdout ni excepciones en consola;
se mantienen informes XML, timeout, ejecución de cada caso y los gates.
La siguiente ejecución mide el estado real; no se presupone que el código
de ciclo de vida ni otro mecanismo causó la espera.

### Localización del siguiente bloqueo (sin cambiar producto ni gates)

El head ab9c7d4c1bce9a8f30b8ac75a39c05f5959846ce, árbol
3f0deba5ca8bb8b5a96581d7e3aa787ffffa1c99, compiló las cuatro tareas Kotlin
locales (producción debug/release, unit e instrumentación) y en CI confirmó
la corrección de Volver, con la prueba instalada
[52094223201](https://github.com/metalfurius/gym/actions/runs/52094223201):
artefacto 17970507406, ZIP1437470, SHA-256
b0fb3441fcc5ac79ed8d9fcd77ba59c6c60250c579af52672bd7b7d8e57f61a9.
Cinco invocaciones reales completas, avisos cold56ms/warm10ms, controles
48dp y recorrido EN/luz real. El nuevo multiserie compacto verificó el
contador fijado 1440:00, cambio del predeterminado sin modificar el tiempo
activo y geometría fija al bajar de dígitos. Falló en la lectura del texto
del contador de la serie activa (1261→1166), tras leer el contador fijado
visible. La condición común no distingue falta de resultado, desbordamiento,
elipsis o final de línea; la captura anterior del contador largo no contiene
la serie activa. Todavía no se han probado las cinco lecturas de segundos,
la secuencia, guardado ni roundtrip nuevo. Se conservan las comprobaciones,
cadencia y plazos; se añade solo recibo de fallo, con etiqueta fija, texto
del cronómetro permitido, tamaños, constraints, líneas, geometría, resultado
de acción, coincidencia de generación/propietario como booleanos, tiempos
monótonos y muestras anteriores. Si sigue abierto el mismo entrenamiento
sintético, se captura la pantalla real sin desplazamientos ni reintentos.

La ordinaria [52094085332](https://github.com/metalfurius/gym/actions/runs/52094085332)
del mismo árbol (merge ref 9e61dc80b4a1adf356cc1a60fac2e709e3502561)
job 161079450436 agotó los 25 minutos. Tras las dos pruebas Crono UI, dos
de estilo y cuatro de EditorRecreation en PASSED, el caso de Home/aviso
offline/150% quedó STARTED a las 10:25:26.407Z hasta la cancelación
10:45:59.885Z. Artefacto 17971655185, ZIP1680, SHA-256
164c65f75faadbb59f8120504e60e07887a4ab889fb0a8937cdbb57cdc9adad9,
sin XML (solo output.bin). La base 06b45e4, artefacto 17962540936,
había pasado ese caso en 3,882s. El test no crea un descanso activo;
no hay causa interna demostrada. Se añade un recibo estático de etapas
exclusivo de ese caso, con tiempo monótono JVM, escritura vaciada/sincronizada
antes y después de llamadas relevantes, antes de la regla Activity
y durante fixture, recreación, aviso, geometría, toque y verificación.
El archivo está dentro de test-results ya recogido incluso al fallar;
no se añaden streams, contenido ni tiempos artificiales. Ninguna prueba,
transición requerida, timeout, API, ni código de aplicación cambia aquí.

### Desbordamiento de ancho confirmado en la serie visible

El instalado [52098192423](https://github.com/metalfurius/gym/actions/runs/52098192423)
del head 020f10e0138dfb95ba54ab8148886e7fa41dba71, artefacto 17971817672,
ZIP1471444, SHA-256
d8432b9485548a3161eb179cc46f5fa38e69c1be8f51295092e933df791290a1,
CRC válido, pasó las cinco invocaciones anteriores (cold70ms) y el
contador largo, predeterminado y controles fijados. El primer intento
de lectura de serie activa muestra semántica y layout 00:12 iguales,
acción true, un resultado, widthOverflow=true, heightOverflow=false,
una línea completa sin elipsis, constraintWidth 0..178px, layout 74×35px.
Nodo 188,240–262,275 dentro de lista 0,208–320,616; scale1.5/density1,
misma captura/propietario/generación verificados. La PNG auténtica muestra
ambos contadores legibles, sin demostrar pérdida de dígito: el flag real de
ancho falla el contrato. No hay aún cinco lecturas ni prueba del avance
de segundos de esa serie, ni evidencia de error aritmético. La causa
fraccional no se presume sin el ancho de párrafo.

Se reserva una anchura íntegra medida por TextMeasurer a partir del máximo
de tamaño/párrafo del valor actual, 1440:00 y ambas etiquetas localizadas,
más dos px. El propio Text llena ese ancho y se alinea a la derecha; los
controles conservan estilo original y un objetivo de 48dp. El interior
real de la acción determina fila o alternativa apilada sin recortar ni
reducir texto. El reloj fijado, medidas, predeterminados, alarmas,
persistencia y callbacks no cambian. Se conservan los mismos límites y
pruebas; se exige ancho estable de la serie larga/corta real a 320/150,
texto completo de la fila en EN/light normal, y comprobaciones equivalentes
de layout nativo de las series en las pruebas Crono sintéticas. El
diagnóstico añade ancho de párrafo/intrínseco. Sigue pendiente la aceptación
real de este nuevo árbol.

### Separación verificable de layout y tiempo real

El instalado [52101441215](https://github.com/metalfurius/gym/actions/runs/52101441215)
head c7f12ef16bcf39d9e2a822aeae598e8894fb3a71, artefacto 17973112255,
ZIP1429024, SHA-256
e8c8b4a89cd633eb03664212362374c0d7475f8d7c0d7d39962b4d52dacc82fb,
CRC válido, pasó las cinco primeras invocaciones (cold62ms/warm11ms),
EN/light con layout activo verificado, y ambas lecturas 1440:00 completas
en la PNG real compacta; la anchura corta/larga permanece idéntica. El
nuevo gate temporal falló en la comparación visible/esperado/serie
(línea1379), sin recibo de los operandos; no se demuestra aún qué
condición falló ni un defecto de aritmética del producto.

La regla Compose no proporciona tiempo de recomposición normal:
[MainTestClock](https://developer.android.com/reference/kotlin/androidx/compose/ui/test/MainTestClock)
documenta control de frame, recomposición y coroutines LaunchedEffect,
incluido delay. El bytecode de AndroidComposeUiTestEnvironment 1.8.0
exacto usa UnconfinedTestDispatcher/TestCoroutineScheduler y sustituye
WindowRecomposerPolicy. Dormir SystemClock en esa regla no demuestra
avances de segundos visibles bajo el recomposer normal. Se conserva todo
el layout estricto en su invocación Compose, se cancela su descanso y
se conserva el mismo borrador sintético sin envío, hash y valores
verificados. Una invocación separada (nuevo proceso forzado solo tras
cancelación y persistencia), ActivityScenario normal sin Compose test
rule, usa un árbol real de accesibilidad y toques físicos. Mide pin y
serie contextual del mismo árbol en brackets elapsedRealtime, sin
avance de clock artificial; guarda datos numéricos y primer fallo
antes de las aserciones. Se trasladan las transiciones de segundos,
pausa, duración/alerta, continuidad, bloqueo, teclado, rechazo/guardado
y roundtrip exacto web, con la tercera invocación de limpieza del mismo
registro. No se altera el código de producto, límites, esquema, SDK,
permisos, fases históricas, cuenta o número de sesiones adicionales.
La prueba de tiempo y aceptación final siguen pendientes.

La ordinaria 52101335304/job161102715267 del mismo c7f12 concluyó por
el límite vigente a las 11:50:28Z, tras pasar Crono EN y las dos de estilo.
El caso compacto de Crono, ya aislado en su propio worker, quedó STARTED
11:29:56.412Z. Artefacto 17973388375 ZIP212 SHA-256
e39beff5d0b48e644666dfe73f1615b8982cfdf2601fd4b418489e0670a69669
CRC válido, solo output.bin vacío, sin XML. La ejecución anterior
52098118626 había pasado Home con 72 etapas completas (0→1963 ms),
pero agotó el límite en otro caso de navegación Chrome; artefacto
17972696954 ZIP2437 SHA-256
a7ecd01c1c249d673e24b1b1062865b7d6206c386a6d6532214f73936d1c19d6,
CRC válido. No hay un mecanismo causal probado; la separación de clases
por sí sola no explica el bloqueo actual. Para el caso compacto se añade
solamente un recibo estático de etapas con el mismo reloj monótono JVM,
vaciado/sincronizado en test-results: regla/fixture/recreación, campos,
modal, frames, layout previo/activo, acciones y restauración. No se
alteran esperas, comprobaciones, procesos, timeout ni producto.

### Primera entrada a la Activity de reloj ordinario

El instalado [52105930599](https://github.com/metalfurius/gym/actions/runs/52105930599)
head 1f9f99497fe44ba3bb0abccd091521b00637eefa, artefacto 17974439759,
ZIP1430073, SHA-256
c008db903d452f79272de3d17d5953b19232e01d4a464cd6cac814db90385da5,
CRC válido, pasó las seis invocaciones iniciales incluida la preparación
de layout, cancelación y mismo borrador sin envío. El nuevo proceso
normal confirmó la captura, dueño sintético, hash original, predeterminado,
dimensiones y pantalla Home; no alcanzó el toque ni el primer descanso.
Falló el plazo de 5s al buscar el control de continuar (líneas395→242→67);
la condición de búsqueda no distingue raíz no disponible, nodo ausente,
no accionable o ambiguo. No hay evidencia temporal ni causa de selección.
No se modifica producto ni el selector ni el límite. Se recoge únicamente
un recibo de disponibilidad de ese control: hasta ocho estados
(inicio/cambios/último), categorías fijas, flags y geometría/visibilidad
numérica de la raíz, ventana, nodo y ancestros, indicadores de coincidencia
con la etiqueta conocida (no texto libre), ACTION_CLICK, viewport y
dueño/captura/foco como booleanos. No se exportan capturas de Home, texto,
cuentas ni contenido de otras ventanas.


La ordinaria posterior [52105809547](https://github.com/metalfurius/gym/actions/runs/52105809547)
head 1f9f99497fe44ba3bb0abccd091521b00637eefa, job161117175726,
agotó el mismo límite a las 12:30:14.388Z, con CronoNormalTrainingTest EN
STARTED 12:08:41.874Z, también aislado en su propio worker. Artefacto
17976310335 ZIP212 SHA-256
9c315f922a338767692c44eaaeafd0cd2bb5c41a025307a36d558b9fe24c5504,
CRC válido, solo output.bin vacío, sin XML. No se conoce la causa.
Se amplía únicamente el recibo de etapas a los dos métodos exactos
(compacto/normal), con archivos separados, e incluye la interacción de
idioma. Tras 60s una tarea daemon del JVM toma una sola muestra diagnóstica
de los dos threads explícitamente conocidos (regla y callback UI ya
existente). Primero guarda estado/etapa/disponibilidad y después, si puede,
hasta 20 frames por thread de clases y métodos permitidos explícitamente,
alias fijos y línea positiva, sin nombres/IDs de thread, datos ni stack
global. Si coinciden, no duplica la muestra. No altera el reloj de Compose,
el timeout, el número de pruebas, los workers, la ejecución de los gestos,
las aserciones ni producto; al terminar cancela la tarea sin interrumpir
ni esperar. Sin recibo de regla no puede determinarse su etapa.


### Selector físico de Home en el recomposer ordinario

El instalado [52110996077](https://github.com/metalfurius/gym/actions/runs/52110996077)
head b86973eb816e24259372eccf674cdfabd0314933, artefacto 17976519545,
ZIP1437026 SHA-256 7a4833bcc6ee1b9415a522c2b407a282cc1940b981c59786d36f0f2a9ae94f5a,
CRC válido, superó las seis invocaciones anteriores. El recibo de
Home falló antes de cualquier toque (93 observaciones, 5002 ms):
raíz de app activa/en foco 320×640, dueño/captura y Activity correctos.
Una única etiqueta literal visible/habilitada «Continuar entrenamiento»
sin acción, rectángulo [40,212,248,282], profundidad 9; su padre inmediato
visible/habilitado CLICK, no desplazable/ni editable, rectángulo
[20,198,300,296], profundidad 8. El siguiente ancestro es el viewport
desplazable no clicable; estados inicial/final iguales. No es evidencia
de una falla del reloj ni de un toque fallido.
Solo para Home se admite el nodo literal único accionable o su padre
inmediato real totalmente contenedor, sin acción descendiente competidora,
ambos visibles y habilitados. Dos árboles nuevos deben conservar ventana,
rutas y límites de etiqueta y botón; permanecen viewport/48dp/oclusiones,
foco y captura, un único toque físico y el límite 5s. Sin búsqueda difusa,
salto a ancestros más altos, coordenadas inferidas, ni modificación de
producto. Para otros clicks o revelado se añade solo un recibo al fallo
del árbol ya observado (predicado exacto, conteos/flags/rectángulos y
ancestros, enums fijos); no se modifica el selector, el tiempo, la
interacción ni se solicita otro árbol. La ordinaria del mismo b86973
52110856390/art17976773697 tuvo 71/71 sin omitidas, ambas Crono y Home
completaron etapas, 10 workflows y ocho casos navegador verdes. Falta
verificar el recorrido de tiempo real, sin presumir un resultado.


El candidato [52113440233](https://github.com/metalfurius/gym/actions/runs/52113440233)
head b71dcb5d8d6330ec616570800f5b07d18f2132e0, artefacto 17977997851,
ZIP1426316 SHA-256 99699087c5c4f95c7ed55831a523676319b92180dc4110e46bc21fa990526dc3,
CRC válido, conservó las seis invocaciones previas y confirmó el toque
físico único de Home, padre inmediato real, viewport/48dp y mismo borrador
en recomposer normal. El primer revelado de serie falló antes de pulsar
descanso: al solicitar la siguiente raíz activa, esta no estaba disponible
para la app (appRoot:99, tree:113, reveal:410, direct:531). Último árbol
válido: 28 nodos, root 320×640 activo/en foco, viewport único y cero
coincidencias exactas del control. No se distingue raíz ausente/externa
ni se ha observado el reloj o un defecto causal de gesto.
El revelado conserva siete slots, espera 300ms por slot e impone un único
límite monótono 5s, sin aumentar gestos. Una raíz ausente/externa tipada,
Activity o ventana propia sin foco usa solo el slot natural sin tocar
ni recorrer interfaces externas; pérdida de dueño/captura/pantalla falla.
Para un gesto real se requieren app activa/en foco, list/root contenidos,
ruta sin solapamientos externos ni dismissible, misma captura, y se
ajusta el antiguo punto de borde solo si los insets reales del sistema
prueban que está en zona gestual y el punto interior no pisa controles.
Recibo al fallo de hasta siete slots con estados/insets/rectángulos y
coincidencias exactas/contextuales por booleanos (no etiquetas libres ni
datos ajenos); también se conserva en memoria y posteriormente en el
recibo existente la prueba acotada de revelados recuperados o ajustados
que realmente alcancen el control. No cambia el selector de serie, periodo del reloj, límites
de muestras, producto o fases anteriores. La ordinaria 52113324011
art17977024664 tuvo 71/71, 10 workflows y ocho casos navegador verdes,
APK unsigned idéntico. La prueba temporal sigue pendiente.


El candidato [52115842048](https://github.com/metalfurius/gym/actions/runs/52115842048)
head b552ee62a1b7cca68dae3b51cac45383286dd1f4, artefacto 17979610373,
ZIP1406361 SHA-256 95a7b15cca96e462d3e6279f8a416f7e92a72a1482c0b0afec7263e2704420e4,
CRC válido, pasó las seis invocaciones y el toque Home real. El recibo
del primer drag revela una sola interacción física: lista [0,80,320,616],
decor [0,0,320,640], insets de gestos [30,32,30,32], x10 ajustado a32
(apenas 2px dentro), y598→98 (10px sobre límite inferior). Estado inicial
válido; slots1–6 posteriores Activity no RESUMED, sin foco ni decor
visible, aunque mismo dueño/captura/pantalla de modelo. Ningún toque
adicional; 2748ms, cero muestras de reloj. No se afirma cuál fue el
gesto/evento del sistema ni un fallo de reloj.
El drag pasa al interior real: intersección lista/raíz/decor, insets
medidos más ≥24dp de margen, bandas centrales de x, extremos superior
e inferior en 20–35% y 65–80% de la zona segura, desplazamiento ≥96dp.
Se elige una única línea de candidatos deterministas acotados, ambos
extremos sin controles clicables/editables, ruta sin ventanas/dismiss
y completamente contenida. Segunda lectura real de ventana/lista/ruta
y mismo decor/insets/scope antes de un único swipe. Sin insets o línea
segura se falla sin interacción; nueve x×cuatro×cuatro candidatos de
geometría, nunca gestos de prueba. Mismos siete slots, 300ms, 24 pasos,
límite compartido5s, selector y todas las comprobaciones temporales.
Recibos de zona/margen/coordenadas, lifecycle y coincidencia booleana
paquete-app si no ready; no se exportan nombres/contents externos,
no se relanza la app ni se simula el reloj. Ordinaria 52115759450
art17978274253: 71/71,10 workflows y ocho casos navegador verdes,
mismo unsigned. Falta prueba temporal completa.


El instalado [52118062929](https://github.com/metalfurius/gym/actions/runs/52118062929)
head 9b8e260a4de82ca9550010984bfd9984cc38c66a, artefacto 17979229565,
ZIP1439374 SHA-256 2fc0ca973fbc79bb3d83a4f3a94a3a2c512d57f8af63cc0fe5264b32b8399a06,
CRC válido, pasó seis invocaciones y toque Home. Hubo dos drags interiores
reales, x160 y440→200 y y464→248 (240/216px), zona segura
[54,104,266,584]; todas las etapas mantuvieron RESUMED/foco/dueño/captura.
El primer control de serie fue revelado. Descripción exacta única, hijo
visible/habilitado sin ACTION_CLICK profundidad10 y padre inmediato
CLICK visible/habilitado, no editable ni desplazable profundidad9;
ambos [34,378,286,489], viewport [0,80,320,616]. El selector antiguo
requería acción en mismo nodo, siguió revelando y falló por falta de
línea segura: no empezó descanso. La geometría interior queda sin cambios.
Dos estructuras reales de renderer (Home y fila) justifican resolver
solo botones explícitos de tipo finito: descripción exacta de series0–2,
etiquetas exactas de menú/opciones/agregar/quitar/guardar/confirmar
predeterminado/reiniciar/sincronizar. Etiqueta visible/habilitada única,
acción propia CLICK o padre inmediato CLICK contenedor (igualdad de
rectángulo demostrada en fila), sin edición/desplazamiento ni acción
descendiente competidora. No se resuelven hints, coincidencias difusas,
predicados genéricos ni campos editables. Dos árboles actuales con
ventana/rutas/límites de etiqueta y acción iguales, mismos guards,
viewport/48dp según contrato original y único toque físico. Revelado
y lectura de contador contextual usan el mismo botón resuelto y su
subárbol real, valores y etiquetas únicas del mismo árbol; pruebas
temporales, layout, gestures y producto intactos. Recibo acotado
de botones tras toque en memoria y escritura existente, sin retraso
extra para reloj. Ordinaria 52117987606 art17979443307: 71/71,
10 workflows y ocho casos navegador verdes, mismo unsigned.


El instalado [52120421296](https://github.com/metalfurius/gym/actions/runs/52120421296)
head 3db6a34273a726a89a202cbad350769f8140a964, artefacto 17981290637,
ZIP1432428 SHA-256 5d06e90178561553ad1438cf18106028d4441991103b902544cccc8f0baf8e96,
CRC válido, pasó seis invocaciones, Home y revelado real (dos drags
interiores, mismo scope/foco), botón fila0 literal y padre inmediato
[34,255,286,366], 48dp/viewport y dos árboles iguales, un toque físico
inyectado. Falló current() en 5s antes del pin o primera muestra:
captura PNG real del mismo entrenamiento muestra serie1 12kg×8,
«Iniciar descanso» y «Medido 00:01», sin pin ni modal. La medida
puede proceder del descanso preparatorio cancelado; no está probado
si llegó el callback de Compose, si la acción fue rechazada o si el
estado real/VM no coincidió.
Solo para el primer toque de fila, dentro del mismo waitReal5s se exige
estabilidad de rutas/rectángulos/ventana durante ≥200ms y se conserva la
comprobación de dos árboles finales, sin otro gesto ni espera ampliada.
Recibo de entrada real en Activity mediante delegado temporal
Window.Callback, original recibe cada evento exactamente una vez y
retorna su resultado; se guarda DOWN/UP/CANCEL, coords/tiempos/handled,
restauración en finally de la ventana original si conserva exactamente
nuestro delegado, incluso si la Activity cambió; después se exige la
misma ventana/Activity para continuar. Nunca se reemplaza otro callback.
No equivale a afirmar que se ejecutó onClick.
Antes del toque y al fallo, lectura sin mutar de scope/generación,
draft/serie/medida, default SQL/legacy/VM, raw/VM y flags conocido;
durante los 5s se conserva el predicado/short-circuit y hasta ocho
observaciones seguras (inicio/cambios/última), sin leer VM si el
predicado raw no la consultaba. Se persiste recibo base antes de
observación final opcional, sin datos/identificadores/mensajes libres,
sin alterar producto/clock/gestos ni ocultar error. Falta prueba real.

### Ventana instalada real: estabilidad antes de terminar el scroll
Run 52124091758, head 065604d43e8af925854dc774e3d888575950dc59,
artefacto 17982656380 (1.466.739 bytes, SHA-256
`4a92b3a5409842536fb71c0e8b62e4e3a271399d4c80929412825338f3647f6d`,
CRC válido) supera las seis fases previas y Resume físico. En ventana real,
tres drags interiores + una ranura de readiness conservan propietario,
captura y foco; el primer control se vuelve parcialmente visible en
rect[34,80,286,92], solo 12dp en el borde superior de lista[0,80,320,616].
PNG real muestra parte de la serie1 cortada y series2/3. El wait de
estabilidad de toque acaba con cero candidatos y 5001ms; **no hubo toque**,
ni observador, ni evidencia de inicio, ni reloj. El primer rectángulo
cualificado de reveal no demostraba estabilidad ni que estuviera completo.
Para filas explícitas se exige identidad/rutas/rectángulos de etiqueta y
acción/ventana/lista iguales durante ≥200ms y margen vertical medido 4dp,
48dp y guardas originales; una ranura existente de 300ms se consume sin
gesto si fila presente y moviéndose. Solo borde único superior/inferior
estable permite corrección inversa/adelante de 96–120dp en el mismo carril
interior medido y verificado con segundo árbol. Si borde ambiguo, sin carril
seguro o plazo agotado, falla. Drag de fila lento120 pasos (600ms nominales),
presupuesto antes de gesto ≥600+300ms, límite real 5s, máximo siete ranuras y
settle300ms, ni reintento de toque ni gesto fuera de alcance. Selectores de
campos/otros botones, primer toque estable y ambos árboles finales,
cronómetro/ritmo real, producto y cobertura compacta permanecen intactos.
La misma exigencia de margen de fila se vuelve a comprobar en la preparación
y los dos árboles del toque real. Los recibos solo guardan estado/bordes/
rectángulos, duración física observada, tiempo y dirección seguros.

### Diagnóstico real adicional en tamaño normal, sin sustituir compacto
Run 52126675623, head 8e3ce4a0da3e5291f3ef6e50c69d5e04d04b71b1:
artefacto 17983950598 (1.473.890 bytes, SHA-256
`3f5ac13f526a85fbfab83cca0af2570808bdff124cfa7566e89005228d249634`, CRC
válido). Las seis fases y entrada Home física pasan. El drag de fila central
240px/120 pasos duró realmente 2673ms (~22,3ms/paso), no 600ms. Árbol
fresco: etiqueta exacta [34,609,286,616] dentro del padre accionable
[34,609,286,640], lista [0,80,320,616]. Hay intersección positiva inferior
7px, foco/propietario/captura conservados. El antiguo `!contained` rechazó
antes de clasificar borde; no hubo toque ni prueba de reloj. Se permite
clasificar dirección de **un solo** borde vertical cuando la etiqueta
exacta visible queda dentro del padre+lista+raíz, padre raíz/horizontal,
ascendencia de lista e intersección positiva comprobadas. Cero/doble borde,
ambigüedad o geometría desconocida fallan. No se permite tocar hasta margen
vertical4dp + 48dp + estabilidad y guardas originales. Drags fila48 pasos,
reserva real conservadora25ms/paso+300ms, corrección96–120dp, mismo máximo
7 ranuras y plazo5s, sin cambiar producto ni compás de muestreo.

El gate conserva las siete fases lógicas anteriores y añade **una**
invocación instalada adicional de diagnóstico (10 invocaciones en total).
Tras preparar la captura sintética no enviada con layout compacto, se
restaura config normal411dp/100%, se fuerza cierre del proceso de pruebas
Compose y se abre ActivityScenario ordinaria sin reloj virtual. Reutiliza
la misma acción física, default12 real, pin≤1s, muestra contextual+pin del
mismo árbol con cinco segundos reales distintos, intervalos/bracket/valor
sin salto ni umbrales cambiados y PNG de frame hardware confirmado. Después
Cancelar descanso por UI real, raw/VM ausentes; no se guarda otra sesión.
Solo en esta fixture desechable se congela de antemano el borrador
serializado/hash canónico, bytes de handoff/artefacto original/layout,
hashes de sesión/rutina, default y legacy **reales** y cola vacía. Offline,
propietario/generación/captura/rutina/no enviado exactos, timer→auth→DB
atomic y sin busy/sync pendiente permiten restaurar exactamente snapshot y
settings bajo guardas. Fallback de fallo cancela únicamente timer propio
de esa captura/fila; nunca otra cuenta/sesión. Se verifica durable y VM,
archivos/hash/rutina/cola, ausencia timer y restauración flags/red antes
del recibo seguro; no se exporta snapshot ni identificadores/credenciales.
Reporte/PNG normal separados, proceso nuevo, después vuelve320/150 y
compacto revalida el hash preparado íntegro, PID distinto y todas las
pruebas de tres series/pausa/cadencia/expiry/lock/guardado/web/limpieza previas.
Si normal falla solo puede continuar compacto con recibo explícito fresco de
restauración; rutas de reporte/PNG previamente ausentes y PID de layout
coincidente. Agregado sigue rojo. La invocación normal conserva errexit del
runner dentro de subshell separado y trap de display del padre. Si
restauración incierta, aborta. No se
presenta normal como sustituto de compacto ni como prueba física del Pixel.

### Atasco ordinario localizado: fixture UI de Home
Run 52140094753, head cce0fc9798bf6e7b79b99dbc1a87e208773fac80,
artefacto 17988389934 (4.003 bytes, SHA-256
`570605a421aaedf8d1e78716f590008c3338ace6bc21baec77dba7b505dc3654`,
CRC válido): nueve otros workflows verdes; Android cancelado al límite
configurado25m. Crono normal100 y compacto98 marcadores completan RULE_EXIT
(8365/8948ms), cuatro casos Editor previos pasan; Home offline snackbar
únicamente RULE_ENTER0ms y FIXTURE_UI_BEGIN1117ms. No XML de resultado.
El tramo es `compose.runOnUiThread` de fixture inicial; no está probado si
entró callback, consulta ActivityScenario/VM, identidad, println existente,
mutación language/dark de settings, lectura DB o comprobación VM se atascó.
No se atribuye al cronómetro ni se cambia aislamiento, reloj o producto.

Añadidos marcadores fijos antes/después de esas operaciones en el mismo
callback, sin cambiar su orden ni assertions. Solo el caso Home exacto
mantiene watchdog daemon único60s, referencias de hilo de regla y callback
UI ya existente, stage/estado/actividad atómicos, recibo preliminar fsync
antes de hasta20 frames por hilo filtrados por alias/clase/método/línea
positiva (incluidos DB local/changed/atomic, VM, AuthStore, RestTimer,
StateFlow y dispatch). Sin stack global, nombres/IDs, mensajes, valores,
interrupciones/join, callbacks añadidos o new stdout. Si termina, cancela sin
interrumpir. Mantiene los 71 casos exactos, forks y 25m. El gate instalado
normal+compacto no se ejecutó todavía: requiere CI ordinaria exacta verde.

### Corrección de orden de locks: invalidación local no reentrante
Run 52144089074 head 3413c030cb89c83e8e9849b834195311ccd36555
intento1: artefacto 17988889442, ZIP80.036,
SHA-256 `78b24002ef6c8ecfb1219c7da5de7b2e78ec9aa6d20f5b5c81f99456fd563d7d`;
51 casos Robolectric sin ejecutar por HTTP429 del artefacto framework
`org.robolectric:android-all-instrumented:15-robolectric-12650502-i7`.
Único retry tras enfriamiento, intento2 artefacto 17990968611, ZIP4.685,
SHA-256 `16c46d335ce3c9e398886ed777a739f05465c29091f081f79a28f84feffa2ed7`,
CRC válido: Crono compact98/normal100 RULE_EXIT, cuatro Editor previos pasan,
Home llega a FIXTURE_DARK_BEGIN1300ms sin finalizar. Watchdog real a60006ms
hilo UI/test mismo BLOCKED muestra AuthStore.scope → GymViewModel.reload
→ StateFlow.collect/updateState/setValue → GymDatabase.changed/local
→ GymViewModel.dark → callback UI. Es evidencia de reentrada **DB→auth**
con monitor DB todavía retenido. El hilo opuesto no se capturó; código
existente auth.withScope→DB.atomic (por ejemplo RestTimer.defaultDuration)
permite ciclo de espera. No es prueba del estado físico del cronómetro.

Único consumidor de `GymDatabase.changes` en producción: GymViewModel.
Se conserva StateFlow, monitor/SQL/transacciones, readVersion, owner scope,
recargas IO y publicación de estado, pero su coroutine colectora se inicia
explícitamente en `Dispatchers.Main` no inmediato para no ejecutar reload
inline dentro del escritor. La fuente oficial del [dispatcher Android
1.10.2](https://github.com/Kotlin/kotlinx.coroutines/blob/1.10.2/ui/kotlinx-coroutines-android/src/HandlerDispatcher.kt)
confirma despacho por Handler para la variante no inmediata, mientras el
scope por defecto de ViewModel usa Main.immediate. No se cambia resto de
consumidores, esquema, permisos o persistencia; **no** registrar futuros
observadores síncronos que adquieren auth/timer desde invalidación DB.

Regresión adicional (72 total, previos71 intactos): VM/UI sintético real con
suscripción comprobada=1 y marcador DB-only37 observado en recarga de VM,
sin mocks de hilo. Helper adquiere auth real y espera latch
acotado; la UI ejecuta dark(false) y dos invalidaciones DB-only41→43 bajo
monitor DB, señala después de liberar monitor. Helper todavía dentro de
auth.withScope verifica retorno y lee tema/43 por DB.atomic; si viejo
collector bloquea, espera expira y helper libera auth SIN entrar DB, por
lo que el fallo es acotado. Verifica VM y durable último43, tema, scope y
cola intacta. Sin ampliar timeouts CI ni suprimir casos. El gate instalado
normal+compacto sigue obligatorio tras CI ordinaria exacta verde.

### Regresión de invalidación: readiness del Main simulado
Run52149367923 head ac2eafed14b3bc721b9352b3f98010b60a304d3f,
artefacto17990844808 ZIP52.344 SHA-256
`9ad404edaaf935d26bc5e85a3253f1b85b9ba6feb9cea521e51b7e0da18157fa`
CRC válido. 72 pruebas/1 fallo/0 errores/0 skips: las 71 previas pasan,
incluido Home (90 etapas, RULE_EXIT2349ms), Crono compacto98/8648ms y
normal100/8222ms. Único fallo nuevo before helper, marcador37 compuesto
line544 ComposeTimeout5s; no llegó al rendezvous de locks. El estado de
cada cláusula no estaba registrado, no se infiere causa del scheduler.
En únicamente los dos waits ya existentes de 5s del caso nuevo, antes y
después del helper finalizado, se drena Main real de Robolectric mediante
`shadowOf(actualMain).idle()` (mismo helper due-only de Crono, sin avance de
reloj/frame ni runToEnd, ningún drain mientras auth/DB retenidos). El Main
se identifica en callback UI real original, se verifica identidad. Se
conservan cláusulas exactas de subscripción/marker/generación/busy/sync de
cada wait; receipts de hasta8 estados seguros (inicio/cambios/último,
pre/post due Main, count, marker durable/VM, solo números37/41/43 y booleanos
scope/flags) se escriben fsync solo al fallo sin lecturas adicionales.
No reload/refresh explícito o modificación del producto/locks/tiempos.

### Cronómetro real normal comprobado; gate compacto aún pendiente

Head `296933e098c26a26f7e06c345101d77296e38246` / tree
`81bea82f33067dbaceee26de785ab87678735e44`: run ordinario52150930570,
artifact17992534384 ZIP29.024.427 SHA-256
`053ff41647202aec0ced96ea507e276182f9bbff2cbe87899048c3cf42a68c40`.
10 workflows ordinarios verdes, 72 pruebas únicas 0 fallo/error/skip, incluida
regresión de inversión de monitor 0,206 s. Run instalado52152088919,
artifact17992844641 ZIP1.601.530 SHA-256
`eea2627ad5c3855b79d890a8602c47a090062fa30d2cfff162a01dc224ad1722`:
seis fases previas pasan. En Activity normal real (411dp/100%, sin
recomposer virtual) un toque físico único de serie, DOWN/UP entregados y
aceptados por ventana original, duración predeterminada12 confirmada
SQL/VM, indicador fijado en280ms (31ms tras raw/VM); 16 muestras de628 a4473ms,
5 segundos distintos **12→11→10→9→8**, pin y serie iguales en cada muestra,
máximo270ms entre muestras, brackets elapsedRealtime y PNG frame real
`00:08`/medido `00:04`. No se hizo scroll al indicador. El toque real de
Opciones fue correcto; Cancel no llegó a gesto porque el literal/acción
transitorio estaba ausente en primer árbol fresco, no es prueba de fallo
funcional del botón. La restauración exacta del borrador descartable dio
8 verificaciones locales verdaderas y permitió intentar compacto, pero
la fase normal completa queda roja. Compacto320/150: dos swipes interiores
48 pasos de1387ms cada uno; lista inicial bottom483→616, fila parcial
inferior estable al4322ms, solo678ms restantes frente a reserva1500ms;
no hubo tercer swipe, toque ni prueba temporal compacta. No se afirma
aceptación instalada integral, Pixel físico ni entrega.

Arnés siguiente: solo los literales auditados del menú Opciones tienen
estabilidad de ventana/rutas/rects ≥200ms dentro de los mismos5s, sin
segundo toque; shape seguro al fallo en árboles ya observados. La entrada
compacta exige lista realmente disponible hasta el borde de contenido
calculado de decor + nav inset/root, sin IME/overlay, mismo scope/focus,
estable≥200ms en el wait de título5s existente. Carril interior compacto
cuando la fila se desconoce, 32 pasos (reservar40ms/paso+300ms settle) en
los mismos5s/máximo7 slots; corrección acotada solo si edge estable;
normal mantiene su gesto previo. Inalterados los límites de muestras,
5 segundos distintos, pausa/expiración/tres series/medición/guardado,
regresión de locks, web/baseline y permisos reales.

### Diagnóstico local sin nuevas cuentas persistentes

Variante **opt-in** `timerLocalQa`, aplicación separada `.timerqa`,
`-Pgym.timerLocalQa=true -Pgym.qaBuildType=timerLocalQa`; ninguna distribución
personal. SDK Android36 y Firebase CLI fijada15.37.0 existente;
`demo-gym-sync` Auth+Firestore oficiales locales efímeros, sin import/export,
reglas de producción sin cambios, solo dos attestations globales de protocolo
sembradas dentro del emulador. Autenticación real del servicio local emite
UID/token demo; mismas clases AuthStore/vault cifrado/CloudClient/repositorio/UI,
Content/DB/rest/timer/alarm/elapsedRealtime, sin usuario inventado ni reloj fake.
El transporte opt-in verifica URI exacta origen/camino/project/port/método,
ningún proxy/redirect/fallback, y rutas local `127.0.0.1` con adb reverse
solo dos puertos. Pequeños puntos genéricos de inyección debug en AuthStore,
Http y CloudClient, constructor/default producción no cambia. Se verifica
APK debug/release sin manifest/recursos/clases/marcadores de ruta local y
APK local distinto; no se sube QA APK. Se prueba rechazo de rutas antes de
abrir conexión y desactivar redirects/proxy; la ausencia real de activeNetwork
en modo avión niega la apertura de Auth y Firestore en el transporte local,
y permite conexión local real al restaurar. **Esto modela offline en la
ruta local, no demuestra inaccesibilidad de radio/red de producción**.

Fixture de cuenta y sesión originales inscrito por Auth/repositorio oficiales
locales, comprobado por segundo lector web autenticado con mismo token demo,
no un mock de owner. Mismos métodos reales layout320/150, normal411/100,
compacto320/150 y reinicio/borrado solo añadido; misma captura y restauración,
same actual timing thresholds, compromiso de frames y hashes/cola. Este
nuevo gate aislado se ejecuta solo para PR135 mismo repo/rama exactos (o
opt-in explícito), sin secretos/credenciales externas, y sube exclusivamente
receipt/PNG sintéticos allowlisted, nunca APK/token/fixture privado/raw.
Red del diagnóstico no se convierte en verde; la app y adb reverse locales
se retiran en EXIT aun con fallo, emulators:exec detiene sus datos
desechables. No sustituye el gate instalado release real con baseline v0.1,
alarmas, reglas reales/web; no se han creado más cuentas reales. Metadatos
protegidos por reglas de sesión/recibos/protocolo no son borrables por
self-auth real; no se afirman como limpiados ni se modifica esa política.
La comprobación de aislamiento adicional rechaza incondicionalmente los dos
entrypoints HTTP por defecto en la variante local antes de abrir URL, incluso
si se construyera por error un cliente sin transporte inyectado; la negativa
se prueba con autoridad loopback (nunca se sondea un host real). Antes de
mutar el dispositivo, host exige un único serial `emulator-N` con qemu=1/API36,
lo fija, comprueba nombres exactos APK/test/target/runner y mismo certificado
efémero local. Solo instala si el listado de paquetes tuvo éxito y confirma
ausencia; adb reverse consulta lista exitosa y `--no-rebind`, teardown vuelve
a comprobar ausencia con listados exitosos. CLI local sin variables de
credenciales Firebase/ADC. El último guard de foco/scope del menú comprueba
el presupuesto5s justo antes del único toque físico.
El runner/target se extrae del nodo `instrumentation` único directamente
bajo `manifest` del `aapt dump xmltree` real, sin depender de `badging` para
esos atributos; self-test rechaza otro target/runner, duplicados o nodo anidado.

### Primer resultado local real: normal completo, compacto ya mide y alerta

Run52158172726 head `a5248ac49080acbdbf839e27ffdfffac00dc644e` (tree
`b3914db2a73a8519af218cef24b19a260f1dbbfe`), artifact17995043258,
ZIP323.902 bytes SHA-256 `391aa163f374c3e48570ec13847be2ef70311608ac4a1d75b4e9b1fc05f1b6e3`, CRC OK.
Gradle construye debug/release y variante local+androidTest; aislamiento APK,
certificados, guardas, red simulada de forma explícita con activeNetwork real,
Auth emulador real, fixture original y hash leído por web peer, todos verdes.
Teardown exacto incluso con fallo: display/red/reverse/paquetes restaurados.
Normal411/100 FULL local PASS: 17 muestras reales 10→9→8→7→6 pin=serie,
5 segundos distintos, cancelación real y restauración exacta, pin314ms/140ms
tras raw+VM, frame PNG. Compacto320/150: viewport real [0,80,320,616] estable
225ms, primera serie un toque físico con DOWN/UP original manejados, pin367ms
(117 tras raw+VM). 17 muestras 10→6 iguales, cinco segundos distintos,
pausa 2202ms, expiración00:00 medido13s, una alerta real 3ms tarde, segundo
set distinto mismo12 pin276ms (23 tras raw+VM) y dato previo medido confirmado.
Frames running/paused/expired reales. No se afirma tercer set, guardado,
lock, ni gate íntegro. Fallo posterior antes de tocar Quitar última:
line1374→935 `NO_SAFE_LANE`, slot0 9ms, 144 carriles, cero swipes,
lista activa[0,208,320,616], safe[54,232,266,584]. Captura sintética muestra
campos serie2 y botón activo que ocupan los extremos inferiores de los
carriles fijos; el texto medido y huecos pasivos quedan fuera de esas bandas.
No es prueba de fallo del cronómetro ni del botón Quitar.

Único ajuste siguiente de arnés: solo compacto Quitar última/+Serie, cuando
los 144 carriles previos no encuentran ninguno, derivar intervalos verticales
libres de la unión de rectángulos accionables/editables del árbol actual,
ampliados4dp en ambos ejes y recortados al safe existente. En mismos9 x,
intervalos positivos, extremos interiores/mitad, hasta16 huecos por x,
hasta128 pares ordenados por distancia a recorrido moderado96–240dp;
ningún gesto de prueba, mismo único swipe real24 pasos, reserva conservadora
40ms/paso+300 settle, mismos5s/7 slots. Conserva validación de path/overlay,
root/list/24dp/insets/owner/captura y segundo árbol fresco; si nuevo objetivo
está dentro se retorna, si aparece parcial/cambia o pierde separación padded
se consume slot sin arrastre. Counts seguros por causa de rechazo, huecos,
candidatos y geometría elegida. Sin cambios al producto, reloj, filas o gates.
En esos dos controles compactos también se exige margen vertical positivo
4dp para sus label/action completos a partir del árbol real, además de los
48dp y todas las guardas en readiness y ambos árboles del toque final.
Objetivo visible en un borde ambiguo no se convierte en un tap (dirección
solo con un borde probado); movimiento entre árboles consume settle.
Contexto adicional de los dos literales compactos: tanto dirección del borde
como control completo prueban pertenecer al único ancestro real de esa lista,
intersección positiva action/label, horizontal dentro de lista y el label
contenido en acción/lista/root. Literal visible sin acción/contexto exactos
consume slot existente sin arrastre (árbol inicial y fresco), ambigüedad
falla cerrado; nunca se trata como ausencia para un scroll ciego.

### Preservar la fila que acaba de activar el usuario

Local run52160522813, head `92d11836850027897d3400af5930c0a2260c6fdd`,
tree `1d3ab36fbd18780e66fb1d5883024a7367217081`, artifact17996049066,
ZIP178.196 bytes SHA256 `8eadce8f38a4f9d9d99943b19344d3aef28096572ed90283e5592519a0da3ae4`,
CRC verificado. Construcción/aislamiento/guardas/servicios locales, fixture,
lector web, layout y teardown OK. Normal411/100 completo, 13 muestras
10→6 pin=serie, cinco segundos distintos, pin421ms (166 tras raw+VM),
Cancel real y restauración exacta. Compacto: viewport inicial[0,80,320,616],
fila[34,481,286,592] estable204ms, un DOWN/UP físico manejado,
default12 raw/VM y pin461ms (131 tras raw+VM), pero tras insertar el pin la
lista pasa a[0,208,320,616] (+128) y la misma acción empieza en y609,
su label[34,609,286,616] solo7px visible. El arrastre corrector de test
x160/y580→460 (32 pasos,1082ms) perdió Activity RESUMED/foco, mismo
owner/captura. No hubo otra interacción ni samples compactos nuevos; no se
atribuye causalidad al gesto Android, sí se observa el desplazamiento de
128px por insertar el panel arriba. No se alcanzó Quitar última. Evidencia
compacta positiva anterior permanece. Ordinary retry run52160522796
job161294713201 art17997266734 ZIP29.026.666 SHA256
`321821379ea94ce4ffd51da4ba8e3b1f2a913a5031150f5d7590625ae20ec0ca`,
CRC, 72/72 no fail/error/skip; unsigned11.820.715 SHA256
`59626818fde3b0765b1ed4920381c5cbf81fb45202984b73f7f25f453a41f2cb`.
El primer intento fue HTTP429, no fallo de aserción.

Corrección visual de producto acotada: solo un START explícito aceptado
desde sin panel, con botón real previamente completo en un viewport idle,
captura las coordenadas de layout no recortadas, owner/generación/captura/
ejercicio/serie y ventana real. Conserva hasta una imagen efímera de la fila
tocada, no un mapa ni un índice aprendido. Una vez que el pin tiene altura
real y el layout es coherente, se comprueba el mismo target/generación
vigente, ventana/foco/RESUMED y sin IME, lista de mismo ancho y borde
inferior, mismo índice/offset idle, desplazamiento igual a altura del pin
y fila aún adjunta. Si solo se recortó por abajo, corrige una vez sin
animación el mínimo overflow+4dp (acotado por desplazamiento/crecimiento
de fila y tamaño disponible), scroll estándar prioridad Default: gana el
usuario. Ya visible: no mueve. No busca una fila ni toca temporizador,
DB, alarmas, preferencias, backend, permisos ni web. Primera configuración
solo con la misma geometría y foco originales; duda u otra ventana omite
el ajuste. Se abandona al cambiar scope/estado de descanso/ventana/IME,
scroll/viewport o detach, al fallar START o si el layout no es coherente.
La misma identidad real de view/token y epoch de foco/attachment se
comprueba al mover: una pausa o pérdida de foco intermedia invalida incluso
si se recupera antes del siguiente frame. Se comprueba lectura monotónica
fresca no expirada antes de corregir, sin escrituras ni cambios al reloj.
Restore, ticks, pausa, reanudar, reemplazos, reiniciar y acciones rechazadas
no arman corrección. Cuatro pruebas puras nuevas de geometría y elegibilidad,
incluida situación real compacta e interior normal, sin sustituir prueba
real. La prueba ventana real debe demostrar pin y misma fila completa sin
NINGÚN swipe del arnés después de ese primer toque, comparar desplazamiento
y corrección medida con tolerancia geométrica2px, margen4dp y 48dp en ambas configuraciones,
y luego todos los cinco segundos originales y fases temporales, tres
series/guardado/web. Si en normal sigue completa no se exige movimiento.
Receipts y validadores host adicionales, no se cambia ningún límite de
tiempo/reloj; esta revisión aún requiere compilación y pruebas exactas.

### Anchor: ordinario verde, empaquetado local sin causa detallada

Exact head81a0cf676dabb029af4f13c8cda02a1b8d444659 tree
e4c03d0dabf6d88258ca66750876249ecb78446b. Ordinario run52164005346
job161303290587 artifact17997797369 ZIP29.071.161 bytes SHA256
`e7d865a007359b9642d17762b11b8b03756e1071b26ab557c4ed6a313b0d118c`,
CRC OK, 13 suites, 76 pruebas únicas, 0 fail/error/skip, cuatro nuevas
de anclaje todas verdes, otros nueve workflows verdes. APK unsigned
11.837.099 bytes SHA256
`c24da97c8889a5aacca3e63de2a27fdb1b0e46d6c86fdbd443898e416bbc63bf`,
CRC OK. No es aceptación instalada del ajuste visual.
Diagnóstico local run52164005355 job161303290458: compila Kotlin debug,
release, timerLocalQa y timerLocalQaAndroidTest, ensambla APK debug/local;
falla :app:packageRelease, wrapper genérico
PackageAndroidArtifact$IncrementalSplitterRunnable después de 6m40s, sin
causa anidada impresa. No alcanza emulador/servicio/cuenta ni genera
artifact. No se confirma espacio, memoria, ZIP, red, ni defecto de fuente;
el mismo source empaqueta release en ordinario. No reintento ciego.
La siguiente revisión solo instrumenta la misma invocación local de
cuatro assemble + flags/worker/timeout intactos, añade --stacktrace en
archivo efímero privado RUNNER_TEMP (borrado tras resumir, nunca
stdout/artefacto). Receipt fija antes de lanzar y preserva exit real
antes de análisis; alias de task/status, clases/métodos/lineas de stack
allowlisted, categorías conocidas de causas anidadas, números de espacio/
inodos/memoria/tiempo, y etiquetas fijas de APK (existencia/tamaño/hash/CRC,
nunca bytes/paths/mensajes/args/env). Conteos acotados para no reconocidos.
Autoprueba de parser con cadenas privadas simuladas, no exportadas.
Si build falla, el mismo resultado rojo impide arrancar emulador;
si falla la propia evidencia, no se declara éxito. Incluso exit0 de Gradle
no arranca emulador sin los cuatro APK exactos presentes, >0 bytes,
hash válido y CRC OK sin error de lectura; conserva gradleExit0 y falla
cerrado si faltan/están dañados (un exit nozero original no se altera).
No cambia APK fuente,
runner, dependencia, worker, reglas, cuentas, reloj, pruebas o gates
ordinario/release/servicio. Nueva revisión requiere ambos gates exactos.

### Anchor todavía sin corrección real: diagnóstico de la rama exacta

Exact head `ec4686f15b833420d9eee0d8c995a66d7116225b`, tree
`e0dcd978432a71292b127f9fee14d4b9a046cb13`, ordinario run52166092116
job161310017735 artifact17998183270 ZIP29.075.580 SHA256
`b761a9f79c707ce99068865d5bcfd9c7e17cef12fa604a1105c0f03655a1b395`,
CRC OK, 13 suites, 76/76 únicas, 0 fail/error/skip, diez workflows
ordinarios verdes. APK unsigned11.837.099 SHA256
`c24da97c8889a5aacca3e63de2a27fdb1b0e46d6c86fdbd443898e416bbc63bf`.
Local run52166092094 job161310017768 artifact17998921639 ZIP184.914 SHA256
`fe00d14b81d841b060cd3acf7d3d76aaa1ee648228ba8cf921ef290b996f42bb`
CRC OK. Nuevo receipt package gradleExit0, cuatro APKs válidos/CRC/hash,
release coincide con ordinario, 298636ms; no determina causa anterior.
Aislamiento/guardas/Auth demo/red local/fixture/lector peer/layout/teardown
todos OK. Normal pre row[90,1673,990,1820] / list[0,210,1080,1857], 248ms
estable, un DOWN/UP real manejado y default12 raw/VM, pin363ms (139 tras
raw/VM); la nueva espera sin swipe falla con anchorAfterStart=null.
Captura real del mismo entrenamiento: pin00:07 y medido00:05, campos
de la serie visibles pero botón de descanso completamente fuera de viewport.
No se ha aplicado la compensación observable; no se sabe todavía qué
guard exacta la rechazó. No se puede afirmar detach del nodo.
Normal restaurado con todas las guardas exactas. Compacto inicial
list[0,80,320,616] estable232ms, primer arrastre real x160/y440→200
804ms alcanza label[34,584,286,616] y padre[34,584,286,640] recortado por
abajo; segundo corrector x160/y557→437 745ms, siguientes slots Activity
CREATED/foreground no app/foco ausente, mismo owner/captura, ningún tap
ni sample. No inferir causa del gesto de sistema ni modificar carriles
en esta revisión. No se declara correcto el anchor, ni gate completo.

Nuevo diagnóstico estrictamente pasivo: interfaz tipada opcional común,
GymApplication ordinaria/release no la implementa ni registra nada.
Solo la variante local aislada implementa recorder efímero en memoria,
armado justo antes de la única pulsación física después de sus guardas
de ownership/capture/fixture/list/action/focus. Max32 eventos de enums
fijos, geometría numérica/booleanos, dedup consecutivo, primer31/último
+ conteo de omitidos. No IDs, labels, texto, token, objetos de ventana,
excepción, DB, reloj, archivo de producto ni red. No timer/scroll/guard
modificado: se registran ramas de la misma evaluación, ventana/epoch/
foco/IME, scopes/generación nueva booleano, layout row/list no recortado,
viewportSize/índice/offset, arm/altura pin/entrada/consumo/frame, rechazo
puro/corrección calculada, cancelación/invalidación y retorno de scrollBy.
Misma lectura monotónica original; ninguna lectura extra al reloj ni
gesto/layout forzado. Se conserva el último árbol de app ya observado
al no resolver control, no raw UI ni consulta adicional, con forma segura
de contexto/rectángulos. El report existente recibe trace de esta única
acción (o vacío si no llegó al callback) y se desarma en finally, preserva
fallo original. Si el caso local fuera verde se exige trace no vacío.
No nuevas cuentas reales; mismos deadlines, gestos, pruebas, 4dp/48dp,
muestras y fases, ordinario/local pendientes de revisión y ejecución.

### Causa reproducida en las dos ventanas: cancelación del efecto

Exact head `ac9ad8acb298bc2817a69b2e86de946be01696b6`, tree
`da9c6b143be44f4010e6f174d02566f3064624f2`; local run52168537401
job161317912566 artifact17998764442 ZIP220.614 SHA256
`1cdaf29756b02a1e88c813167b04906fd14a9bdf70df9d9f96cc2fd72bd78bd9`,
CRC OK. Gradle cuatro APK/guardas/Auth demo/fixture/layout/teardown OK.
Normal: pre fila[90,1673,990,1820] lista[0,210,1080,1857], índice0/offset0;
tap real, default12, pin287ms (36 tras raw/VM), post lista[0,495,1080,1857]
y ausencia del botón del árbol real. Compacto: esta vez sí llega al toque
real, pre fila[34,447,286,558] lista[0,80,320,616], índice2/offset145, pin
399ms (131 tras raw/VM), tras pin fila recortada[34,575,286,640] y lista
[0,208,320,616], corrección observada0; no swipe después de tocar.

Los dos traces completos15 eventos, omitidos0, **misma secuencia**:
CAPTURE_SCOPE/WINDOW/FRAME y CAPTURE OK; ADMIT_SCOPE/WINDOW/FRAME,
acción aceptada/gen nueva y ARM OK; PIN_MEASURED real (285px normal,
128px compacto), EFFECT_SCOPE OK, CONSUMED_HINT, después
AFTER_FRAME/FRAME_CANCELLED y nuevo EFFECT/NO_ARM. Nunca llega al frame
reanudado ni a cálculo/scroll, no es problema de coordenadas/owner ni
de aritmética demostrado. La clave del efecto anterior incluía
`pinnedHeight` mutable: la altura ya puede aparecer publicada cuando
corre el efecto cuya clave se obtuvo antes de la medida; la
recomposición posterior lo cancela. La secuencia prueba cancelación
después de consumir, no se registró la clave previa exacta.
Normal restaura snapshot/settings/files/cola/red con todas las guardas.
Ordinario exacto run52168537372 job161317912258 artifact17999153335
ZIP106.726 SHA256 `93631c8f19cfa1b1dd663209b3d6d48d3c5c5e226a5a92a0c6efc1f5f4f55def`,
CRC; 76 pruebas, 52 fallan en sandbox fetch oficial
org.robolectric:android-all-instrumented:9-robolectric-4913185-2-i7
HTTP429 en todos los stacks (24 pasan incluido anchor4). Único retry
job161320938316 después de >4min, falla antes de pruebas por HTTP429
oficial nativeruntime-dist-compat1.0.16 en generateDebugUnitTestLintModel;
sin nuevo artifact. No más retry ni cambio de fuente/proveedor.

Corrección acotada: una corrutina de anclaje atada a las claves inmutables
gen de solicitud/gen activa/holder owner/captura, **no a la altura de
layout**. Una corrutina con clave anticuada no toma ni borra una solicitud
nueva. El callback onSizeChanged publica una medición real de instancia
única taggeada por gen activa (holder en scope); al admitir START se
reinicia. Si falta una positiva de esa misma gen, snapshotFlow espera
la medida real o invalidación de identidad/epoch observado, máximo1s
solo espera visual; no temporizador fake ni cambio de duración/deadline.
Cancelación/timeout/invalidación solo borra referencia exacta aún armada.
Al llegar la medida, revalidación del scope/ventana, foco/IME/RESUMED,
idle y !expired fresco, consume una vez antes de frame. Verifica la misma
instancia de medición positiva (incluso resize de vuelta al mismo tamaño
invalida) y todas las guardas geométricas/owner/ventana antes y dentro
de scroll Default, sin retry ni rearmar. La solicitud no revive al
restaurar/tick/otra gen. No cambia rest/DB/alarm/default/web/gestos.
Se añade test puro ligado a la decisión usada en snapshotFlow de espera
ausente/obsoleta→positiva exacta, invalidación y cambio de instancia
(mismo tamaño tampoco permite reuso), total77. La prueba real mantiene
las medidas8s/five distinct, margen4dp/48/5s/no-posttap-swipe y todas las
fases. Además evidencia local de un consumo de solicitud, frame real
reanudado y una corrección positiva con requested/consumed coherentes
con geometría ±2px (o ALREADY_VISIBLE sin scroll si cabe); ningún evento
omitido/cancelado en esa corrección exitosa. No gate reducido ni nueva
cuenta persistente. Aún pendiente compilación y ejecución exactas.

### Anchor real corregido, primera serie compacta completa; falta segunda fila

Exact head `d69bcb0e85ae68ba4f66ce846ec4a52de1e4a284`, tree
`35e89ffecd8627097ddea829f9401bea6fc66143`; local run52170818966
job161325279830 artifact18000337858 ZIP336.426 SHA256
`a5b88ef9f07f776b3059a96bea02271918a53f10278400f3ad33fe20b2f2072f`
CRC OK. Gradle, cuatro APK/aislamiento/guardas/session fixture/layout/
teardown todos OK. **Anclaje real demostrado en ambas ventanas**:
normal pin285, row pre[90,1673,990,1820] y post[90,1699,990,1846]
lista nueva[0,495,1080,1857], requested=consumed=observado259px,
margen11px, 13ms receipt sin swipe; 23 eventos, omitidos0, frame real
reanudado y un único movimiento. Normal completo: pin767ms/143 tras
raw+VM, 14 muestras genuinas12→8 y cinco segundos distintos, pin y fila,
Cancel real y restauración exacta. Compacto pin128, fila
pre[34,479,286,590]→post[34,501,286,612] lista[0,208,320,616],
requested=consumed=observado106px, margen4px, 7ms receipt sin swipe,
23/0, un frame/corrección real; pin330ms/125 tras raw+VM.
16 muestras12→8 y cinco segundos distintos, pausa2222ms, expiry00,
medido13s, una alerta5ms tarde, frames reales running/paused/expired.
No se afirma segunda/tercera serie/guardado/lock en este intento.

Fallo del arnés ANTES del toque segunda serie: tras dos gestos interiores
159px x160 y496→337, costes reales843/1544ms (segundo48.25ms/paso),
slot3 candidato corrector estable tras312ms, acción[34,511,286,622]
label[34,511,286,616], lista[0,208,320,616], root[0,0,320,640].
Exactamente6px recorte por borde inferior y 4px margen => déficit10px;
parent completo contenido en root y bottom622<640. Corrección anterior
120dp/32 pasos reserva1280+300; tiempo restante1445ms (elapsed3555),
no gesto/tap adicional, no cambio de owner/captura/foco probado ahí.
No es fallo del anchor ni del reloj. Ordinario run52170818971
job161325279764 HTTP429 oficial nativeruntime-dist-compat1.0.16 en
generateDebugUnitTestLintModel sin XML/artefacto, no repetir hasta
recuperación/cadencia, sin cambio de origen.

Único ajuste de arnés propuesto: solo compacta, filas2/3 posteriores,
exacta y estable BOTTOM, acción real ≥48dp y root-contained, bottom
estrictamente antes de root, label/contexto/ancestry/list intersection
válidos del selector existente, parte recortada real positiva y déficit
incl margen≤16dp. Reusa mismos carriles centrales finitos, recorrido
natural pequeño48–64dp (preferir48) y16 pasos para ese déficit conocido,
padded4dp ambos extremos, resguardo24dp/insets/root/list/path/overlay,
scope/foco y segunda prueba fresca del mismo borde/deficit sin cambio.
Reserva más conservadora60ms/paso+300=1260 basada en coste observado,
mismos5s/7 slots/300 settle y estabilidad≥200ms, 4dp/48 completos antes
del único tap existente. No se garantiza que otro settle quepa: fail
cerrado si no hay carril válido/presupuesto/contexto. No desplazamiento
por selector difuso, recuperación artificial, swipe de prueba o toque
parcial; primera fila/normal/otros bordes/carriles y producto intactos.
No nuevas cuentas persistentes, no gate relajar ni publicación APK.

### Venue local alternativa, explícitamente navegación de accesibilidad

Exact head `594508c433dcece105b406c1baeaeee91dae3bdd`, tree
`3673a030f935f15ff8b14e9416ec0255c421e81d`. Ordinario run52173054873
job161332453098 artifact18000768740 ZIP29.105.148 SHA256
`d4e10a4128c30e94dc949f86e22d840b0a774b41217d835ab1589993fd954d51`,
CRC OK, 13 suites77/77 únicas 0fail/error/skip y diez workflows verdes.
APK unsigned11.853.483 SHA256
`dfa017b0c26e45e8a3bab39b65dc56483bc16d9cff4ed6fb3f2e89ce7e21a2b0`
CRC; **mismos bytes** que APK unsigned del diagnóstico local d69bcb
artifact18000337858 con los dos anchor reales positivos259/106px.
Local run52173054846 job161332453562 artifact18001137814 ZIP187.044
SHA256 `359c61a2afdcda1b71632e6cd0125786e21f6c6db87cd1f5b3e22b340f5539e1`,
CRC; cuatro APK/isolation/demo Auth/fixture/layout/teardown OK.
Normal otra vez completo, anchor259/23/0, receipt11ms no posttap swipe,
pin530ms/159 tras rawVM, 16 muestras reales12→8, Cancel/restauración
exactos. Compacto NO llegó primer toque: x160 y440→200 649ms, row
label603–616 parent603–640 recortado, viejo corrector x160 y557→437
913ms y después Activity CREATED/no app/foco slots3–6, mismo capture.
No alcanzó la nueva rama de déficit pequeño de serie2/3. Se preserva este
rojo y los resultados positivos previos; no se demuestra causalidad de
gestos del SO. Basta de cambiar carriles físicos por ensayo/error.

Diagnóstico local adicional explícito: workflow automático PR135
`accessibility-page` elegido antes del proceso compacto, etiqueta de
artefacto/mode receipt/host propios; el dispatch local físico previo
permanece `physical`, normal sigue físico y **workflow live íntegro
físico/anchor positivo sin modificaciones**. Solo opt-in .timerqa demo
con scope owner/gen/capture exacto. Para preparar la visibilidad de
controles se permite una acción estándar de navegación de accesibilidad
en el único LazyColumn real visible/enabled/scrollable/noeditable
del mismo app. [API oficial de acciones de accesibilidad](https://developer.android.com/reference/android/view/accessibility/AccessibilityNodeInfo.AccessibilityAction).
Dos árboles actuales exactos verifican root/window/list path/rect,
overlay/IME/foco/RESUMED y scope, objetivo ausente o mismo borde
real estable, sin acción si está completo, ambiguo o cambió.
Reobtiene del root real el nodo exacto por su path, verifica paquete/
window/bounds/acción soportada FORWARD/BACKWARD o UP/DOWN, y un único
performAction de página, sin argumentos fraccionales, sin CLICK,
SHOW_ON_SCREEN, TO_POSITION ni estado/selector directo de Compose.
Recicla los nodos. Mismo slot real, reserva, 5s/max7/300ms y
estabilidad≥200ms, 4dp/48 donde se exigían. Después verifica otra
vez ventana/lista/scope/target y movimiento real por progreso del
control exacto o geometría de marcadores conocidos en la misma lista;
bool accepted solo no basta; pérdida de target, borde opuesto,
no movimiento, error/deadline => rojo, nunca fallback a gesto físico.
Todos los taps del workout/field/menu/save siguen físicos, sin cambiar
entrada de valores ni pruebas/cronómetro/default/offline/lock/guardado/
lectura y limpieza. Report alternativo enum, conteos y geometría segura,
cero swipes de navegación física y **cero navegación de cualquier tipo
del primer START hasta terminar sus muestras** (movimiento del propio
anchor se sigue probando). Si esta nueva preparación deja primera fila
ya interior, puede demostrar ALREADY_VISIBLE sin movimiento por
geometría/trace real, etiquetado explícito NO prueba anchor positivo
compacto físico; si necesita corrección, misma prueba positiva real.
Positivo previo con mismos bytes permanece. Ninguna sustitución del
gate live, del físico ni de aceptación del dispositivo, sin nueva
cuenta real ni cambio de producto. Diagnóstico pendiente de ejecución.

### Una página real aceptada: movimiento visual posterior a primera observación

Exact head `77134d92144ed0c29b0703821ba4bfc062a75262`, tree
`902b076212634fb9ab15881dd4148f2bb158e394`, ordinario run52176050794
job161342219202 artifact18002319328 ZIP29.105.218 SHA256
`f4a4909ccfd0114fd7a2c5abf788addb7958321f613d9cabe8bef3e140cec5fa`,
CRC OK, 77/77, 13 suites, 0fail/error/skip y diez workflows verdes,
unsigned11.853.483 SHA256 dfa017b0c26e45e8a3bab39b65dc56483bc16d9cff4ed6fb3f2e89ce7e21a2b0,
mismos bytes de producto. Local alternate run52176050841 job161342218999,
artifact18003221355 ZIP217.532 SHA256
`2de8d4d2a9c99e48374e1688e6061194177eef824d6b1b24d3727950e0c3f069`,
CRC. Mode accessibility-page explícito, cuatro APK/aislamiento/Auth demo/
layout/fixture/teardown OK. Normal físico completo: anchor259/23/0,
pin385ms/165 tras rawVM, 16 muestras12→8, Cancel/restauración.
Compacto: una acción Android FORWARD real en lista actual [0,80,320,616]
aceptada en19ms, cero swipes, mismo owner/gen/capture/app/window/list/foco/
RESUMED/IME clear. Primera observación tras300ms: target ausente antes
y después, known markers0, no movimiento acreditado todavía, rojo (sin
toque ni reloj compacto en este intento). **PNG sintética posterior,
solo del mismo entrenamiento autorizado, muestra Serie1 completa
y333–443 y campos Serie2, con movimiento visual eventual**, sin otra
acción en catch. No se confunde retorno boolean con movimiento y no se
afirma scroll físico ni gate de release.

Ajuste de evidencia acotado: tras una página aceptada mantiene el mismo
baseline real inmutable y la acción pendiente. Si tras settle300 aún no
se acredita progreso, usa únicamente slots ya existentes de
read-only observación cada300ms, mismo shared5s/max7; no otra página,
gesto, tap, dismissación o relaunch mientras pendiente. Cada lectura
misma app/root/window/list path+rect, decor/insets/foco/RESUMED/IME/overlay,
scope exacto, target exacto o marcadores conocidos reales. Progreso
direccional contra baseline, espera geometría real estable≥200ms,
incluidos marcadores cuando target sigue ausente. Target completo por sí
solo no acredita desplazamiento: avance direccional de ambos bordes
o nueva aparición, y si al desencajarse del clip cambia el tamaño sin
avance comparable, se exige corroboración de marcador común direccional.
Cualquier marcador común de avance contrario invalida la prueba. Si se vio target y
desaparece, cruza borde opuesto, se desplaza al contrario, queda
ambiguo, cambia scope/ventana, no progresa o expira presupuesto: rojo.
Un proof final por acción con observaciones acotadas ≤7/slots de verdad,
tiempo, no truncado y settled en verde exige al menos dos observaciones
con progreso, separación real≥200ms y coherencia de los campos finales; no lectura de labels arbitrarios,
ni callback del producto, ni fake clock. Solo después del progreso
estable se alcanza target completo4dp/48 y toque físico normal, o una
nueva página legítima si aún falta visibilidad. Sin cambiar timer,
anchor, gesto físico original, normal, live, firmas o cuentas persistentes.


### Progreso real local alternativo: dos series y quitar la última sin parar el reloj

Exact head `afe03b21180832104ff6ac8f711bf138bb73b81f`,
tree `3b7d0fd4a6520959c49123ac4fb9ca72e2e26e6a`. Ordinario
run52178446420 job161349941345 artifact18002324967: ZIP29.109.527
SHA256 `41039eefd12aa3f3b2fccb42fa8265bdaba7f7914a2dd0b56dc40d25d05f4014`,
CRC, 13 suites 77/77, diez workflows verdes, mismo unsigned11.853.483
SHA256 dfa017b0c26e45e8a3bab39b65dc56483bc16d9cff4ed6fb3f2e89ce7e21a2b0.
Local alternate run52178446386 job161349941180 artifact18004060847
ZIP330.293 SHA256 `4bd3771c2ba66ba45bd399c69fce911b6eb884c46f38f125c940c4ba6122ed51`,
CRC, normal completo y aislamiento/teardown OK. Compacto tres páginas
Android reales FORWARD aceptadas6/3/5ms, respectivamente; primera lectura
308/306/305ms target ausente; segunda614/611/609ms exact target; tercera
919/926/917ms estable305/315/308ms. Sin ningún swipe. Primera fila real
tap DOWN/UP entregados, default12, pin412ms/153 tras rawVM, fila real
interior antes y después con corrección0 (solo evidencia alterna, NO
regresión positiva física); cero navegación desde primer tap a muestras.
16 lecturas reales, cinco segundos distintos, pausa2204ms, expiración00,
medido13, aviso único8ms. Segunda fila física default12, pin517ms/206,
medida previa exacta verificada. Quitar última físico; dos series y
misma segunda generación activa conservada comprobadas antes de +Serie.
Falla test línea1145→1960: +Serie ausente, FORWARD no anunciado, acción
no ejecutada. La PNG del propio workout muestra notas ejercicio,
notas entrenamiento, Guardar y Descartar y pin00:11 serie2. No tercer
start/save/lock todavía ni compacta completa. El artefacto conserva la
distinción alternativo vs físico/live.

Corrección de navegación solo local alterna y solo petición exacta
+Serie inmediatamente después de quitar última, con una sola actividad
de fuerza sintética, dos filas y misma generación/owner/capture/serie2/
duración12/running en raw y VM antes de acción y durante observación.
Si exact target presente, ruta original completa/clipped. Si
verdaderamente ausente en ambas trees, se requiere prueba idéntica
de los marcadores terminales exactos (acción real Guardar≥48dp y etiqueta,
literal Descartar visible y habilitado después de Guardar, ambos bajo
la lista y contenidos en root/list, mismos paths/rect/window). Orden
real de SessionScreen: +Serie/Quitar preceden notas y ambos terminales.
No se toca Descartar. Solo con el nodo real reacquirido que anuncia
BACKWARD/UP y NO FORWARD/DOWN se elige una única página BACKWARD/UP
antes de cualquier acción; no prueba FORWARD ni fallback. Si marcador
falta/cambia o acción no está anunciada, rojo/settle ya presupuestado.
Mismo scope/foco/IME/overlay y pending read-only real/5s/7/300/200/
4dp/48, sin repetir reversa ausente ni alterar taps físicos, reloj,
producto, normal/físico/live, cuentas reales o entrega. Host valida
la prueba terminal si se usó. Ejecución exacta pendiente.


### Campo real tercera serie: foco visual/IME, predicado accesible pendiente

Exact head `d37d6ba68df426d7a2cd510b280b7b33a56ce477`,
tree `4d2b327ec0be640c0e224addb2c30ff29b1dd9bc`. Ordinario
run52180688300 job161357161048 artifact18004547808: ZIP29.109.656
SHA256 `d46764c9a25dfff9ec1d78b1ddfd48e1702e1212994fedfc1a30b7ef22320295`,
CRC, 13 suites77/77, diez workflows verdes, mismo producto unsigned
11.853.483 SHA256 dfa017b0c26e45e8a3bab39b65dc56483bc16d9cff4ed6fb3f2e89ce7e21a2b0.
Local alternate run52180688343 job161357160742 artifact18004098296:
ZIP325.834 SHA256 `8bb08e6315501e96210fa5053a8c1da89c202c49db598e2dd5201a2497bcffa4`,
CRC, aislamiento/normal 16 muestras completo/teardown OK. Compacto
17 muestras/5 segundos distintos, pin360 y307ms para dos starts12,
pausa2202ms, expiración00/medido13, aviso único4ms. Cinco acciones
reales de página sin swipe, las tres primeras FORWARD asentadas.
**Cuarta realmente BACKWARD** 5ms, reverse-only anunciado, Guardar
[20,438,300,502], Descartar[32,524,288,588], +Serie ausente→acción
[34,523,128,571] estable304ms. Quitar y +Serie físicos, DB dos→tres,
misma segunda generación preservada al quitar, medida previa verificada.
Quinta FORWARD 2ms, campo third load de clip[34,600,155,640] a
[34,220,155,290] estable303ms. Actual toque previo a espera de foco;
falla línea1602, `tree(true,originalWindow).nodes.any{visible &&
editable && focused && predicate}`, antes de SET_TEXT. PNG propia
muestra contorno verde campo Carga kg vacío tercera serie, teclado
numérico y pin00:03 serie2. No prueba por sí sola la cláusula semántica
que falla ni bug producto/foco/raíz; third start y guardado aún no.

Diagnóstico solamente primer campo exacto Carga kg de serie3 en
`accessibility-page` local: snapshot ya comprobado real antes del
único tap (ventana esperada, flags y rect/path en memoria, coincidencias
literales booleanas), mismo predicado/deadline5s, mismas consultas
reales appRoot/tree con IME. Registra exclusivamente si esa espera
falla: primera/cambios/última ≤8 observaciones del app esperado,
motivos enum, root app/expected window/fallback count y metadatos
geométricos IME de ventanas ya leídas (no leer árbol de teclado),
conteos exact text/description y editable/focused/visible, candidatos
≤6 y ancestros≤6 con flags/rect/depth y coincidencias literal/contiene
booleanas. Ningún texto de nodo ni otra app, lectura adicional de
árbol/DB/VM, nuevo tap o fallback, cambio del selector, fake clock,
tiempo, producto o resto de gates. Persiste receipt antes del catch
general, relanza error original y limpia observador finally. Nueva
ejecución exacta aún pendiente.


### Foco real acreditado: literal del campo pasa al hijo pasivo

Exact head `95e35e36840945c4e533fb5b1c2aaac0d97ce6e2` tree
`0e31b6ddd50cf3b122d55daa2c913a82676f928c`, Android ordinario
run52182759522 job161363866265 artifact18004583963: ZIP29.105.277,
SHA256 `d923bd06a3f0a3429d48a5f3f3d7e80385498b796f91663491f3b3848f2aceb9`,
CRC, 13 suites77/77 y mismo unsigned SHA dfa017b0c26e45e8a3bab39b65dc56483bc16d9cff4ed6fb3f2e89ce7e21a2b0.
Local alternate run52182759479 job161363866395 artifact18006091140
ZIP336.453 SHA256 `4de600c07e2ab2152cec4ce80679a96de0861d0fcf19da47b39fc81f6543e95a`,
CRC, normal completo/teardown verde, compacta dos defaults12/pin326
y343ms, cinco segundos distintos/pausa2202/expiración00/medido13/
aviso3ms, quitar y añadir físicamente hasta DB3, cinco páginas reales,
cero swipes. Falla la primera carga de tercera serie ANTES del
SET_TEXT: 94 polls/5001ms, 0 errores diagnóstico. Pre tap [34,220,155,290]
depth9 editable exact desc, sin foco. A73ms aún exact desc/sin foco.
A125ms el MISMO path/rect/window depth9 es único editable visible/
habilitado con foco, pero ya no lleva literal; exact desc aparece
en hijo inmediato depth10 mismo rect pasivo (no editable/clickable/
focused/acción click). Su ancestro depth9 es el MISMO focused editable.
A260ms IME real y misma relación conservada hasta5001ms. No problema
de foco del producto ni ventana ajena: es resolución del harness
al cambiar árbol de accesibilidad tras foco.

Solo los campos tipados auditados THIRD_LOAD/THIRD_REPS de la misma
serie3 y solo modo local alterno: en ambas trees previas al tap exact
literal único como desc en el mismo editable real (paths/rect/window),
misma prueba física de viewport/48/owner existente; un solo tap. Tras
foco, resolver solo ese mismo parent editable pre path/rect/window,
visible/habilitado y único focused editable; literal directo único o
único hijo inmediato pasivo de igual rect, sin competidores/nested
actions, contexto lista/root, ausencia de overlay. Revalidar misma
identidad label/parent en tree actual fresca; reacquirir nodo real
por app/window/path y rect/foco/editable/acción SET_TEXT anunciada,
direct desc o exact hijo inmediato real pasivo, guard actual scope+
misma identidad/overlay antes del único original SET_TEXT. Verificar
actual texto exacto en el mismo campo identificado con la espera5s
original y preservar hideIME/DB exacta posterior. Prueba acotada
por los cuatro inputs sintéticos (sin exportar valores), host exige
tap físico/contexto/identidad/acción/valor visible y DB. No selector
genérico, no fuzzy/otra acción ni otro foco, sin relajar geometría,
tiempo, reloj, normal/físico/live o producto. Para Repeticiones se
aplica únicamente si misma relación exacta se acredita; no afirmamos
que se haya observado aún. Pendiente ejecución exacta.


### Input real verificado; cierre del teclado por Back y resultado observable

Exact head `334f2dccd6a068500eecbeb2047b1d02eff3de82`
tree `fd0b6c09f1e6f2c2a1f6584db911769d29c02f5b`, Android ordinario
run52184592649 job161369805091 artifact18005423372 ZIP29.105.227
SHA256 `9290f0783888ee3e1cf57bc02ca89bbc315cf33e8b76b1a6d0e178891c120443`,
CRC, 13 suites77/77 y diez workflows verdes, mismo unsigned
dfa017b0c26e45e8a3bab39b65dc56483bc16d9cff4ed6fb3f2e89ce7e21a2b0.
Local alternate run52184592676 job161369805078 artifact18005813880
ZIP321.201 SHA256 `96641c87a2671d878b6db90ef5bce74e7743555cf8a6dfc7ed961c2d75718e83`,
CRC, normal completo/teardown correcto, compacta cinco segundos
distintos, pausa2201ms, expiración00/medido13/aviso2ms, dos starts12
pin311 y237ms, cinco páginas reales incl BACKWARD terminal verificada
y quitar/añadir físicos (DB3). Nuevo resolver de carga serie3 pasó
identidad/foco/SET_TEXT y valor visible exacto14; falla después al
cerrar teclado línea1828 (retorno false de pressBack), ANTES de la
comprobación DB posterior. PNG sintética del mismo entrenamiento
muestra 14 contorno verde, teclado ausente y pin00:07 serie2.
No afirmar que DB se comprobó ni que el retorno false implica que
no se inyectó tecla. El código oficial AndroidX UiDevice documenta
la diferencia de esperar evento de contenido tras pressBack frente
a enviar keycode directamente:
https://android.googlesource.com/platform/frameworks/support/+/f599b1e09861171c2f8aa742a72c4b3df4189b24/test/uiautomator/uiautomator/src/main/java/androidx/test/uiautomator/UiDevice.java
y documentación oficial https://developer.android.com/reference/androidx/test/uiautomator/UiDevice.
No se ha inspeccionado la release exacta 2.3.0 desde su enlace; la
diferencia explica una posibilidad, no prueba la causa del retorno.

Solo inputs typed auditados de serie3 del modo local alternate: se
mantiene un único presupuesto real5s desde readiness de teclado hasta
verificación. Exacto valor UI en mismo campo pre path/rect/window/
label y DB, mismo owner/gen/capture/foreground/workout y timer target/
gen/duración raw+VM. Si window IME e insets verdaderamente ambos
visibles y acuerdo fresco tras guard, enviar UNA misma tecla
KEYCODE_BACK por UiDevice.pressKeyCode, retorno true obligatorio.
Jamás primero pressBack, segundo Back, fallback o ignorar false.
Si ambas señales ya ausentes, ninguna tecla y receipt explícito
already-clear; discordancia solo observa tiempo restante. Después
de Back único o cierre natural, ambas señales realmente ausentes,
mismo owner/window/scope/timer y app enfocado, exacto valor visible
del mismo campo y DB; lectura post sin foco permitido solo mismo
identidad estricta y sin otro editable enfocado, nunca es destino de
input. Cualquier incertidumbre/timeout falla cerrada. Host exige
bools y discriminación cero/una tecla y ≤5s para los cuatro inputs;
original hideIME/DB/owned posterior mantiene su comprobación,
pending proof ya visible si posterior paso falla. Sin tocar generic/
modal/normal/físico/live ni producto. Exacta CI todavía pendiente.
