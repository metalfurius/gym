# Gym: app Android nativa y web/PWA sincronizadas

Estado: alcance y orden aprobados por el propietario; implementación en curso. Ningún criterio se declara entregado hasta completar su evidencia y las revisiones exigidas. Plataforma nativa: **Android**, con **Pixel 10a** como dispositivo de referencia; versión del sistema a comprobar durante el piloto. **Web de PC y PWA se mantienen como clientes permanentes, activos y sincronizados con Android.** Distribución inicial: **uso personal mediante APK firmado**. Se compartirán **entrenamientos ya guardados y sus ediciones**; los borradores en curso y temporizadores seguirán en cada dispositivo. El aviso solicitado es de **descanso entre series**. Google Play queda para una decisión futura. La implementación está en curso; los criterios técnicos siguen abiertos hasta su validación.

## Recomendación

Desarrollar un cliente Android con **Kotlin y Jetpack Compose**, conservando el proyecto Firebase y los contratos de datos actuales como punto de partida. Ampliar Gym por etapas con **dos implementaciones de interfaz mantenidas**: Android nativo y web/PWA, sobre las mismas cuentas y datos compartidos. La web seguirá siendo utilizable desde PC y como PWA; su mantenimiento forma parte del alcance permanente.

El beneficio buscado es una experiencia Android propia: navegación, teclado, accesibilidad, ciclo de vida, almacenamiento durable e integración directa con notificaciones y alarmas. Se reduce la dependencia de una WebView y de plugins para esas capacidades. Capacitor sigue siendo una alternativa de menor coste inicial; la recomendación preferente es Android como única plataforma nativa, manteniendo también web/PWA.

El coste principal es reconstruir y verificar interfaz, lógica de aplicación y funcionamiento offline en Android, y mantener la compatibilidad con el cliente web. Kotlin y JavaScript no compartirán automáticamente su implementación: se compartirán contratos, formatos y ejemplos verificables. Conservar Firebase permite acceder al historial ya sincronizado con la misma cuenta, pero no convierte automáticamente la implementación web en nativa.

## Funcionamiento en sintonía

Los cambios guardados desde Android deben aparecer en web/PWA y los cambios guardados desde web/PWA deben aparecer en Android, con las mismas identidades, valores y resultados. Esto incluye rutinas, entrenamientos guardados y sus ediciones, preferencias que ya pertenecen a la cuenta y las vistas derivadas de esos datos.

La sincronización se verificará con conexión, después de refrescar/cargar según el contrato de cada vista y tras reconectar si había operaciones pendientes. Se documentará cuándo un cambio es local, pendiente o confirmado por el servidor. El requisito no se considerará satisfecho por usar ambos el mismo proyecto Firebase.

Se distinguirá entre datos de cuenta y estado de cada instalación. Permisos, alarmas, ajustes locales existentes y cachés tienen alcance de dispositivo. El propietario ha elegido compartir los entrenamientos ya guardados; continuar una captura todavía sin guardar desde otro dispositivo queda fuera de este alcance. El aviso se programa en el dispositivo que inicia el temporizador. El tiempo de descanso medido se comparte con la sesión guardada, sin activar alarmas en los demás dispositivos.

Un entrenamiento guardado sin conexión tiene estado local pendiente hasta sincronizarse con el servidor: no se presenta como disponible en el otro cliente antes de ello. Sus reintentos, ediciones y conflictos conservan el contrato de intención durable.

## Temporizador y límites del sistema

El primer objetivo de ampliación es el **aviso de descanso entre series**, también al cambiar de app o bloquear la pantalla. Se propone programar el aviso localmente en Android y validar su funcionamiento sin Internet; no requiere un servidor de push por descanso.

El comportamiento aprobado es: inicio manual equivalente al botón actual, un descanso activo por instalación, duración elegida por el usuario y último valor recordado localmente para su cuenta/dispositivo. El usuario puede pausar, reanudar, cancelar o sustituir el descanso. No se fija una duración universal ni se añade cuenta atrás general. Sonido y vibración siguen los controles elegidos y los ajustes/permisos de Android. La interfaz conserva la medida real de descanso separada de la duración objetivo del aviso.

El piloto utiliza `AlarmManager.setAlarmClock` con permiso de alarmas exactas para cada descanso manual. Android mostrará su indicador de próxima alarma; la interfaz lo explica antes del inicio. Esta API permite evaluar descansos consecutivos sin depender de la cuota de alarmas allow-while-idle. Sin permiso se degrada a alarma inexacta con advertencia. No se añaden servicios permanentes ni wake locks. Se reprograma al cambiar el reloj a partir del tiempo monotónico restante; la precisión física sigue pendiente de medición.

Kotlin ofrece acceso directo a las capacidades de Android; la precisión y entrega seguirán sujetas a permisos, Doze, ahorro de batería del fabricante y estado de la aplicación. Capacitor usa mecanismos nativos para esas mismas funciones: reescribir no elimina las restricciones del sistema.

El piloto debe probar varios descansos cortos consecutivos con pantalla bloqueada y sin Internet, no solo una alarma aislada. Las restricciones durante Doze y las cuotas de la API Android de alarma elegida deben medirse y resolverse dentro de las capacidades y permisos admitidos. No se promete avisar tras forzar detención ni ignorar No molestar.

El temporizador separará duración objetivo y descanso realmente medido; conservará estado e instante de vencimiento y recalculará el tiempo al recuperar la app. Pausar, cancelar o sustituir el descanso debe actualizar su programación. Finalizar el entrenamiento, cerrar sesión o cambiar de cuenta debe reconciliar o cancelar sus alarmas locales pendientes para evitar avisos de una sesión anterior. Al volver después del vencimiento se mostrará terminado sin reproducir una alarma caducada. La interacción con el aviso volverá al entrenamiento correcto sin guardar nada automáticamente.

| ID | Criterio del descanso | Evidencia prevista |
| --- | --- | --- |
| REST-01 | Inicio manual, duración editable y un solo descanso activo; objetivo y duración medida separados | Casos independientes de inicio, pausa/reanudación, sustitución y valores guardados |
| REST-02 | Avisos de descansos consecutivos con otra app visible, pantalla bloqueada y sin red en el Pixel 10a | Prueba física con instantes objetivo/recepción, repeticiones y retrasos; protocolo y umbral fijados antes de ejecutar la prueba |
| REST-03 | Cancelar, sustituir, reabrir y vencer no reproducen avisos obsoletos ni duplicados dentro del contrato acordado | Pruebas de carreras y recuperación; un aviso ya mostrado se distingue de uno pendiente |
| REST-04 | Permisos denegados/revocados y modos de batería tienen estado y límites claros | Matriz física de permiso normal/exacto, suspensión y ajustes del sistema; no presentar una alarma inexacta como puntual |
| REST-05 | Tocar el aviso vuelve a la sesión correcta y cerrar sesión/finalizar reconcilia las alarmas | Recorridos de cuenta A/B, entrenamiento terminado y apertura desde notificación sin guardado automático |
| REST-06 | Guardar la sesión conserva sus tiempos y valores compatibles con la web | Comparación Android→web/PWA de campos y tiempo medido, sin transformar el objetivo en duración registrada |

## Plan por etapas

| Etapa | Entrega propuesta | Comprobación que permite continuar |
| --- | --- | --- |
| 0. Inventario y contratos compartidos | Alcance de paridad, datos de cuenta frente a estado local, ejemplos y criterios de compatibilidad | Criterios verificables para funciones actuales, sincronización de registros guardados y descanso manual; protocolo de pruebas del piloto |
| 1. Piloto Android y sincronización cruzada | Login, rutina de prueba, captura/guardado offline y mecanismo de alarma | Cierre/reapertura sin red, creación y edición en ambos sentidos Android↔web/PWA, conflicto sin pérdida/duplicación y varios avisos con bloqueo; decidir continuar o reformular con evidencia |
| 2. Núcleo de entrenamiento | Rutinas, series/repeticiones/cargas/variantes, sesión recuperable y temporizador con avisos | Flujo completo en Android compatible con los datos web, aislamiento de cuenta, cola durable y actualización instalada con datos intactos |
| 3. Paridad funcional y mantenimiento de web | Historial y edición, progreso, calendario, Daily Hub, preferencias, ES/EN y operaciones de backup/rutinas ya entregadas en web | Contratos equivalentes, comparación de datos/cálculos y recorridos web/PWA sin regresiones; todo recorte de alcance debe aprobarse explícitamente |
| 4. APK personal y entregas compatibles | Aplicación firmada con identidad estable, instalación/actualización personal y versiones web compatibles | Instalación limpia y actualización verificadas; coexistencia de APK y PWA soportados; datos locales conservados y sincronización en ambos sentidos |

La app de prueba de la etapa 1 no acredita paridad completa. Web y PWA permanecen como clientes de uso habitual durante el desarrollo y después de publicar el APK. La extensión del desarrollo Android depende de los resultados del piloto. No se asignan fechas antes de completar esa comprobación técnica.

Restauración del historial, progresión de cargas, nuevas estadísticas y otras ampliaciones se decidirán después; no forman parte del compromiso de esta entrega. La distribución pública en Google Play tampoco pertenece a este alcance.

## Arquitectura candidata

- **Interfaz:** Jetpack Compose, con navegación y comportamiento Android; diseño de los flujos de entrenamiento a partir del producto existente.
- **Dominio:** lógica en Kotlin separada de la interfaz y de los servicios de Android; mantener la lógica JavaScript web y verificar ambas con reglas de cálculo/persistencia y fixtures de contrato comunes.
- **Datos:** Firebase Auth/Firestore para la cuenta y datos compartidos. Almacenamiento local durable, por ejemplo Room, para los estados que lo necesiten y el registro de intenciones, si el diseño lo valida.
- **Sincronización:** un único contrato explícito de propietario, operación, orden, acuse y conflicto. La persistencia offline del SDK de Firebase no equivale por sí sola al comportamiento de la cola aceptada en la web. Evitar dos colas que compitan por aplicar una misma intención.
- **Ejecución diferida:** WorkManager puede participar en sincronización diferible; el vencimiento del descanso se evalúa mediante las capacidades adecuadas de alarmas/notificaciones del sistema. No usar trabajo diferible como garantía de disparo puntual.

La elección de librerías y versiones estables se hará al preparar el piloto. Un cambio de lenguaje o de SDK no justifica cambiar los datos existentes ni introducir una migración de backend sin necesidad demostrada.

Los cambios de esquema o reglas futuras deberán tener una secuencia compatible con las versiones de APK y PWA todavía soportadas. No se asumirá que todos los clientes se actualizan a la vez: un APK personal puede seguir instalado y una PWA puede conservar un service worker anterior. Antes de un cambio incompatible se definirá la compatibilidad y, si hiciera falta, la actualización requerida y un comportamiento seguro, sin pérdida de datos. La versión web mantiene su proceso de entrega y la app su paquete firmado.

## Contratos que se deben conservar

1. Misma identidad de usuario y pertenencia de los registros. Invalidar resultados y tareas en vuelo de la cuenta anterior, conservar su cola durable aislada por propietario e impedir que se reproduzca bajo otra cuenta.
2. IDs, fechas originales, valores exactos, tipos, campos de compatibilidad y campos desconocidos. Los nombres persistidos en español no se renombrarán por crear modelos Kotlin.
3. Deduplicación por identidad: dos sesiones en un día cuentan dos veces; repetir el envío de una sesión no crea otra.
4. Intención durable, orden de operaciones, recibos y reintentos coherentes, incluida la edición offline y los conflictos con otros dispositivos.
5. Historia completa frente a ventanas parciales; reglas semanales, preferencias y resultados históricos conservados.
6. Separación entre exportar una copia e implementar restauración. Restaurar el historial sigue siendo una futura ampliación, no una capacidad ya disponible para la migración.

Se prepararán ejemplos de entradas/resultados esperados y pruebas de compatibilidad entre web y Kotlin para cálculos y payloads. Esas pruebas se complementarán con una cuenta de prueba real usando PC/web, PWA y Android, sin sustituirla por simulaciones.

## Criterios permanentes entre clientes

| ID | Resultado exigido | Evidencia prevista |
| --- | --- | --- |
| CROSS-01 | Rutinas y sesiones creadas/actualizadas en cualquiera de los clientes se ven correctamente en los demás | Recorridos reales Android→PC/PWA y PC/PWA→Android con IDs, fechas, campos y valores comparados |
| CROSS-02 | Offline y reconexión conservan las operaciones propias sin duplicarlas ni ocultar conflictos | Ambos clientes offline por separado y a la vez; edición/deleción concurrente, reintento y resolución según el contrato aceptado |
| CROSS-03 | Progreso, calendario, Daily Hub y preferencias de cuenta son coherentes sobre los mismos datos confirmados | Comparaciones para mismos datos, zona/calendario acordados y estados de completitud; distinción explícita de caché pendiente |
| CROSS-04 | Logout/cambio de cuenta no mezcla datos ni ejecuta intenciones bajo otro usuario | Cuenta A/B en Android y web, resultados en vuelo invalidados y colas durables conservadas por propietario |
| CROSS-05 | Un despliegue web y una actualización de APK no rompen al cliente compatible que sigue instalado | Matriz de versiones soportadas, actualización con borrador/cola preservados y regresiones de ambos clientes |
| CROSS-06 | PC y PWA conservan sus funciones y condiciones de entrega | Comprobaciones actuales web/app/offline/release, recorridos funcionales y actualización PWA; comprobaciones Android e integración cruzada correspondientes |

Cada cambio relevante de datos o reglas de producto debe considerar y validar ambos clientes. Las capacidades específicas de Android, como el mecanismo de notificación local, tienen aceptación propia; no se prometerán las mismas capacidades de alarma en un navegador por el hecho de compartir los datos.

## Uso combinado de PWA y Android

La app no hereda el almacenamiento del navegador. El login recupera lo sincronizado en Firebase; los borradores, la cola offline y los temporizadores que solo existan en la PWA requieren un tratamiento propio.

Se conservará el acceso permanente a web/PWA. Al empezar a usar Android se identificarán los pendientes de la instalación web: se propondrá terminarlos/sincronizarlos allí o diseñar una transferencia explícita si es necesaria. No se dará por transferido el contenido local por el mero hecho de iniciar sesión en Android. Se verificará la edición concurrente entre ambos clientes como parte del uso normal.

Las actualizaciones de la app también deben conservar entrenamiento en curso, cola y preferencias; reinstalar desde cero no demuestra que una actualización sea segura. La firma y el identificador de producción se fijarán antes de distribuir una versión para uso habitual.

## Decisiones confirmadas y preparación de ejecución

- Ya confirmado: cliente nativo **solo Android**, con un **Pixel 10a** como dispositivo de referencia.
- Ya confirmado: **APK para uso personal inicialmente**; una eventual publicación en Google Play se decidirá después.
- Ya confirmado: **web de PC y PWA se mantienen activas y sincronizadas permanentemente con la app**.
- Ya confirmado: **sincronizar entrenamientos guardados y sus ediciones**, además de las rutinas/preferencias de cuenta existentes; borradores y temporizadores locales.
- Ya confirmado: **aviso para descanso entre series**.
- Alcance de descanso aprobado: inicio manual, duración configurable recordada por dispositivo/cuenta, un descanso activo y aviso local offline sujeto a validación física.
- Al preparar el piloto: comprobar versión de Android, elegir versiones estables de herramientas y fijar protocolo/umbral medible para las alarmas, con acceso al Pixel 10a y una cuenta de prueba. Estos son datos de ejecución; no exigen más decisiones de producto para aprobar el plan.

El alcance propuesto mantiene las funciones actuales y la web como parte permanente del producto. Si el propietario quiere una primera versión Android más pequeña para acelerar el uso, se detallarán sus exclusiones; esas funciones seguirán disponibles en web/PWA hasta alcanzar la paridad acordada.

## Estado de implementación y aceptación

El alcance está aprobado. La implementación se realiza en una rama y PR de funcionalidad, con supervisión independiente. El piloto condiciona la entrega; las pruebas físicas de Android, sincronización real entre clientes y actualización instalada se registrarán por separado. Una compilación o un fixture no cierra esos criterios.

Cada implementación necesita las dos revisiones independientes del mismo commit final que exige el repositorio. Los criterios no ejecutados permanecen abiertos. No se reabre el QA-05 histórico de iOS, que sigue aplazado.

Las versiones, comandos reproducibles, artefactos y limitaciones de Android se documentan en `android/README.md` y el registro de ejecución de este objetivo.
