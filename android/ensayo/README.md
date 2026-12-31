# Ensayo local de la actualización instalada

Rama desechable, nunca para fusionar. Ejecuta el guion real `android/live-qa/run-device-journey.sh`
con la versión release y la actualización desde el código de la 0.1, pero contra los emuladores
oficiales de Firebase en el propio runner. No crea cuentas reales ni contacta con el proyecto real.
No sustituye a `android_native_qa`: solo evita gastar su ejecución en un fallo del arnés.
