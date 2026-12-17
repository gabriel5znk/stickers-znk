# Stickers ZNK

[![Platform](https://img.shields.io/badge/Platform-Android%20Only-green.svg)](https://developer.android.com)
[![Kotlin](https://img.shields.io/badge/Language-Kotlin%201.9+-blue.svg)](https://kotlinlang.org)
[![Jetpack Compose](https://img.shields.io/badge/UI-Jetpack%20Compose%20M3-4285F4.svg)](https://developer.android.com/jetpack/compose)
[![Min SDK](https://img.shields.io/badge/Min%20SDK-26%20(Android%208.0)-brightgreen.svg)](https://developer.android.com/about/dashboards)
[![Target SDK](https://img.shields.io/badge/Target%20SDK-34%20(Android%2014)-blue.svg)](https://developer.android.com/about/versions/14)
[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](LICENSE)

**Sitio web oficial:** [https://gabriel5znk.github.io/stickers-znk/](https://gabriel5znk.github.io/stickers-znk/)

Aplicacion nativa para Android, gratuita, de codigo abierto y sin publicidad, disenada para crear, personalizar, respaldar y exportar paquetes de stickers estaticos, animados y con audio a WhatsApp cumpliendo estrictamente con las especificaciones tecnicas oficiales.

---

## Descripcion

Stickers ZNK transforma fotos, videos, GIFs de tu galeria o enlaces directos de redes sociales (YouTube, TikTok, Instagram, X/Twitter y Facebook) en stickers listos para WhatsApp. Todo el procesamiento se ejecuta de forma local en tu dispositivo Android, sin anuncios, sin tiendas comunitarias invasivas, sin bordes blancos forzados y sin firmas publicitarias en el nombre o autor de tus paquetes.

Incluye ademas soporte para **stickers con audio**, control de velocidad en vivo (`0.5x` a `3.0x`), recorte inteligente con borrado rapido de fondo, actualizaciones in-app desde GitHub Releases y un sistema completo de copias de seguridad portables en formato `.zip`.

---

## Descarga e Instalacion

Puedes descargar la ultima version desde la pagina oficial o directamente desde GitHub Releases:

- **Pagina web oficial:** [https://gabriel5znk.github.io/stickers-znk/](https://gabriel5znk.github.io/stickers-znk/)
- **GitHub Releases:** [Ultima version disponible](https://github.com/gabriel5znk/stickers-znk/releases/latest)

Pasos de instalacion (solo Android 8.0+):

1. Descarga el archivo `app-release.apk` (< 20 MB) desde el enlace oficial de GitHub Releases.
2. Abre el archivo descargado en tu dispositivo Android.
   - Si el sistema lo solicita, habilita el permiso de *Instalar aplicaciones de fuentes desconocidas* para tu navegador o explorador de archivos.
   - Si Google Play Protect muestra un aviso preventivo (*"App desconocida"*), selecciona **Mas detalles** y luego **Instalar de todas formas**.
3. Cada APK publicado en GitHub Releases incluye su hash **SHA-256** y un reporte automatico en **VirusTotal**. Las futuras actualizaciones se notifican directamente dentro de la aplicacion.

---

## Caracteristicas Principales

- **Stickers Estaticos, Animados y con Audio**:
  - Stickers estaticos a partir de JPG, PNG y WebP (512x512 px, < 100 KB) con bordes transparentes limpios (sin contornos blancos forzados).
  - Stickers animados a partir de videos (MP4, WebM) y GIFs, codificados con aceleracion por hardware (`MediaCodec`) en formato Animated WebP puro (hasta 9.6s, < 500 KB, loop infinito).
  - **Stickers con audio para WhatsApp**: adjunta sonido a stickers estaticos o animados, o extrae el audio original al importar videos y enlaces de redes sociales (`.m4a` AAC-LC mono <= 9.6s, <= 256 KB, sin FFmpeg; compatible con WhatsApp Android >= 2.26.48.10).
- **Importacion Directa desde Enlaces y Menu Compartir**:
  - Pega o comparte enlaces de **YouTube, TikTok, Instagram, X (Twitter) y Facebook** directamente hacia Stickers ZNK para convertir fotos, GIFs o videos en stickers sin grabar pantalla ni usar descargadores externos.
  - Integracion nativa con la hoja de compartir de Android (`ACTION_SEND` y `ACTION_SEND_MULTIPLE`).
- **Edicion, Recorte y Velocidad**:
  - Recorte inteligente por deteccion de margenes transparentes (ajustar al ancho, al alto o completo), zoom, rotacion y recorte independiente en ejes X e Y.
  - Eliminacion rapida opcional de fondos de color plano (*flood-fill*) con control de tolerancia y vista previa de transparencia.
  - Control de velocidad de `0.5x` a `3.0x` con previsualizacion animada en tiempo real y duracion maxima configurable por paquete.
- **Gestion Completa de Paquetes**:
  - Personalizacion libre del nombre del paquete, autor (sin firmas forzadas de la app) e icono de bandeja (*tray icon* de 96x96 px desde cualquier sticker del pack o foto de galeria).
  - Exportacion inmediata incluso con 1 o 2 stickers reales mediante rellenos transparentes temporales automaticos.
  - Mover stickers entre paquetes, seleccion multiple, buscador, filtros y ordenamiento persistente.
  - Actualizacion directa de paquetes ya instalados en WhatsApp (`image_data_version` incremental) sin tener que borrarlos manualmente.
  - Soporte bilingue (ingles por defecto y espanol).
- **Respaldos Portables (.zip)**:
  - Exportacion e importacion de paquetes completos (WebP, audio, iconos de bandeja y `manifest.json`) para cambiar de telefono sin perder tus colecciones.
  - Proteccion contra ataques *Zip Slip* y resolucion automatica de colisiones de identificadores.
  - Especificacion tecnica en [Sticker_Pack_Backup_Specification.md](Sticker_Pack_Backup_Specification.md).

---

## Especificaciones Tecnicas de WhatsApp

| Parametro | Requerimiento Oficial | Manejo en Stickers ZNK |
|---|---|---|
| Resolucion del sticker | 512 x 512 px | Redimensionado exacto con aspect ratio preservado y fondo transparente |
| Peso maximo (Estatico) | Menor a 100 KB | Compresion adaptativa WebP (< 98 KB) |
| Peso maximo (Animado) | Menor a 500 KB | Codificador WebP animado paralelo con compresion adaptativa (< 485 KB) |
| Duracion (Animado) | Maximo 10s | Muestreo adaptativo por hardware hasta 9.6s |
| Audio por sticker (opcional) | <= 10s, <= 256 KB, mono | Procesador nativo `.m4a` (AAC-LC) sincronizado con la duracion real `ANMF` |
| Icono de bandeja (Tray icon) | 96 x 96 px (< 50 KB) | Generacion PNG de 96x96 px con canal alfa |
| Tamano del paquete | 3 a 30 stickers | Validacion en interfaz + rellenos transparentes temporales para 1 o 2 stickers |
| Homogeneidad | Solo estaticos o solo animados | Separacion estricta por tipo de paquete |
| Formato de manifiesto | `contents.json` estricto | Generador de manifiesto validado + `StickerContentProvider` oficial |

---

## Arquitectura del Proyecto

El proyecto sigue una arquitectura limpia basada en **MVVM (Model-View-ViewModel)** y flujo unidireccional de datos (UDF).

```text
app/src/main/java/com/stickerforge/app/
├── data/               # Repositorios, preferencias y persistencia local JSON
├── domain/             # Procesamiento multimedia (WebP, audio, enlaces sociales, respaldos, actualizaciones)
│   ├── AnimatedWebpEncoder.kt
│   ├── AppUpdateManager.kt
│   ├── ContentsJsonGenerator.kt
│   ├── StickerAudioProcessor.kt
│   ├── StickerPackBackupManager.kt
│   ├── StickerProcessor.kt
│   ├── UniversalMediaResolver.kt
│   └── WhatsAppExporter.kt
├── model/              # Modelos de datos del dominio
├── provider/           # ContentProvider oficial de WhatsApp Stickers
├── ui/                 # Capa de presentacion en Jetpack Compose (Material 3)
│   ├── components/     # Dialogos, selectores y controles reutilizables
│   ├── screens/        # PackListScreen, PackDetailScreen, CropScreen, PackPreviewScreen, etc.
│   ├── theme/          # Sistema de diseno Material 3
│   └── viewmodel/      # Gestion de estado reactivo y acciones de UI
└── util/               # Utilidades de bajo nivel, idioma y diagnostico
```

### Tecnologias Utilizadas

- **Lenguaje**: Kotlin 1.9+
- **UI Toolkit**: Jetpack Compose con Material 3
- **Concurrencia**: Coroutines y StateFlow (`collectAsStateWithLifecycle`)
- **Procesamiento Multimedia**: APIs nativas de Android (`Bitmap`, `ImageDecoder`, `MediaCodec`, `MediaExtractor`, `MediaMuxer`) sin dependencias pesadas como FFmpeg
- **Carga de Medios**: Coil Compose con soporte para Animated WebP y GIF
- **Testing**: JUnit 4, Mockito (105 pruebas unitarias automatizadas)

---

## Compilacion Local

### Requisitos Previos

- **JDK**: Version 17
- **Android SDK**: Minimo API 26 (Android 8.0 Oreo), Target API 34 (Android 14)
- **Gradle**: Wrapper incluido en el proyecto (Gradle 8.2+)

### Instrucciones

1. Clonar el repositorio:
   ```bash
   git clone git@github.com:gabriel5znk/stickers-znk.git
   cd stickers-znk
   ```

2. Ejecutar pruebas unitarias:
   ```bash
   ./gradlew testDebugUnitTest
   ```

3. Compilar APK Release:
   ```bash
   ./gradlew assembleRelease
   ```
   El APK generado se ubicara en: `app/build/outputs/apk/release/app-release.apk`.

---

## Descargo de Responsabilidad (Disclaimer)

- **No afiliacion**: Stickers ZNK es un proyecto independiente de codigo abierto, disponible unicamente para Android, y no esta afiliado, asociado, autorizado, respaldado ni conectado oficialmente de ninguna manera con WhatsApp LLC, Meta Platforms, Inc., ni con ninguna de las plataformas mencionadas (YouTube, TikTok, Instagram, X/Twitter o Facebook). Todos los nombres, marcas y logotipos pertenecen a sus respectivos propietarios.
- **Responsabilidad del usuario y derechos de autor**: Stickers ZNK es una herramienta tecnica de creacion y edicion de proposito general pensada para contenido propio del usuario o material sobre el cual cuente con autorizacion de uso. El usuario es el unico responsable de verificar que posee los derechos o permisos necesarios y de cumplir con las leyes de propiedad intelectual, derechos de autor y terminos aplicables al importar, procesar o compartir cualquier contenido.

---

## Licencia

Este proyecto se distribuye bajo la licencia **MIT**. Para mas detalles, consulta el archivo [LICENSE](LICENSE).
