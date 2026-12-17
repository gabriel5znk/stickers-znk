# Tech Context: Stickers ZNK

## Stack Tecnologico
- **Plataforma**: Android Nativo
- **Lenguaje**: Kotlin
- **UI Framework**: Jetpack Compose (Material 3)
- **Min SDK**: 26 (Android 8.0 Oreo)
- **Target SDK**: Ultima version estable de Android
- **Arquitectura**: MVVM con StateFlow y Coroutines

## Librerias y Dependencias Clave
- `androidx.compose.ui`, `androidx.compose.material3`, `androidx.compose.foundation`
- `androidx.activity:activity-compose` (manejo de ActivityResultContracts para seleccion de imagenes)
- `androidx.lifecycle:lifecycle-viewmodel-compose`, `androidx.lifecycle:lifecycle-runtime-compose`
- `androidx.core:core-ktx`
- `WhatsApp Sticker API` (esquema oficial de ContentProvider e Intents para exportacion)
- Inyeccion de dependencias: Hilt / Dagger (recomendado)

## Restricciones Tecnicas y de Entorno
- **Formato de Salida**: Archivos `.webp` empaquetados bajo la estructura de `contents.json` exigida por WhatsApp.
- **Limites de Tamano y Formatos**:
  - Resolucion fija: 512x512 pixeles con canal alfa transparente.
  - Peso por archivo estatico: Menos de 100 KB por sticker (margen de 98 KB).
  - Peso por archivo animado: Menos de 500 KB oficial (margen estricto de seguridad: < 485 KB).
  - Stickers con audio (opcional por sticker, WhatsApp Android >= 2.26.48.10): <= 256 KB, <= 10s (margen seguro 9.6s), mono, `.m4a` (AAC-LC con marca `ftyp` normalizada a `"M4A "` y sin `edts`/`elst`) o `.opus` (Ogg/Opus sin huecos de granule). Ver `WhatsApp_Pack_Requirements.md`.
  - Duracion de stickers animados: Maximo 9.6 segundos (`MAX_WHATSAPP_DURATION_MS = 9600L`).
  - Cadencia y fluidez de animacion: Entre 60 ms y 110 ms por fotograma (>= 9.1 FPS a 16.6 FPS; nunca degradar a 200-300 ms modo diapositivas). Maximo 70 fotogramas reales (`MAX_STICKER_FRAMES = 70`).
  - Tamano del paquete: Minimo 3 y maximo 30 stickers por paquete.
  - Icono de bandeja del paquete (Tray icon): 96x96 pixeles PNG con canal alfa, <50 KB.
  - Ver especificacion completa en `Animated_Sticker_Pipeline_Specification.md`.
- **Permisos requeridos**:
  - `INTERNET` para resolucion y descarga de medios desde URLs remotas.
  - `READ_MEDIA_IMAGES` y `READ_MEDIA_VIDEO` para Android 13+ (API 33+).
  - `READ_EXTERNAL_STORAGE` para versiones anteriores a Android 13.
  - No requiere permisos de almacenamiento para archivos internos de la app.

## Firma de Release y Entorno de Compilacion
- **Release Keystore**: Los binarios oficiales (`./gradlew assembleRelease`) se firman automaticamente mediante `signingConfigs.create("release")` en `app/build.gradle.kts`, leyendo credenciales desde `keystore.properties` (en la raiz del proyecto, excluido en `.gitignore`).
  - Ruta local esperada del keystore en la maquina de compilacion: `~/keystores/stickers-znk-release.jks` (alias `stickers-znk`, certificado `CN=gabriel5znk, OU=Stickers ZNK, O=Stickers ZNK`).
  - Si un colaborador compila sin `keystore.properties`, Gradle hace fallback automatico a `debug` para no romper compilaciones locales.
- **Convivencia Debug / Release (nota a futuro)**: Actualmente `debug` y `release` comparten `applicationId = "com.stickerforge.app"`, por lo que no pueden coexistir simultaneamente en el mismo dispositivo. A futuro, si se desea instalar ambas a la vez para pruebas en un telefono con la version oficial instalada, se puede anadir `applicationIdSuffix = ".debug"` en `buildTypes.debug` (ajustando `contentProviderAuthority` y nombre visible de debug).

## Restricciones de Implementacion (Do-Not-Touch)
- No utilizar Java.
- No utilizar layouts XML tradicionales para vistas principales.
- No utilizar librerias de terceros de edicion de imagen no auditadas.
- Respetar las reglas de no ejecutar comandos de Git directamente.
