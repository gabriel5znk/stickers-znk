# Historial de Releases — Stickers ZNK

Directorio central de control de versiones y notas de lanzamiento. Este directorio es la fuente de verdad para saber que version esta publicada en GitHub Releases y que cambios corresponden a la siguiente version en desarrollo.

## Estado Actual

- **Ultima release publicada**: `v1.4.1` (`versionCode: 6`)
- **Release en desarrollo (UNRELEASED)**: `v1.5.0` (`versionCode: 7`) — [v1.5.0.md](./v1.5.0.md)

## Registro de Versiones

| Version | versionCode | Estado | Archivo | Resumen |
|---|---|---|---|---|
| `v1.5.0` | `7` | `UNRELEASED` | [v1.5.0.md](./v1.5.0.md) | Rebrand a Stickers ZNK, ingles por defecto para terceros idiomas en app y GitHub Pages, datos estructurados para buscadores/IAs y analisis automatico de VirusTotal |
| `v1.4.1` | `6` | `RELEASED` | [v1.4.1.md](./v1.4.1.md) | Iconos adaptativos y web renovados con IconKitchen, logo de la app como tray icon predeterminado, flujo simplificado de velocidad, fotos de Twitter/X en packs estaticos, deteccion automatica de actualizaciones in-app y edicion de stickers estaticos tras reiniciar la app |
| `v1.4.0` | `5` | `RELEASED` | [v1.4.0.md](./v1.4.0.md) | Soporte bilingue ES/EN en app y web, pagina promocional en GitHub Pages, duracion maxima personalizada, velocidad 0.5x-3.0x con vista previa, recorte manual X/Y, eliminacion rapida de fondo, seleccion multiple, importacion desde Facebook, ordenamiento persistente y mejoras de estabilidad |
| `v1.3.0` | `4` | `RELEASED` | [v1.3.0.md](./v1.3.0.md) | Mover stickers, compartir desde Android, tray icon flexible, placeholders transparentes, recorte inteligente, paralelismo WebP y control de velocidad de video |
| `v1.2.0` | `3` | `RELEASED` | [v1.2.0.md](./v1.2.0.md) | Actualizaciones in-app (GitHub Releases), actualizacion de packs en WhatsApp (`image_data_version`), recorte animado no destructivo y descarga resiliente de YouTube |

## Reglas de Mantenimiento

- Solo puede existir un archivo en estado `UNRELEASED` a la vez.
- Todo archivo marcado como `RELEASED` es inmutable y no debe modificarse en tareas posteriores.
- La version y `versionCode` en `app/build.gradle.kts` deben ser siempre congruentes con la release activa.
- Ver el procedimiento completo en [.agents/skills/release-tracker/SKILL.md](../.agents/skills/release-tracker/SKILL.md).
