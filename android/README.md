# Gym Android

Cliente Kotlin/Jetpack Compose, `es.codeoverdose.gym`, Android 8 o posterior
(API 26), compilación y destino API 35. Versión inicial `0.1.0-pilot`, código 1.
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
