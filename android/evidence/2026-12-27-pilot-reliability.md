# Gym Android: evidencia fijada de fiabilidad 0.1.1

Esta es evidencia histórica del piloto, no aceptación de v1.0 ni de otro SHA.
Todos los datos y capturas de prueba son sintéticos. Web/PWA siguen en v2.8.10.

## Fuente y dos revisiones

- PR [130](https://github.com/metalfurius/gym/pull/130), head final
  `b5f96e16eff885871de5899f85476deb59b9effa`, aprobado por dos jueces independientes.
- Main integrado: `7041b6099fb49da786757b4cdd53f74a47f2d738`.
- Ambos árboles completos: `3f464673deea59a6e5a7f04e3a5c0365bd7ff7e0`.
- Main: ocho workflows verdes. Native
  [52030673868](https://github.com/metalfurius/gym/actions/runs/52030673868)
  pasó en su segundo intento tras un HTTP 429 de Maven antes de ejecutar tests.
  No se cambió código ni origen de dependencias para repetirlo.
- 48 casos / 7 suites, cero fallos/errores/omitidos; lint: 18 avisos, cero errores.
  Web: 1.765 casos / 122 suites y sus gates de cobertura/no-skips; ocho jobs
  reales de Browser Gates verdes. Los opt-ins ajenos no se ejecutaron.

## Artefacto de main

Artefacto `17945105029`, nombre `android-7041b6099fb49da786757b4cdd53f74a47f2d738-2`:
ZIP 28.894.694 bytes, SHA-256
`b948e64c4f99d934e13a4e13c46f8b85e7d1b4b30a4045d7db54cf348610a7de`.

APK release **sin firmar**: paquete `es.codeoverdose.gym`, código 2,
`0.1.1-pilot`, minSdk 26 / targetSdk 35; 11.787.943 bytes. SHA-256
`d622ae70f402ecad09974e2d164594577daa0e9e5d870313fc75020fa0d4e2d0`.
Idéntico al APK del PR aprobado. No es la distribución personal firmada.

## Recorrido real instalado

[52028864853](https://github.com/metalfurius/gym/actions/runs/52028864853),
head b5 anterior; cuatro fases `OK (1 test)` en emulador API 36 con Firebase
real y una cuenta aislada recién creada. Firma efímera de QA, no personal.
Artefacto `17942664729`: 77.049 bytes, SHA-256
`e47a506fd900c80fa23b78497f0fc2a4b76d71c28a39e23abbd477a7cab56a7e`.

- Actualización instalada código 1 → 2 conservó cuenta, borrador, cola y valores
  12,5 / 8 / 70. No se desinstaló para simular actualización.
- Primera alarma offline bajo Doze, pantalla apagada y proceso ausente durante
  109.610 ms: retraso **114 ms**, dentro del umbral prefijado de 5 s.
- Segunda alarma offline: **10 ms**, con instrumentación activa. No es otra
  prueba de proceso frío.
- Acción Continuar inicialmente visible/libre: un toque físico, sin scroll,
  misma captura y valor 70. Cajas originales: botón `[53,400..1027,547]`,
  aviso `[0,1404..1080,1647]`.
- Retorno posterior ejercita la entrada MAIN/LAUNCHER real mediante `am start -W`,
  sin extras/setters de captura, y comprueba foco/Activity/cuenta/captura. No es
  una pulsación física del icono ni del aviso.
- Intención offline tipada completa comparada con nativo/servidor/web mediante
  SHA-256 `f62d4f6704987ad62b464c1d43fd5f1e12f327c76b23556f214448f4b16d69d6`;
  edición web → Android y limpieza de los documentos fixture verificadas.
  No se afirma borrado de la cuenta Auth de prueba.
- Fase compacta real 320×640 dp / fuente 150 %: etiqueta Continuar de 200×64 px,
  dos líneas sin desbordamiento. Botón `[20,163..300,243]`, aviso
  `[0,395..320,528]`, un toque a la misma captura/70 sin scroll.
- Tamaño, densidad y fuente originales restaurados y leídos de nuevo antes del
  recorrido principal: 1080×1920, densidad 420, fuente 1.0.

## Hallazgos visuales concretos

Las imágenes originales se conservan sin retoques. Inicio demuestra la acción
principal legible, pero el reloj/iconos de estado son oscuros sobre fondo oscuro;
la navegación corta Historial y Progreso dentro de palabras al 150 %. Esos dos
fallos son el siguiente corte de accesibilidad, no motivo para rehacer la temática.
El aviso transitorio tapa contenido secundario; no se debe ocultar el estado offline.

![Inicio sintético, 320 dp y fuente 150 %](2026-12-27/pilot-0.1.1-compact-home.png)

SHA-256: `096961ef47e337a1d480ac93ea252d61d9a5f99145e2f31a16960bed44454ba8`.

![Entrenamiento sintético conservado](2026-12-27/pilot-0.1.1-compact-workout.png)

SHA-256: `ffda45d35cccb53629dad11a1f952da8015dfded8be0f86e312609d7362a7918`.

## Web y límites que permanecen

Pages deployment `8871779020` del main exacto fue positivo. La comprobación
canónica de solo lectura desde MXP verificó 103 URLs en dos barridos completos:
00:23:54–00:24:37Z y 00:24:42–00:25:23Z del 27/12/2026, ambos v2.8.10 y hashes
coherentes. No cambió ningún asset web ni se solicitó un purge innecesario.

Siguen separados: firma personal estable disponible fuera de Git, actualización
sobre la instalación personal y matriz física Pixel/Android 17 de alarmas,
permisos/batería y pulsación de avisos. La evidencia de emulador no cierra esos
criterios ni acredita paridad funcional/visual completa o una v1.0.
