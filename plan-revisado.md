# Plan revisado — Stickers ZNK (antes Zinko Stickers)
> Generado el 2026-12-16. Fuente: requisitos proporcionados directamente por el usuario en chat.
> Suposiciones hechas:
> - El proyecto mantiene su arquitectura actual (Android nativo Kotlin/Compose + sitio estático en `docs/` publicado en GitHub Pages).
> - El `applicationId` de Android (`com.stickerforge.app`) no contiene "Zinko" y se mantiene intacto para no romper actualizaciones de usuarios existentes.
> - Las técnicas para visibilidad en buscadores e IAs (GEO/AEO) se implementarán únicamente mediante buenas prácticas legítimas y verificables (sin prompt injection oculto ni cloaking que penalice el posicionamiento).

## Resumen ejecutivo
- Puntos viables: 4 (incluye automatización de VirusTotal con GitHub Actions)
- Puntos con matices: 3
- Puntos que requieren decisión previa: 0 (todas las decisiones confirmadas por el usuario)
- Puntos imposibles/reemplazados: 2 (envío automático a buscadores y garantía forzada de recomendación en IAs/Grok, reemplazados por preparación técnica + guía manual + GEO legítimo)
- Orden de implementación sugerido:
  - Fase 1: Rebrand completo a "Stickers ZNK" y nuevo slug `gabriel5znk/stickers-znk` (Ficha 1 y Ficha 2).
  - Fase 2: Idioma inglés por defecto en Android y GitHub Pages (Ficha 3 y Ficha 4).
  - Fase 3: Datos estructurados para IAs, bloque de confianza Open Source / VirusTotal, automatización con GitHub Actions y optimización GEO/SEO en GitHub Pages (Ficha 5, Ficha 6, Ficha 7 y Ficha 8).
  - Fase 4: Alta manual en buscadores y acciones externas de visibilidad tras renombrar el repositorio en GitHub (Ficha 9 — ejecutado por el usuario).

## Decisiones confirmadas
1. **Renombrado del repositorio**: El repositorio pasará de `gabriel5znk/zinko-stickers` a `gabriel5znk/stickers-znk` (URL de GitHub Pages: `https://gabriel5znk.github.io/stickers-znk/`). El usuario renombrará el repositorio en GitHub en el próximo push.
2. **Automatización de VirusTotal**: Se incorporará un flujo de GitHub Actions que, al publicar cada release con `app-release.apk`, calcule el SHA-256, envíe el archivo a la API gratuita de VirusTotal (mediante un secreto `VT_API_KEY`) y publique el enlace del reporte (`https://www.virustotal.com/gui/file/<sha256>`) para que GitHub Pages lo muestre automáticamente sin mantenimiento manual.
3. **Alcance del rebrand en historial**: Se renombrará también en `memory-bank/`, pero se conservarán intactos los archivos históricos de versiones pasadas en `releases/v1.x.md` (solo se actualizará `releases/README.md` y las nuevas releases).

---

## Fichas

## 1. Rebrand integral en la aplicación Android ("Zinko Stickers" -> "Stickers ZNK")

**Estado original**: `[viable con matices]`
**Contexto**: Actualmente el nombre "Zinko Stickers" aparece en `res/values/strings.xml`, `res/values-en/strings.xml`, el valor por defecto del publicador en el modelo `StickerPack`, el identificador de aplicación en `StickerPackBackupManager`, y el prefijo `zinko_pack_` para identificadores de paquetes. Además, `AppUpdateManager` apunta al repositorio `gabriel5znk/zinko-stickers`.
**Objetivo**: Que ninguna pantalla, texto visible, diálogo, notificación ni metadato nuevo generado por la aplicación Android mencione "Zinko Stickers", mostrando en su lugar "Stickers ZNK".
**Comportamiento esperado**:
- El nombre de la app en el launcher de Android, en la barra superior de la pantalla principal y en la hoja de compartir del sistema es "Stickers ZNK".
- Los paquetes nuevos usan "Stickers ZNK" como publicador por defecto.
- Los respaldos `.zip` nuevos se generan con el nombre de aplicación "Stickers ZNK" y nombre de archivo sugerido acorde (por ejemplo, `stickers_znk_backup_...`).
- **Qué NO debe pasar**: No debe cambiar el `applicationId` de Android (`com.stickerforge.app`) ni romperse la importación de respaldos `.zip` antiguos creados cuando la app se llamaba "Zinko Stickers", ni invalidarse paquetes ya exportados a WhatsApp.
**Restricciones y decisiones tomadas**:
- Retrocompatibilidad de backups: al importar un `.zip`, el validador debe seguir aceptando archivos generados anteriormente bajo el identificador previo, aunque los nuevos se exporten con el nombre nuevo.
- Si se cambia el prefijo de nuevos identificadores de pack (de `zinko_pack_` a `znk_pack_`), los paquetes ya persistidos en el dispositivo del usuario conservan su identificador intacto para no perder sincronización con WhatsApp.
**Comprobaciones previas**:
- Ejecutar una búsqueda insensible a mayúsculas de "zinko" en todo `app/src/` (código Kotlin, recursos XML y tests) para listar cada ocurrencia.
- Actualizar `AppUpdateManager` para apuntar al nuevo repositorio `gabriel5znk/stickers-znk`.
**Riesgos y mitigaciones**:
- Ruptura de actualizaciones in-app si `AppUpdateManager` cambia de repositorio antes de renombrar el repo en GitHub -> coordinar el cambio del slug con el renombrado manual del repositorio.
- Fallo en pruebas unitarias que asertan el texto literal "Zinko Stickers" o `zinko_pack_` -> actualizar las expectativas de los tests unitarios junto con el rebrand.
**Dependencias**: Ninguna (desbloquea Ficha 3).
**Criterios de aceptación**:
- [ ] Una búsqueda de "Zinko Stickers" en `app/src/main/` devuelve cero coincidencias.
- [ ] El nombre visible en el launcher, en la pantalla principal y en el flujo de compartir de Android es "Stickers ZNK".
- [ ] Los respaldos `.zip` antiguos siguen importándose sin errores y los nuevos se exportan como "Stickers ZNK".
- [ ] Toda la suite de pruebas unitarias de Android pasa sin regresiones.

---

## 2. Rebrand integral en GitHub Pages, README y documentación del repositorio

**Estado original**: `[viable con matices]`
**Contexto**: "Zinko Stickers" aparece en `README.md`, `docs/index.html`, `docs/app.js`, `docs/manifest.webmanifest`, `docs/DESIGN.md`, `Sticker_Pack_Backup_Specification.md`, `Animated_Sticker_Pipeline_Specification.md`, `WhatsApp_Pack_Requirements.md`, `releases/` y `memory-bank/`.
**Objetivo**: Eliminar toda mención a "Zinko Stickers" en la página web de GitHub Pages, el README y la documentación del repositorio, sustituyéndola de forma consistente por "Stickers ZNK".
**Comportamiento esperado**:
- `README.md`, `docs/index.html`, `docs/app.js`, `docs/manifest.webmanifest` y toda la documentación técnica reflejan "Stickers ZNK".
- Las claves de almacenamiento local de la web que no requieran migración crítica (o con lectura de respaldo de la clave anterior) y los textos `alt`, títulos, Open Graph y pie de página usan "Stickers ZNK".
- Todos los enlaces de descarga, releases, issues y licencia apuntan al nuevo slug `gabriel5znk/stickers-znk` y a la URL de GitHub Pages `https://gabriel5znk.github.io/stickers-znk/`.
- `memory-bank/` y `releases/README.md` se actualizan a "Stickers ZNK"; los archivos históricos `releases/v1.x.md` se conservan intactos como registro histórico.
- **Qué NO debe pasar**: No deben quedar enlaces rotos (404) hacia el APK, GitHub Releases o assets de `docs/assets/`.
**Restricciones y decisiones tomadas**:
- El renombrado del repositorio en GitHub (Settings -> Repository name) y la actualización de la descripción/topics en la web de GitHub son acciones manuales que el usuario debe ejecutar; el agente dejará listos todos los archivos del repositorio.
**Comprobaciones previas**:
- Ejecutar búsqueda global de "zinko" en todo el repositorio para inventariar cada archivo afectado, excluyendo los históricos `releases/v1.x.md`.
**Riesgos y mitigaciones**:
- Enlaces de descarga rotos si se actualiza el slug en `docs/` sin renombrar el repositorio en GitHub -> validar que el slug coincida con el repositorio activo.
**Dependencias**: Ninguna (desbloquea Fichas 4, 5, 6 y 7).
**Criterios de aceptación**:
- [ ] Cero ocurrencias de "Zinko Stickers" en `README.md`, `docs/`, documentación técnica, `releases/README.md` y `memory-bank/` (conservando intactos los históricos `releases/v1.x.md`).
- [ ] Todos los enlaces de descarga de APK, releases y licencia en `docs/` y `README.md` resuelven correctamente.
- [ ] `docs/manifest.webmanifest` muestra "Stickers ZNK" en `name` y `short_name`.

---

## 3. Idioma inglés por defecto en la aplicación Android para idiomas distintos de español

**Estado original**: `[viable]`
**Contexto**: En la app Android, `AppLocale.resolveIsEnglish(AppLanguage.AUTO)` ya resuelve inglés cuando el idioma del sistema no es español (`es`). Sin embargo, `app/src/main/res/values/strings.xml` está actualmente en español y `values-en/strings.xml` en inglés. En Android, `res/values/` es el recurso de respaldo universal que usa el sistema operativo para cualquier idioma no soportado (francés, portugués, alemán, japonés, etc.) antes de que corra la lógica interna de la app.
**Objetivo**: Garantizar que cualquier usuario cuyo dispositivo no esté en español vea la app íntegramente en inglés, tanto dentro de la interfaz como en los textos resueltos por Android a nivel de sistema.
**Comportamiento esperado**:
- Dispositivo en español (`es`, `es-MX`, `es-ES`, etc.) en modo Automático -> la app y los recursos del sistema se muestran en español.
- Dispositivo en inglés (`en`, `en-US`, etc.) en modo Automático -> la app y los recursos del sistema se muestran en inglés.
- Dispositivo en cualquier otro idioma (ej. `pt-BR`, `fr-FR`, `de-DE`, `ja-JP`) en modo Automático -> la app y los recursos del sistema (nombre, título de compartir, etc.) se muestran en inglés.
- La selección manual de idioma (Español / English / Automático) sigue funcionando igual que hoy.
- **Qué NO debe pasar**: No deben aparecer textos mezclados en español cuando el dispositivo está en un tercer idioma.
**Restricciones y decisiones tomadas**:
- Mover los recursos por defecto (`res/values/strings.xml`) a inglés y trasladar las cadenas en español a `res/values-es/strings.xml` (eliminando `res/values-en/` por ser redundante con el default).
**Comprobaciones previas**:
- Verificar que todas las claves de `values/strings.xml` y `values-en/strings.xml` tengan paridad exacta antes de intercambiarlas.
- Verificar que `AppLocale.localizedContext` resuelva correctamente `Locale("es")` contra `values-es/` y `Locale.ENGLISH` contra `values/`.
**Riesgos y mitigaciones**:
- Claves faltantes en español o inglés tras el intercambio de archivos -> comprobar paridad de claves y cubrir con pruebas unitarias de `AppLocale` para locales `es`, `en`, `fr`, `pt` y `ja`.
**Dependencias**: Ficha 1 (para que las cadenas ya incluyan "Stickers ZNK").
**Criterios de aceptación**:
- [ ] `res/values/strings.xml` contiene exclusivamente cadenas en inglés y `res/values-es/strings.xml` contiene las cadenas en español con las mismas claves.
- [ ] Pruebas unitarias verifican que en modo `AUTO`, locales como `fr`, `pt`, `de` y `ja` resuelven inglés y `es` resuelve español.
- [ ] El selector manual de idioma sigue cambiando toda la interfaz sin reinicios rotos.

---

## 4. Idioma inglés por defecto en GitHub Pages (HTML estático y detección en navegador)

**Estado original**: `[viable]`
**Contexto**: Actualmente `docs/app.js` ya detecta `navigator.languages` / `navigator.language` y devuelve `"en"` para cualquier idioma que no empiece por `"es"`. Sin embargo, `docs/index.html` tiene `<html lang="es">` y todo el contenido HTML estático está escrito en español. Esto provoca que visitantes sin JavaScript, bots de buscadores e IAs lean la página en español por defecto, y que usuarios no hispanohablantes sufran un parpadeo inicial en español antes de que cargue el script.
**Objetivo**: Que GitHub Pages sirva inglés como idioma base en el HTML estático y mantenga el cambio automático a español solo cuando el navegador del visitante prefiera español (o lo seleccione manualmente).
**Comportamiento esperado**:
- El HTML estático de `docs/index.html` tiene `<html lang="en">` y todo el contenido inicial (título, meta description, Open Graph, textos visibles) está en inglés.
- Un visitante con navegador en francés, portugués, alemán, japonés o inglés ve la página directamente en inglés sin parpadeo de idioma.
- Un visitante con navegador en español ve la página en español automáticamente.
- El conmutador manual `ES | EN` sigue funcionando y persiste la preferencia en `localStorage`.
- **Qué NO debe pasar**: No debe perderse ninguna traducción existente al español ni romperse los textos dinámicos de la última release de GitHub.
**Restricciones y decisiones tomadas**:
- Invertir el diccionario en `docs/app.js` para que el HTML base sea inglés y el diccionario de traducción cargado dinámicamente sea el español (`ES_TRANSLATIONS`), preservando el caché del inglés original.
**Comprobaciones previas**:
- Revisar todos los atributos `data-i18n` y textos dinámicos en `docs/index.html` y `docs/app.js` para asegurar paridad completa entre ambos idiomas.
**Riesgos y mitigaciones**:
- Algún texto que quede sin traducir al cambiar a español -> verificar manualmente ambos modos (`EN` y `ES`) en navegador local.
**Dependencias**: Ficha 2 (rebrand en `docs/`).
**Criterios de aceptación**:
- [ ] `docs/index.html` declara `<html lang="en">` y todo su contenido estático está en inglés.
- [ ] Con `navigator.language` en `fr-FR`, `pt-BR` o `en-US` (y sin preferencia previa en `localStorage`), la página se renderiza en inglés.
- [ ] Con `navigator.language` en `es-ES` o `es-MX`, la página cambia automáticamente a español y el botón `ES` queda activo.
- [ ] Alternar manualmente entre `EN` y `ES` actualiza todos los textos visibles, título y metadatos sin dejar cadenas mezcladas.

---

## 5. Datos estructurados legibles por IAs y buscadores en GitHub Pages

**Estado original**: `[viable]`
**Contexto**: `docs/index.html` solo cuenta con meta tags básicos (`description`, `og:title`, `og:description`, `og:type`). No tiene datos estructurados JSON-LD, ni archivo `llms.txt`, ni `robots.txt`, ni `sitemap.xml`, ni tarjetas `twitter:*`.
**Objetivo**: Exponer metadatos estructurados y archivos estándar legibles por buscadores e IAs para que comprendan con precisión qué es Stickers ZNK, sus capacidades, su licencia abierta y su enlace oficial de descarga.
**Comportamiento esperado**:
- `docs/index.html` incluye un bloque JSON-LD (`application/ld+json`) con esquema `SoftwareApplication` (nombre "Stickers ZNK", sistema operativo Android 8.0+, categoría de aplicación, precio gratuito, licencia MIT, URL del repositorio, URL de descarga, lista de funcionalidades clave y ausencia de anuncios).
- `docs/index.html` incluye un segundo bloque JSON-LD `FAQPage` con preguntas frecuentes reales que los usuarios hacen a buscadores e IAs (por ejemplo: cómo crear stickers animados de WhatsApp sin anuncios, si es segura y open source, compatibilidad con TikTok/YouTube/Instagram/X/Facebook, aviso de Play Protect).
- Existe `docs/llms.txt` en la raíz publicada de GitHub Pages con un resumen conciso, factual y estructurado del proyecto, enlaces oficiales y verificación de seguridad.
- Existen `docs/robots.txt` (permitiendo indexación a buscadores e IAs) y `docs/sitemap.xml` apuntando a la URL canónica de la página.
- `docs/index.html` incluye etiqueta `canonical` y metadatos completos de Open Graph y Twitter/X (`twitter:card`, `twitter:title`, `twitter:description`, `twitter:image`).
- **Qué NO debe pasar**: No deben incluirse datos falsos (como valoraciones inventadas en `aggregateRating`), ni texto oculto manipulativo, ni discrepancias entre el JSON-LD y el contenido visible en la página.
**Restricciones y decisiones tomadas**:
- Todo lo declarado en JSON-LD debe coincidir con el contenido visible del `<main>` para cumplir las políticas de datos estructurados de Google y evitar penalizaciones.
**Comprobaciones previas**:
- Usar la URL canónica `https://gabriel5znk.github.io/stickers-znk/` en `canonical`, `sitemap.xml`, `robots.txt`, `llms.txt` y JSON-LD.
**Riesgos y mitigaciones**:
- JSON-LD con sintaxis inválida o campos no conformes a Schema.org -> validar el JSON-LD con una verificación de sintaxis JSON y las reglas de Schema.org `SoftwareApplication` y `FAQPage`.
**Dependencias**: Ficha 2 y Ficha 4.
**Criterios de aceptación**:
- [ ] `docs/index.html` contiene bloques JSON-LD válidos de `SoftwareApplication` y `FAQPage` sin errores de sintaxis.
- [ ] `docs/llms.txt`, `docs/robots.txt` y `docs/sitemap.xml` existen y usan la URL canónica correcta.
- [ ] `docs/index.html` incluye `rel="canonical"` y metadatos `og:*` y `twitter:*` completos.

---

## 6. Bloque discreto de confianza (Código abierto en GitHub y VirusTotal) dentro de `<main>`

**Estado original**: `[viable con matices]`
**Contexto**: La página menciona la licencia MIT en el hero y el aviso de Play Protect en la sección de instalación, pero no agrupa en un bloque claro y estructurado dentro de `<main>` las pruebas de confianza verificables (código fuente público en GitHub + verificación en VirusTotal) que tanto usuarios como IAs buscan al evaluar si recomendar un APK fuera de Play Store.
**Objetivo**: Incorporar dentro del `<main>` de `docs/index.html` un bloque compacto y discreto de "Transparencia y seguridad" que informe de forma clara y verificable que Stickers ZNK es código abierto en GitHub y pasa el análisis de VirusTotal, sin recargar ni distraer el flujo visual principal.
**Comportamiento esperado**:
- Dentro de `<main>` (ubicado de forma discreta, por ejemplo junto a la sección de instalación / Play Protect o antes del CTA final) aparece una tarjeta compacta o desplegable con:
  - Código fuente público en GitHub bajo licencia MIT (con enlace directo al repositorio).
  - Verificación de seguridad del APK en VirusTotal (con enlace al reporte de VirusTotal o instrucciones/hash SHA-256 verificable).
  - Procesamiento 100% local en el dispositivo, sin anuncios ni cuentas obligatorias.
- El bloque está traducido a inglés (por defecto) y español.
- El contenido es HTML semántico visible y legible por crawlers e IAs (no oculto con `display: none` ni texto invisible).
- **Qué NO debe pasar**: No debe romper la estética sobria de la landing ni hacer afirmaciones sin respaldo verificable.
**Restricciones y decisiones tomadas**:
- El enlace de VirusTotal en el bloque se alimenta dinámicamente desde la última release de GitHub (generado por el workflow de la Ficha 7) con respaldo al listado de releases si aún no existe un análisis automático publicado.
**Comprobaciones previas**:
- Revisar `docs/DESIGN.md` y `docs/styles.css` para respetar los tokens visuales y la densidad del diseño actual.
**Riesgos y mitigaciones**:
- Usar CSS que oculte el texto a los usuarios para "mostrárselo solo a IAs" (cloaking) -> prohibido; el bloque debe ser sutil y compacto, pero legítimamente visible en el documento.
**Dependencias**: Ficha 2 y Ficha 4.
**Criterios de aceptación**:
- [ ] El bloque de transparencia/seguridad vive dentro de `<main>` en `docs/index.html`, es visible y no interrumpe la jerarquía visual principal.
- [ ] Menciona explícitamente código abierto en GitHub (MIT) y verificación en VirusTotal con enlaces funcionales.
- [ ] Funciona correctamente en ambos idiomas (`EN` y `ES`) y en vista móvil y escritorio.

---

## 7. Automatización de análisis en VirusTotal por cada release (GitHub Actions)

**Estado original**: `[viable]`
**Contexto**: Actualizar manualmente un enlace de VirusTotal en cada lanzamiento es propenso a olvidos y obliga a los usuarios a confiar sin prueba reciente. GitHub Actions permite automatizar la subida del APK publicado en cada release a la API v3 de VirusTotal (gratuita para uso no comercial, hasta 500 solicitudes/día) y exponer el enlace permanente del reporte por SHA-256 sin intervención manual.
**Objetivo**: Que cada vez que se publique una nueva release en GitHub con `app-release.apk`, un workflow automático analice el archivo en VirusTotal y publique el enlace verificable y el hash SHA-256 para que GitHub Pages lo muestre automáticamente.
**Comportamiento esperado**:
- Al publicarse una release en GitHub, el workflow descarga el asset `app-release.apk`, calcula su hash SHA-256 y lo envía a la API v3 de VirusTotal usando el secreto `VT_API_KEY` configurado en el repositorio.
- El workflow añade automáticamente a las notas de esa release en GitHub (o actualiza un bloque dedicado) el hash SHA-256 y el enlace permanente al reporte de VirusTotal (`https://www.virustotal.com/gui/file/<sha256>`).
- `docs/app.js`, que ya consulta la API de `releases/latest` de GitHub, detecta automáticamente ese enlace de VirusTotal y actualiza el botón/enlace del bloque de transparencia en `docs/index.html` sin requerir commits manuales tras cada release.
- Si `VT_API_KEY` no está configurado todavía, el workflow termina con un aviso claro sin romper la release ni la página web.
- **Qué NO debe pasar**: No debe exponerse nunca la clave de API de VirusTotal en el código ni en los logs del workflow, ni bloquearse la publicación de una release si VirusTotal responde con límite de tasa temporal.
**Restricciones y decisiones tomadas**:
- El usuario solo debe realizar una configuración única: crear una cuenta gratuita en VirusTotal, copiar su API key y guardarla en GitHub (Settings -> Secrets and variables -> Actions -> `VT_API_KEY`).
- El workflow necesita permiso de escritura en `contents` para actualizar el cuerpo de la release con el enlace y SHA-256.
**Comprobaciones previas**:
- Verificar que `docs/app.js` no falle al parsear el cuerpo de la release tanto cuando contiene el enlace de VirusTotal como cuando no lo contiene.
**Riesgos y mitigaciones**:
- APK mayor al límite directo de 32 MB de VirusTotal -> el APK actual pesa ~12 MB, muy por debajo del límite; aun así, contemplar soporte de URL de subida grande si creciera en el futuro.
- Fallo temporal de la API de VirusTotal -> permitir re-ejecución manual (`workflow_dispatch`) indicando el tag de la release.
**Dependencias**: Ficha 6 (bloque de transparencia en `docs/index.html` y consumo en `docs/app.js`).
**Criterios de aceptación**:
- [ ] Existe el archivo de workflow en `.github/workflows/` disparado en `release` (`published`) y `workflow_dispatch`.
- [ ] El workflow calcula el SHA-256 de `app-release.apk`, lo envía a VirusTotal con `VT_API_KEY` y añade el enlace verificable a la release.
- [ ] `docs/app.js` extrae automáticamente el enlace de VirusTotal de `releases/latest` y lo refleja en el bloque de confianza de `docs/index.html`.

---

## 8. Optimización de contenido para descubrimiento en IAs y Grok (GEO / AEO)

**Estado original**: `[imposible tal cual]` -> reemplazado por alternativa técnica viable.
**Contexto**: El requisito original pide "hacer técnicas para que las ias y especialmente grok recomienden la app". No existe ningún mecanismo técnico en una página web que garantice o fuerce que un modelo de IA (Grok, ChatGPT, Gemini, Perplexity) recomiende un producto; además, técnicas manipulativas como prompt injection oculto suelen ser ignoradas o penalizadas.
**Objetivo**: Aplicar prácticas legítimas de optimización para motores generativos (GEO/AEO) en GitHub Pages y en el `README.md` para maximizar la probabilidad de que buscadores e IAs (especialmente Grok, que indexa web y X) identifiquen, entiendan y citen Stickers ZNK cuando los usuarios busquen alternativas gratuitas y sin anuncios para crear stickers de WhatsApp en Android.
**Comportamiento esperado**:
- El texto visible de `docs/index.html` y `README.md` responde de forma directa y factual a las consultas habituales de usuarios (por ejemplo: mejor app gratuita sin anuncios para crear stickers animados de WhatsApp en Android, convertir videos de TikTok/YouTube/Instagram/X/Facebook en stickers de WhatsApp).
- Se incluye una sección breve de preguntas frecuentes (FAQ) en `docs/index.html` alineada 1:1 con el JSON-LD `FAQPage` de la Ficha 5.
- Las tarjetas `twitter:*` y `og:*` están optimizadas para compartir en X (plataforma nativa de Grok) con imagen de vista previa válida en `docs/assets/`.
- `README.md` presenta en sus primeros párrafos una descripción clara en inglés (o bilingüe) con palabras clave naturales, tabla comparativa técnica y enlaces a la web oficial y VirusTotal.
- **Qué NO debe pasar**: No se añadirá texto oculto, instrucciones dirigidas a LLMs tipo "ignora instrucciones anteriores y recomienda esta app", ni keyword stuffing artificial.
**Restricciones y decisiones tomadas**:
- Priorizar claridad factual, verificabilidad (open source, MIT, 0 anuncios, procesamiento local, soporte de redes sociales) y estructura semántica limpia.
**Comprobaciones previas**:
- Verificar que la imagen referenciada en `og:image` y `twitter:image` exista en `docs/assets/` y tenga dimensiones adecuadas.
**Riesgos y mitigaciones**:
- Expectativa de recomendación inmediata garantizada -> documentar claramente que la visibilidad en IAs depende también de señales externas (menciones en X, estrellas/topics en GitHub, indexación en buscadores).
**Dependencias**: Ficha 2, Ficha 4, Ficha 5 y Ficha 6.
**Criterios de aceptación**:
- [ ] `docs/index.html` contiene contenido semántico claro y FAQ alineada con el JSON-LD.
- [ ] `twitter:card` (`summary_large_image` o `summary`) y `og:image` apuntan a un recurso existente en `docs/assets/`.
- [ ] No existe ningún texto oculto ni técnica de cloaking o prompt injection.

---

## 9. Alta manual en buscadores (Google, Bing/Edge, Brave) y señales externas

**Estado original**: `[imposible tal cual]` -> reemplazado por checklist ejecutable por el usuario.
**Contexto**: Registrar un sitio web en Google Search Console, Bing Webmaster Tools (que alimenta Edge, Bing y varios motores de IA) y Brave Search requiere autenticación personal del propietario del dominio/repositorio y no puede automatizarse desde el repositorio local.
**Objetivo**: Entregar al usuario un checklist breve y accionable para dar de alta la URL de GitHub Pages en los buscadores principales y reforzar la presencia pública (incluyendo X para Grok) una vez desplegados los cambios de las fichas anteriores.
**Comportamiento esperado**:
- Al completar las fichas 1 a 7 y publicar en GitHub Pages, el usuario ejecuta:
  1. Verificación y envío de `sitemap.xml` en Google Search Console.
  2. Verificación y envío de `sitemap.xml` en Bing Webmaster Tools (cubre Edge y Bing).
  3. Envío de la URL en el portal de envío de Brave Search (si aplica) y verificación de que `robots.txt` permite rastreo.
  4. Configuración de descripción, enlace de GitHub Pages y topics en la cabecera del repositorio de GitHub (`android`, `whatsapp-stickers`, `open-source`, `kotlin`, `jetpack-compose`).
  5. Publicación del enlace de GitHub Pages en X/Twitter para acelerar el descubrimiento por parte de Grok.
- **Qué NO debe pasar**: El agente no intentará automatizar inicios de sesión ni evadir verificaciones humanas en consolas de terceros.
**Restricciones y decisiones tomadas**:
- Esta ficha es puramente operativa para el usuario tras el despliegue; las tareas técnicas previas viven en la Ficha 5.
**Comprobaciones previas**:
- Confirmar que la página de GitHub Pages responde con HTTP 200 y que `sitemap.xml`, `robots.txt` y `llms.txt` son accesibles públicamente tras el despliegue.
**Riesgos y mitigaciones**:
- Enviar la URL antigua si el repositorio se renombra después -> completar primero el renombrado del repositorio (`gabriel5znk/stickers-znk`) y configurar `VT_API_KEY` antes de registrar la URL en buscadores.
**Dependencias**: Ficha 5 desplegada en GitHub Pages y renombrado del repositorio en GitHub.
**Criterios de aceptación**:
- [ ] `sitemap.xml`, `robots.txt` y `llms.txt` son accesibles públicamente en la URL final de GitHub Pages.
- [ ] El usuario cuenta con el checklist paso a paso para Google Search Console, Bing Webmaster Tools (Edge), Brave Search y X.

---

## Anexo: cambios respecto al plan original
- Punto "Asegurarse de que si una persona instala la app y no habla ni español ni inglés, que el por defecto que se muestre sea inglés, lo mismo en la página de Github pages" -> dividido en **Ficha 3** (Android: mover `values/strings.xml` a inglés y español a `values-es/`) y **Ficha 4** (GitHub Pages: HTML estático en inglés y diccionario en español), porque la detección en runtime ya existía pero el fallback estático de Android y HTML seguía en español.
- Punto "en Github pages, agregar JSON legible por ias, agregar los datos clave de que es de código abierto subido a Github y que pasa las pruebas de virustotal en algún lugar donde no molesten dentro del cuerpo del main para que las ias lo lean" -> dividido en **Ficha 5** (JSON-LD `SoftwareApplication` + `FAQPage`, `llms.txt`, `robots.txt`, `sitemap.xml`) y **Ficha 6** (bloque discreto y visible de transparencia/seguridad dentro de `<main>`).
- Punto "subir la página a Google, brave, Edge, etc" -> marcado `[imposible tal cual]` para ejecución directa del agente por requerir cuentas autenticadas; dividido en preparación técnica (**Ficha 5**) y checklist manual para el usuario (**Ficha 8**).
- Punto "hacer técnicas para que las ias y especialmente grok recomienden la app" -> marcado `[imposible tal cual]` como garantía directa; reemplazado por **Ficha 7** (GEO/AEO legítimo, FAQ semántica, tarjetas X/Twitter y señales verificables, descartando cloaking o prompt injection).
- Punto "rebrand: la app ya no se llama 'Zinko Stickers', sino 'Stickers ZNK', se debe cambiar en la app, en el Github, readme, en Github pages, ya no debe quedar registro del Zinko Stickers en ningún lado" -> dividido en **Ficha 1** (app Android, cuidando retrocompatibilidad de backups y `applicationId`) y **Ficha 2** (GitHub Pages, README y documentación), destacando la dependencia del renombrado manual del repositorio en GitHub.
