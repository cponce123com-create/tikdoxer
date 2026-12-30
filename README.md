# TikDoxer

App Android (Kotlin, Jetpack Compose, Room y WorkManager) para ver las estadísticas de **mi propia** cuenta de TikTok. Es un proyecto independiente.

## De dónde salen los datos

- **Ficha pública** (con solo el usuario): la metadata de la página del perfil. No es un servicio oficial y TikTok puede cambiarlo.
- **Archivo «Descargar tus datos»** (JSON o ZIP): lives, ganancias y lista de seguidores.

Todo queda en el celular. La app no pide contraseña y se salta los mensajes del archivo.

## Cómo está armada

- `nucleo/`: lee la metadata y el archivo, compara seguidores y resume lives. No depende de Android y tiene pruebas.
- `datos/`: base de datos, conexión y revisión diaria.
- `ui/`: tema, gráficos y pantallas.

GitHub Actions corre las pruebas y deja el APK en «Compilar APK» con cada cambio.

## Falta

- Batallas, donadores y monedas por persona: solo se pueden registrar durante el live.
