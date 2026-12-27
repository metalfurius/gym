# Gym Android

Cliente Kotlin/Jetpack Compose, `es.codeoverdose.gym`, Android 8 o posterior
(API 26), compilación y destino API 35. Candidato `0.1.4-pilot`, código 5.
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
en la rama `codex/android-native-previous-session`, con `android_native_qa=true` y
`real_firebase_qa=false`, `real_editor_qa=false`. Este modo explícito ejecuta
solo el recorrido nativo: los ocho fixtures de navegador no se duplican y
figuran como no aplicables, no como aprobados. Las ejecuciones normales de PR
y push siguen exigiendo los ocho, igual que el manual predeterminado, otra
rama o una combinación con otra opción QA. El gate nativo conserva su rama y
autorización exactas. Usa un
emulador API 36 acelerado, crea su propia cuenta sintética, instala la 0.1 del
artefacto histórico verificado y actualiza a 0.1.4. Ambos APK se firman con una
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
nuevo SHA deben incluir la suite y los cinco recorridos instalados completos.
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
EN/claro conserva su carácter obligatorio. Crono 0.1.3/código 4 alcanzó
la aceptación de fuente y APK sintético instalado en
[PR #133](https://github.com/metalfurius/gym/pull/133),
[recorrido instalado](https://github.com/metalfurius/gym/actions/runs/52072868125)
y [Android main](https://github.com/metalfurius/gym/actions/runs/52074496732).
La fuente aprobada no acredita el dispositivo físico.

### Última sesión a mano

La referencia del ejercicio de fuerza muestra fecha de la última sesión
confirmada disponible y los valores previos de la misma variante y ordinal.
Un historial local incompleto se identifica explícitamente. Los valores
históricos se muestran/copían exactamente si caben en los rangos y precisión
nativos (hasta dos decimales de carga y reps enteras), sin redondeo. No se
escribe al mostrar la referencia ni se consulta la nube para obtenerla. El botón
**Rellenar huecos** solo aplica valores válidos a cadenas exactamente vacías de
un borrador no enviado. Cero sigue siendo un valor, no ausencia; no se crean
series ni se sustituyen entradas manuales, peso corporal, descansos, notas o
preferencias. La carga de peso corporal es solo la carga adicional, nunca el
peso total. La coincidencia es estricta: espacios/case/trim, conservando acentos
y puntuación; alias contradictorios o desconocidos excluidos. Los defaults de
legado explícitos de web (dos manos, externa) solo se aplican ante ausencia de
todos los alias correspondientes. La fecha es estrictamente anterior al
inicio de la captura; empate por ID ascendente, duplicados ambiguos en una
sesión no se copian, las sesiones con operaciones pendientes/conflictivas
quedan fuera. No se presentan overlays optimistas como confirmaciones.

La caché efímera reutiliza el índice por cuenta/generación/snapshot confirmado
y exclusiones pendientes. Una identidad opaca efímera por cuenta/instancia
de base de datos cambia antes de notificar cualquier mutación de sesiones
confirmadas o su outbox, y se invalida al cerrar/reabrir incluso el mismo
helper. Nunca se reutiliza ni se persiste. Un hit de la misma identidad no
recorre la lista de sesiones ni el outbox. El índice se
construye en IO, fuera de los locks de cuenta/base. Al pulsar en IO se
contrasta esta identidad y el borrador actual en una transacción corta bajo
el scope de cuenta, sin releer el historial completo. Solo se rellenan
campos vacíos en la oferta visible al pulsar y que siguen vacíos al commit.
Un campo ocupado al pulsar y limpiado después del toque no se repuebla. Se preserva la edición
restante, las acciones obsoletas son no-op sin escrituras y la UI recarga
el borrador con su fence de versión; guardar queda inhabilitado únicamente
mientras se aplica un relleno del mismo entrenamiento. Las pruebas
reales mantienen las seis fases previas y añaden una compacta ES/oscuro
después del guardado original, con restauración de pantalla independiente;
la fase EN/claro añade un relleno que preserva la entrada manual antes de
su recorrido previo de descanso. La nueva captura temporal no se envía.
El código 5 requiere nueva revisión exacta y CI/recorrido instalados verdes
antes de firmar o distribuir. La web y PWA permanecen sin cambios.
