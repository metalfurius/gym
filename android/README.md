# Gym Android

Cliente Kotlin/Jetpack Compose, `es.codeoverdose.gym`, Android 8 o posterior
(API 26), compilación y destino API 35. Candidato `0.1.4-pilot`, código 5 (pendiente de gates y firma).
Comparte las cuentas Firebase y los contratos existentes con web/PC/PWA. La web
sigue siendo un cliente permanente. El alcance aprobado está en
[objetivo 8](../docs/roadmap/08-android-native.md).

## Construcción y pruebas

Se necesitan JDK 21, Node 24, Android SDK platform 35 y build-tools 35.0.0.
Configura `ANDROID_HOME` o `android/local.properties` con `sdk.dir`. El wrapper
incluye Gradle 8.11.1 con checksum; AGP 8.9.2 y Kotlin 2.1.20 están fijados.
La configuración Firebase pública se obtiene de `js/firebase-config.js` al
compilar. No se introducen credenciales de usuario en el proyecto.

Desde la raíz:

```sh
npm ci --ignore-scripts --prefix tests/firestore
node scripts/generate-android-contract-fixtures.mjs
git diff --exit-code -- android/app/src/test/resources/web-contracts.json
tests/firestore/node_modules/.bin/firebase emulators:exec \
  --only firestore --project demo-gym-sync --config firebase.json \
  'cd android && ./gradlew testDebugUnitTest lintDebug assembleDebug assembleRelease --console=plain'
```

Firestore local en `127.0.0.1:8189` es una dependencia obligatoria de la suite;
su ausencia falla las pruebas. No se omiten casos. El cliente Kotlin real,
SQLite, el editor web existente y las reglas sin cambios intervienen en las
pruebas de interoperabilidad. El peer solo admite el proyecto `demo-gym-sync`
y una dirección loopback. Los tokens sintéticos solo sirven en el emulador.
Robolectric cubre además fallos de disco, carreras de autenticación y entrega
del temporizador. Estas pruebas no acreditan Firebase real, PWA ni Pixel físico.
El workflow [Android](../.github/workflows/android.yml) reproduce estos comandos.

## Pruebas reales autorizadas del piloto

La 0.1 falló al entrar porque `BeginTransaction` devuelve 403 con un token
Firebase de cliente en el servicio real, aunque el emulador lo admite. La
0.1.1 usa el mismo mecanismo optimista del SDK web: lecturas normales, Commit
atómico, precondiciones y `verify` para cada documento leído y no escrito,
incluidas ausencias y el contador de sesiones. No se cambian las reglas.

La prueba manual de servicio está separada de la suite normal. Requiere una
cuenta sintética dedicada, identificada por `gym-android-pilot-…@example.invalid`,
configuración privada fuera de Git y consentimiento explícito. No acepta
credenciales de administrador ni usa datos de una cuenta personal. El archivo
contiene email/password/uid/createdAt; nunca debe adjuntarse a logs ni al PR.

```sh
cd android
./gradlew --init-script live-qa/enable.gradle \
  -Pgym.liveQaConsent=isolated-gymm-178fb \
  -Pgym.liveQaConfig=/ruta/privada/account.json \
  -Pgym.liveQaOutput=/ruta/privada/nuevo-resultado \
  testDebugUnitTest --console=plain
```

Los 17 pasos pasan por AuthStore/CloudClient/SQLite reales y el repositorio JS
existente contra `gymm-178fb`: primer y segundo acceso, token, rutinas, captura
de fuerza/cardio, cola reabierta, ediciones en ambos sentidos, conflictos,
objetivos, backup, aislamiento y borrado con tombstone. El resultado solo
incluye nombres de fase; las credenciales quedan en el mecanismo privado.
Este recorrido no se presenta como una prueba del APK instalado.

El recorrido de APK instalado se activa manualmente desde **Browser Gates**,
en la rama `codex/android-native-rest-flow`, con `android_native_qa=true` y
`real_firebase_qa=false`, `real_editor_qa=false`. Este modo explícito ejecuta
solo el recorrido nativo: los ocho fixtures de navegador no se duplican y
figuran como no aplicables, no como aprobados. Las ejecuciones normales de PR
y push siguen exigiendo los ocho, igual que el manual predeterminado, otra
rama o una combinación con otra opción QA. El gate nativo conserva su rama y
autorización exactas. Usa un
emulador API 36 acelerado, crea su propia cuenta sintética, instala la 0.1 del
artefacto histórico verificado y actualiza al candidato 0.1.4. Ambos APK se firman con una
clave efímera del runner; la firma personal no se envía a GitHub. Comprueba
borrador/cola/autenticación conservados, alarma offline desde proceso frío,
dos descansos consecutivos y sincronización/edición con el cliente web real.
Los registros se capturan primero en un directorio privado y se redactan antes
de adjuntarlos. No se publica el archivo de credenciales del dispositivo.

Estas comprobaciones se ejecutan solo con la autorización expresa para QA real;
push, PR y los ocho casos originales de navegador mantienen sus condiciones.
Una prueba API 36 no acredita el Pixel 10a con Android 17. Las pruebas físicas
siguen separadas y el objetivo permanece en curso hasta su aceptación.

La fase compacta de chrome comprueba separadamente barras de sistema con
el tema claro/oscuro de la app, protección de contraste Android conservada,
etiquetas completas en ES/EN, claro y oscuro, a 320 dp / 150 % y anchura normal /
100 %, y destinos de al menos 48 dp mediante toques reales. Conserva los cinco
elementos Material3; bajo 360 dp útiles o si el reparto estándar no cabe,
asigna cada anchura con TextMeasurer,
el estilo original y la escala real. Preserva mínimos e intrínsecos primero y
reparte los píxeles sobrantes como margen. Las etiquetas llenan su ranura y se
centran; no reduce la fuente ni oculta texto. Si una escala extrema no cabe,
permite varias líneas y crecer; si ni cinco destinos mínimos caben en una
ventana excepcionalmente estrecha, la barra permite desplazamiento horizontal.
Estos extremos no son la promesa de una sola línea de 320 dp / 150 %. Cambia las preferencias mediante
Ajustes y vuelve a ES/oscuro antes del recorrido original, que sigue exigido
sin relajar plazos ni verificaciones. El mismo tour en tamaño normal se ejecuta
tras restaurar la pantalla, antes de iniciar la segunda alarma cronometrada.
Tamaño, densidad y escala originales
se restauran y verifican; fallar la restauración detiene el recorrido.

La [evidencia fijada del piloto 0.1.1](evidence/2026-12-27-pilot-reliability.md)
no acepta automáticamente un candidato posterior. Las comprobaciones del
nuevo SHA deben incluir la suite y los siete recorridos lógicos instalados completos (nueve invocaciones).
La firma personal sigue siendo un paso separado, con la misma identidad
existente; no se sustituye su clave para resolver un bloqueo de acceso.

Los APK se generan en `app/build/outputs/apk/`. El debug utiliza una firma de
desarrollo; el release queda sin firmar. La distribución personal debe usar
una clave estable propia, guardada fuera de Git, con copia privada. Después de
alinear el APK con `zipalign`, fírmalo con `apksigner` y comprueba la firma con
`apksigner verify --verbose --print-certs`. Las actualizaciones deben conservar
esa clave, el applicationId y aumentar versionCode; no se debe desinstalar para
actualizar. La pérdida de la clave impide actualizar la instalación existente.
No se publica en Play desde esta rama.

El script `sign-personal.sh KEYSTORE PASSWORD_FILE UNSIGNED_APK OUTPUT_APK`
realiza alineado a 16 KiB, firma y verificación usando el alias `gym-personal`, sin
imprimir la contraseña. No sobrescribe un artefacto existente. Guarda la clave
y su contraseña fuera de este repositorio y conserva una copia privada. La
clave personal preparada usa la misma contraseña para el almacén y la clave.

## Datos y uso

- Login, registro y recuperación usan Firebase Authentication. Las credenciales
  se cifran con Android Keystore y se excluyen de las copias Android.
- Rutinas, sesiones guardadas y preferencias de cuenta se sincronizan. El
  borrador, la cola durable y el descanso permanecen en su instalación/propietario.
- Un guardado aceptado localmente conserva su ID al reintentar. Los conflictos
  y sus dependencias se muestran para revisión; no se descartan automáticamente.
- Solo se muestran estadísticas confirmadas. Las ediciones conservan campos
  desconocidos, identidades, fechas y formatos tipados de Firestore.
- Ajustes permite importar/exportar rutinas y exportar backup tipado de solo
  lectura. No hay restauración. Un backup local siempre se etiqueta incompleto;
  dos enumeraciones cloud estables tampoco constituyen una instantánea atómica.
- El aviso es un descanso manual entre series. El tiempo objetivo y el descanso
  realmente medido son distintos. Permisos, sonido, vibración y No molestar
  siguen los ajustes del sistema. No se promete avisar tras forzar detención.
  Con permiso de alarmas exactas se usa `setAlarmClock`: Android muestra el
  descanso como próxima alarma del sistema. Es una alarma visible iniciada por
  el usuario; evita depender de las cuotas de `setExactAndAllowWhileIdle` para
  descansos cortos consecutivos. Sin permiso se usa una alarma inexacta y la UI
  advierte que puede retrasarse. No se mantienen servicios ni wake locks.

## Aceptación pendiente

La compilación y las pruebas locales no cierran el objetivo. Antes de declarar
entrega hacen falta los recorridos reales Android↔PC/PWA, la instalación y
actualización con la misma firma y datos conservados, y varios descansos
consecutivos de 60–180 s con bloqueo, sin Internet y bajo Doze en el Pixel 10a.
También se comprobarán permisos denegados/revocados, pausa, sustitución,
cancelación, proceso eliminado, reinicio, logout y apertura repetida del aviso.
Registrar versión de Android, APK/SHA, condiciones, desfase y resultado de cada
alarma. El umbral del piloto es desfase ≤5 s con los permisos necesarios; un
resultado fuera del umbral impide dar por aceptado ese modo de entrega.
Las dos revisiones independientes del mismo commit final siguen siendo
obligatorias según [CONTRIBUTING](../CONTRIBUTING.md).


### Crono: primer corte Home y entrenamiento

El concepto B elegido mantiene el tema oscuro de bosque/lima y una alternativa
clara coherente, con preferencia persistida. La cabecera pierde el eslogan, la
navegación conserva sus cinco etiquetas y destinos, y el color activo es el
acento de Gym, no el indicador morado. Inicio mantiene la acción de entrenamiento
primero, el aviso de sincronización visible y las métricas reales en segundo plano.

El peso corporal es un campo separado de la carga por serie; los campos de carga
y repeticiones tienen etiquetas y contexto accesibles, tamaño numérico con la
fuente monoespaciada del sistema, y se apilan cuando el espacio/escala no basta.
Los modos, carga adicional de peso corporal, notas, edición, acciones y datos
siguen siendo los mismos. El único arco de descanso representa la fracción de
**tiempo restante** del temporizador existente; no crea otro reloj, animación de
avance ni alarma. Se muestran estado real, tiempo restante y medido, pausa o
reanudación, cancelación y aviso sin confirmar, sin añadir controles ficticios.

La validación añadida exige edición y toque de campos reales, geometría y contraste
compactos/normales, los controles de pausa/reanudar/cancelar, y capturas instaladas
con datos sintéticos de los campos y del segundo descanso real. Las cinco fases
instaladas y sus límites previos se conservan. Se añade el recorrido EN/claro
real con otro borrador local del fixture sintético, tras guardar y verificar
la sesión original y antes de su round-trip web; confirma, pausa, reanuda y
cancela el descanso y descarta solo ese nuevo borrador. La prueba ordinaria
EN/claro todavía es obligatoria. El APK 0.1.3-pilot (código 4) solo podrá
distribuirse con firma personal verificada y las pruebas pertinentes.

### Descanso normal: contador visible y predeterminado

En Crono el descanso es una acción explícita de cada serie, no se inicia al
escribir. Ajustes permite fijar una duración predeterminada de 1 a 86400
segundos por cuenta **en este dispositivo**, con migración única desde el
último valor histórico válido (`rest.duration`). Si todavía no existe,
el primer descanso pide configurarlo y abre el temporizador. El nuevo
`rest.default.duration` usa la tabla local de settings existente, sin cambio
de esquema o sincronización cloud. Un toque en otra serie usa el predeterminado:
conservar lo medido en la anterior, reiniciar la nueva. Repetir el toque de
la serie activa pausa o reanuda; si ya cumplió el tiempo, finaliza. Opciones
permite reiniciar/ajustar solo ese descanso o cancelarlo, y cambiar el
predeterminado para los siguientes, nunca alterar el objetivo activo
implícitamente. Un toque duplicado/desfasado no cambia una generación nueva.

El contador permanece en un espacio reservado fuera de la lista de
entrenamiento: no cubre campos ni obliga a volver arriba. Muestra segundos
restantes por techo y medidos por suelo desde una lectura monotónica común a
la serie activa y el arco. En el control de cada serie se reserva anchura
medida en píxeles para el valor actual, 1440:00 y ambas etiquetas localizadas;
el texto conserva tamaño completo y alineación a la derecha. Si el interior
no permite una fila cómoda, pasa a dos niveles dentro del mismo control
accesible sin reducir el tipo. Tras cero sigue el descanso medido hasta finalizar o
iniciar otra serie. No hay escritura por tick. Tras desbloquear/reabrir, el
mismo descanso válido sigue avanzando: la lectura se suspende fuera de
RESUMED y se actualiza inmediatamente al volver. Si la vuelta normal ocurre
hasta cinco segundos pasado el plazo de una generación programada del mismo
arranque, se recupera por su mismo camino de aviso y el receptor posterior no
lo duplica. El bit de programación persistido no prueba que Android conserve
la alarma; una vuelta más tardía, reinicio/actualización o un estado no
programado vencido se consume sin repetir un aviso obsoleto. El receptor
normal puede llegar tarde si Android no concede alarmas exactas. El reloj de pared solo interviene en recuperación tras cambio
de arranque. No cambia el contrato de alarma exacta ni sus permisos.

Eliminar una serie no activa no detiene el reloj; solo una eliminación
válida de la propia serie cancela su alarma. Guardar un entrenamiento valida
y encola su última intención con las medidas reales en una única transacción
local; un fallo de validación, cola, borrador o cierre del timer no consume
el descanso. Se conserva el ID y la cola original, y las acciones Android
solo ocurren tras el commit correspondiente. No se modifica web/PWA, su
modelo de contador ni el backend.

El gate nuevo se ejecuta en la misma cuenta sintética y un único borrador
adicional. Primero verifica layout medido con la regla Compose y cancela
su descanso preparatorio; otra invocación/proceso abre la Activity normal
sin regla Compose ni reloj virtual, reanuda ese borrador y observa el árbol
de accesibilidad real mediante controles físicos. A 320 dp/150 %:
tres series distintas, segundos reales observados, pausa,
vuelta a la app, alerta, duración predeterminada/override, texto ancho,
persistencia y guardado, comparación web y eliminación exacta de la sesión
adicional. Siete fases lógicas, nueve invocaciones; se conservan las seis
previas. La aceptación del Pixel físico y firma personal siguen independientes.


### Diagnóstico pasivo por cláusula (29 de diciembre)

El diagnóstico local conserva las llamadas secuenciales originales y sus límites
al comprobar el modo sin red. Antes de la aserción original, guarda por separado
las observaciones `AUTH_FORCE_TOKEN` y `REPOSITORY_REFRESH`: tipo de resultado
fijo, estado/RPC permitidos o nulos, tiempo, diferencia del contador de aperturas,
ausencia de red y continuidad del propietario. `REPOSITORY_REFRESH` describe la
operación del repositorio, no demuestra que Firestore haya recibido una petición.
El runner extrae a almacenamiento privado y valida ese JSON de esquema cerrado,
sin claves duplicadas, antes de publicarlo como evidencia y comprobar el resultado
de instrumentación, también si falla. Aprobar exige el recibo validado. El recibo
de éxito anterior sigue siendo independiente; una observación válida no convierte un rojo en aprobado.
No se exportan nombres de clase, mensajes, respuestas, credenciales o identidades.

La espera existente del botón de predeterminado conserva su plazo de cinco
segundos, estabilidad, verificación final y único toque físico. Su recibo añade
solo cláusulas de la misma instantánea ya obtenida: ancestro modal, intercepción
de ventana o nodo, actividad/foco, contención, densidad y tamaño real en dp.
Se retienen primera/cambios acotados y última observación, sin nuevas consultas
de interfaz, teclas, esperas ni destinos alternativos. Los criterios integral,
servicio real, actualización y Pixel físico continúan pendientes y separados.


### Inicio: claridad y ritmo (segundo corte visual local)

Inicio agrupa la acción Start/Resume, el estado persistente de sincronización y
el nombre real de la rutina del borrador en un solo hero. La acción y el estado
preceden al nombre completo, que envuelve sin elipsis, para que un título largo
no oculte el botón ni los bloqueos de sincronización. Un conflicto, dependencia
o cambio bloqueado indica revisión en Ajustes; no resuelve ni descarta nada.
El historial incompleto se identifica incluso si hay cambios pendientes. El
snackbar global no se filtra ni se elimina por coincidencia de texto.

La semana cero muestra solo la pista neutra, sin punto final lima, y su texto
se limita a los registros confirmados disponibles: una caché completa tampoco
prueba la frescura actual en servidor. Los datos siguen siendo los confirmados
existentes y las métricas mes/racha tienen menor
peso visual; no se añaden fuentes de datos, objetivos ni historia. Los cinco
destinos, temas, idioma, guardado y temporizador no cambian. No hay movimiento
continuo ni transición nueva: los valores reales son inmediatos también con
movimiento del sistema desactivado.

Es un candidato fuente local, no una APK ni un cambio publicado. Las nuevas
pruebas se describen en [TESTING-PLAN](../TESTING-PLAN.md). La compilación,
renderizado real, comparación de capturas ES/EN claro/oscuro, QA instalada y
revisión exacta de dos jueces siguen pendientes. La aceptación/publicación
requiere la APK funcional anterior y el primer corte visual de entrenamiento,
con rebase y verificación sobre sus bases realmente aceptadas.

### Home visual preview fixture follow-up

The first preview's three Home cases timed out in setup before geometry.
Home now has its own test-only DB path, exact raw/VM fixture and owner readiness,
due-only Android Main drain and unchanged five-second wait. Per-case classes
retain all prior layout/touch cases with the existing separate-JVM policy;
only the owned database helper closes at Application termination. Run
`--tests 'es.codeoverdose.gym.CronoHome*Test'` for all Home component cases.
CloseGuard alone did not establish a production issue. No Home production
source changed in this correction.
