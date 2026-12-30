# TikDoxer

App Android (Kotlin, Jetpack Compose, Room y WorkManager) para llevar el control de **mis propias** cuentas de TikTok, hasta cinco. Es un proyecto independiente.

## De dónde salen los datos

- **Ficha pública** (con solo el usuario): la metadata de la página del perfil, una vez al día y al empezar y terminar cada live.
- **Registro automático**: un servicio espera tus lives, entra a la señal pública del chat y anota horas, público por minuto, regalos, taps, comentarios, preguntas, por dónde entra la gente, batallas y quién te sigue. Hay una escucha por cuenta. La firma de la conexión la da Euler Stream, un servicio externo.
- **Archivo «Descargar tus datos»** (opcional): solo para traer lives antiguos.

No son servicios oficiales y TikTok puede cambiarlos. Lo registrado queda en el celular, separado por cuenta, y la app no pide contraseña.

## Cómo está armada

- `nucleo/`: lee la metadata y el archivo, compara seguidores y resume lives. No depende de Android y tiene pruebas.
- `directo/`: conexión al live, conteos, batallas, cambios de seguidores y el servicio que lo mantiene encendido.
- `datos/`: base de datos, conexión y revisión diaria.
- `ui/`: tema, gráficos y pantallas.

GitHub Actions corre las pruebas y deja el APK en «Compilar APK» con cada cambio.

## Lo que no se puede saber solo con el usuario

- Lives anteriores al día en que se instaló la app.
- La lista completa de seguidores, y el nombre de quien deja de seguir y no vuelve a los lives.
- El pago exacto en dinero: la app muestra monedas y un rango estimado.
