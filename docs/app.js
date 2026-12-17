(function () {
  "use strict";

  const REPO_OWNER = "gabriel5znk";
  const REPO_NAME = "stickers-znk";
  const LATEST_API_URL =
    "https://api.github.com/repos/" + REPO_OWNER + "/" + REPO_NAME + "/releases/latest";
  const FALLBACK_APK_URL =
    "https://github.com/" + REPO_OWNER + "/" + REPO_NAME + "/releases/latest/download/app-release.apk";
  const FALLBACK_RELEASE_URL =
    "https://github.com/" + REPO_OWNER + "/" + REPO_NAME + "/releases/latest";
  const LOCAL_APK_PATH = "./app-release.apk";
  const LANG_STORAGE_KEY = "stickers_znk_docs_lang";

  const ALLOWED_HOSTS = new Set([
    "github.com",
    "objects.githubusercontent.com",
    "release-assets.githubusercontent.com",
    "www.virustotal.com",
    "virustotal.com"
  ]);

  const ES_TRANSLATIONS = {
    page_title: "Stickers ZNK — Crea stickers para WhatsApp sin anuncios ni límites",
    meta_desc: "Aplicación gratuita, de código abierto y sin publicidad para Android. Convierte fotos, videos, GIFs y enlaces de TikTok, YouTube, Instagram, X y Facebook en stickers listos para WhatsApp.",
    nav_advantages: "Ventajas",
    nav_features: "Funciones",
    nav_install: "Cómo instalar",
    nav_release: "Última versión",
    nav_download: "Descargar APK",
    hero_title: "Stickers para WhatsApp sin publicidad ni rechazos.",
    hero_subtitle: "Convierte fotos, videos, GIFs o enlaces de tus redes favoritas en paquetes de stickers listos para WhatsApp. Rápido, privado y pensado para que funcione a la primera.",
    hero_how_to: "Cómo instalar en Android",
    hero_mit: "Código abierto (MIT)",
    pp_mobile_pill: "¿Advertencia de Play Protect?",
    mock_sub: "512x512 px • WebP transparente",
    mock_static_k: "Estáticos",
    mock_static_v: "< 100 KB garantizado",
    mock_anim_k: "Animados y Audio",
    mock_anim_v: "Hasta 9.6s • Sonido",
    mock_speed_k: "Velocidad",
    mock_speed_v: "0.5x a 3.0x en vivo",
    mock_backup_k: "Respaldo",
    mock_backup_v: "Exportación .zip",
    mock_gallery: "Galería",
    adv_title: "Diseñada para ahorrar tiempo, sin trampas.",
    adv_desc: "La mayoría de apps de stickers te llenan de anuncios, meten una tienda basura que estorba, añaden bordes blancos feos o ponen su propia firma como autor del pack. Stickers ZNK elimina todo eso.",
    adv1_title: "0 anuncios, sin tienda basura ni firmas forzadas",
    adv1_body: "Código abierto en GitHub con procesamiento 100% local. Sin tienda comunitaria molesta, sin bordes blancos forzados alrededor de tus stickers y con total libertad para poner tu propio nombre de pack y autor.",
    adv2_title: "Pega un enlace y obtén un sticker",
    adv2_body: "Copia o comparte cualquier enlace de YouTube, TikTok, Instagram, X (Twitter) o Facebook y Stickers ZNK convierte la foto, GIF o video directo en sticker, sin grabar pantalla ni usar descargadores externos.",
    adv3_title: "Animados fluidos y stickers con audio",
    adv3_body: "Codificación nativa por hardware hasta 9.6s (< 500 KB) y soporte para stickers con audio en WhatsApp, extrayendo el sonido del video o adjuntándolo manualmente.",
    feat_title: "Control total cuando lo quieres, automático cuando no.",
    feat_desc: "Explora las herramientas pensadas tanto para crear un sticker en 10 segundos como para personalizar cada detalle.",
    tab_edit: "Edición y Audio",
    tab_video: "Enlaces, Video y Velocidad",
    tab_packs: "Packs y Respaldos",
    feat_e1_title: "Recorte inteligente, zoom y ejes X / Y",
    feat_e1_body: "Ajusta automáticamente los bordes transparentes al ancho o alto, o cambia al modo de recorte exacto en X e Y para quitar márgenes no deseados sin deformar el sticker.",
    feat_e2_title: "Eliminación rápida de fondo",
    feat_e2_body: "Activa opcionalmente el removedor de fondo con control de tolerancia para limpiar fondos de color plano al instante y previsualizar la transparencia antes de guardar.",
    feat_e3_title: "Stickers con audio para WhatsApp",
    feat_e3_body: "Añade sonido a stickers estáticos o animados, o conserva el audio original al importar videos y enlaces de redes sociales, sincronizado y optimizado automáticamente para WhatsApp.",
    feat_e4_title: "Bordes limpios, sin contornos blancos feos",
    feat_e4_body: "Tus stickers conservan bordes transparentes nítidos sin contornos blancos forzados, marcas de agua ni ruido visual extra al enviarlos en tus chats.",
    feat_v0_title: "Importador de enlaces con solo pegar",
    feat_v0_body: "Pega o comparte una URL de YouTube, TikTok, Instagram, X (Twitter) o Facebook para convertir fotos, GIFs o videos directo en stickers, sin descargar videos completos ni llenar tu galería.",
    feat_v1_title: "Velocidad de 0.5x a 3.0x con vista previa en vivo",
    feat_v1_body: "Usa el deslizador o botones rápidos para ralentizar o acelerar tus stickers animados y mira exactamente cuántos segundos captura del video original antes de guardar.",
    feat_v2_title: "Duración personalizada por paquete",
    feat_v2_body: "Configura un límite máximo menor a 9.6s al crear un paquete animado, o ajusta la duración individual de cada sticker respetando siempre las reglas de WhatsApp.",
    feat_v3_title: "Fluidez codificada por hardware",
    feat_v3_body: "La decodificación nativa de Android evita fotogramas congelados en videos de redes sociales y equilibra automáticamente FPS y compresión para quedar siempre bajo 500 KB.",
    feat_p0_title: "Tu nombre de pack, autor e ícono de bandeja",
    feat_p0_body: "Edita libremente el nombre del paquete y del autor sin firmas publicitarias forzadas, y elige cualquier sticker del pack o foto de tu galería como ícono de bandeja.",
    feat_p1_title: "Exporta incluso con 1 o 2 stickers",
    feat_p1_body: "Si aún no completas 3 stickers, Stickers ZNK genera rellenos transparentes temporales automáticamente para que puedas usar tu paquete en WhatsApp de inmediato y actualizarlo después.",
    feat_p2_title: "Copias de seguridad portables (.zip)",
    feat_p2_body: "Exporta tus paquetes a un respaldo .zip portable y restáuralos cuando quieras, para que cambiar de celular nunca signifique perder tus colecciones de stickers.",
    feat_p3_title: "Espacio limpio, sin tienda comunitaria",
    feat_p3_body: "Sin tiendas de terceros estorbando en pantalla: mueve stickers entre paquetes, busca, ordena y gestiona tus colecciones en lote desde una interfaz enfocada.",
    inst_title: "Cómo instalarla en tu Android en 3 pasos.",
    inst_desc: "Al descargarse directamente desde GitHub Releases, Android te pedirá confirmar la instalación una sola vez.",
    inst_s1_title: "Descarga el archivo APK",
    inst_s1_body: "Pulsa el botón verde de descarga arriba para bajar el archivo app-release.apk más reciente en tu dispositivo.",
    inst_s2_title: "Abre el archivo descargado",
    inst_s2_body: "Toca la notificación de descarga o ábrelo desde tu carpeta de Descargas. Si Android lo solicita, habilita el permiso para instalar aplicaciones desde tu navegador.",
    inst_s3_title: "Instala y actualiza desde la app",
    inst_s3_body: "Acepta la instalación en tu teléfono (si aparece el aviso de Play Protect, mira la aclaración justo debajo). Las futuras actualizaciones te avisarán dentro de la app.",
    pp_title: "¿Por qué aparece el aviso de Google Play Protect?",
    pp_body: "Aunque Stickers ZNK es segura y su código es público, Google aplica cada vez más restricciones y alertas preventivas a las aplicaciones gratuitas distribuidas fuera de Play Store. Puedes leer más sobre estas restricciones en",
    pp_step1: "Si aparece la pantalla \"Se bloqueó app dañina\", pulsa en \"Más detalles\" (en lugar de \"Entendido\").",
    pp_step2: "Dentro de los detalles se desplegará la opción \"Instalar de todas formas\": púlsala para completar la instalación. (El texto exacto puede variar levemente según el teléfono).",
    trust_title: "Código abierto y verificación de seguridad",
    trust_body: "Stickers ZNK es completamente de código abierto en GitHub bajo licencia MIT, procesa todo en local sin anuncios y cada APK publicado se analiza automáticamente con VirusTotal.",
    trust_github_link: "Ver código fuente en GitHub",
    trust_vt_link: "Ver reporte del APK en VirusTotal",
    release_btn: "Ver release en GitHub",
    release_loading: "Cargando notas de la última versión desde GitHub Releases...",
    faq_title: "Preguntas frecuentes",
    faq_q1: "¿Stickers ZNK es gratis y sin anuncios?",
    faq_a1: "Sí. Stickers ZNK es 100% gratuita, de código abierto bajo licencia MIT, sin anuncios, sin marcas de agua y sin cuenta obligatoria. Todo el procesamiento se realiza en local en tu dispositivo Android.",
    faq_q2: "¿Es seguro instalar el APK de Stickers ZNK y de dónde se descarga?",
    faq_a2: "Sí. Todo el código fuente es público y auditable en GitHub bajo licencia MIT, y cada APK publicado (< 20 MB) se analiza con VirusTotal. Los enlaces de descarga de esta página no alojan archivos en servidores externos de terceros: se conectan directamente a la release oficial en GitHub. Google Play Protect puede mostrar un aviso genérico únicamente porque la app se distribuye desde GitHub Releases fuera de Play Store.",
    faq_q4: "¿Por qué la app usa permisos de portapapeles y galería?",
    faq_a4: "El acceso al portapapeles se usa únicamente cuando tocas pegar para importar enlaces de redes sociales directamente y crear stickers sin descargar videos en sitios externos ni llenar tu galería. El acceso a la galería se usa estrictamente para que selecciones tus propias fotos, videos o GIFs y los conviertas en stickers.",
    faq_q3: "¿Desde qué redes sociales puedo importar videos o fotos?",
    faq_a3: "Puedes compartir o pegar enlaces directamente desde YouTube, TikTok, Instagram, X (Twitter) y Facebook, además de seleccionar fotos, videos y GIFs desde tu galería local de Android.",
    cta_title: "Empieza a crear tus stickers hoy mismo.",
    cta_desc: "Gratis, sin publicidad y compatible con WhatsApp y WhatsApp Business en Android 8.0 o superior.",
    cta_btn: "Descargar última versión (APK)",
    footer_desc: "Aplicación nativa Android en Kotlin y Jetpack Compose para crear y exportar stickers a WhatsApp.",
    footer_col_dl: "Descarga",
    footer_latest_apk: "Último APK",
    footer_all_releases: "Todas las versiones",
    footer_install_guide: "Guía de instalación",
    footer_col_proj: "Proyecto",
    footer_repo: "Repositorio en GitHub",
    footer_issues: "Reportar un problema",
    footer_license: "Licencia MIT",
    footer_col_req: "Requisitos",
    footer_req1: "Android 8.0 (API 26) o superior",
    footer_req2: "WhatsApp o WhatsApp Business",
    footer_copy: "Stickers ZNK — Código abierto bajo licencia MIT.",
    footer_disclaimer: "Solo para Android. Proyecto independiente no afiliado con WhatsApp LLC ni Meta Platforms.",
    footer_legal: "Stickers ZNK es una herramienta de creación de propósito general para Android pensada para contenido propio o con permiso de uso. El usuario es el único responsable de respetar los derechos de autor y las leyes aplicables al importar o crear stickers."
  };

  const EN_CACHE = {};
  let currentLang = "en";
  let lastVersionLabel = "";
  let lastSizeLabel = "";
  let lastReleaseName = "";
  let lastReleaseBody = null;

  function detectInitialLang() {
    try {
      const saved = localStorage.getItem(LANG_STORAGE_KEY);
      if (saved === "es" || saved === "en") return saved;
    } catch (_) {}

    const langs = Array.isArray(navigator.languages) && navigator.languages.length > 0
      ? navigator.languages
      : [navigator.language || "en"];
    const first = String(langs[0] || "en").toLowerCase();
    return first.startsWith("es") ? "es" : "en";
  }

  function cacheEnglishDefaults() {
    EN_CACHE.page_title = document.title;
    const metaDesc = document.getElementById("meta-description");
    if (metaDesc) EN_CACHE.meta_desc = metaDesc.getAttribute("content") || "";

    document.querySelectorAll("[data-i18n]").forEach(function (el) {
      const key = el.getAttribute("data-i18n");
      if (key && !(key in EN_CACHE)) {
        EN_CACHE[key] = el.textContent;
      }
    });
  }

  function applyLanguage(lang) {
    currentLang = lang === "es" ? "es" : "en";
    document.documentElement.lang = currentLang;

    const dict = currentLang === "es" ? ES_TRANSLATIONS : EN_CACHE;
    if (dict.page_title) document.title = dict.page_title;
    const metaDesc = document.getElementById("meta-description");
    if (metaDesc && dict.meta_desc) {
      metaDesc.setAttribute("content", dict.meta_desc);
    }

    document.querySelectorAll("[data-i18n]").forEach(function (el) {
      const key = el.getAttribute("data-i18n");
      if (key && typeof dict[key] === "string") {
        el.textContent = dict[key];
      }
    });

    const keepLink = document.getElementById("keep-android-open-link");
    if (keepLink) {
      const url = currentLang === "es" ? "https://keepandroidopen.org/es/" : "https://keepandroidopen.org/";
      keepLink.setAttribute("href", url);
      keepLink.textContent = currentLang === "es" ? "keepandroidopen.org/es" : "keepandroidopen.org";
    }

    document.querySelectorAll(".lang-switch__btn").forEach(function (btn) {
      btn.classList.toggle("is-active", btn.getAttribute("data-lang") === currentLang);
    });

    refreshDynamicReleaseLabels();
  }

  function refreshDynamicReleaseLabels() {
    const heroLabel = document.getElementById("hero-download-label");
    if (heroLabel) {
      if (lastVersionLabel) {
        heroLabel.textContent = currentLang === "es"
          ? "Descargar " + lastVersionLabel + " (APK)"
          : "Download " + lastVersionLabel + " (APK)";
      } else {
        heroLabel.textContent = currentLang === "es"
          ? "Descargar Stickers ZNK (APK)"
          : "Download Stickers ZNK (APK)";
      }
    }

    const versionMeta = document.getElementById("release-version-meta");
    if (versionMeta) {
      if (lastVersionLabel) {
        versionMeta.textContent = (currentLang === "es" ? "Última versión: " : "Latest version: ") + lastVersionLabel;
      } else {
        versionMeta.textContent = currentLang === "es"
          ? "Última versión disponible en GitHub"
          : "Latest version available on GitHub";
      }
    }

    const sizeMeta = document.getElementById("release-size-meta");
    if (sizeMeta) {
      sizeMeta.textContent = "app-release.apk (< 20 MB)";
    }

    const titleEl = document.getElementById("release-title");
    if (titleEl) {
      titleEl.textContent = lastReleaseName || (
        currentLang === "es" ? "Última versión disponible en GitHub" : "Latest version available on GitHub"
      );
    }

    const notesListEl = document.getElementById("release-notes-list");
    if (lastReleaseBody !== null) {
      renderReleaseNotes(notesListEl, lastReleaseBody);
    }
  }

  function isSafeHttpsUrl(rawUrl) {
    if (typeof rawUrl !== "string" || !rawUrl) return false;
    try {
      const parsed = new URL(rawUrl);
      return parsed.protocol === "https:" && ALLOWED_HOSTS.has(parsed.hostname);
    } catch (_) {
      return false;
    }
  }

  function isSafeDownloadTarget(rawUrl) {
    return rawUrl === LOCAL_APK_PATH || isSafeHttpsUrl(rawUrl);
  }

  async function checkLocalApkAvailable() {
    try {
      const res = await fetch(LOCAL_APK_PATH, { method: "HEAD" });
      return res.ok;
    } catch (_) {
      return false;
    }
  }

  function formatBytesToMb(bytes) {
    if (typeof bytes !== "number" || !Number.isFinite(bytes) || bytes <= 0) {
      return "";
    }
    return (bytes / (1024 * 1024)).toFixed(1) + " MB";
  }

  function extractVirusTotalUrl(bodyText) {
    if (typeof bodyText !== "string" || !bodyText) return "";
    const match = bodyText.match(/https:\/\/(?:www\.)?virustotal\.com\/gui\/file\/[a-fA-F0-9]{64}/);
    return match ? match[0] : "";
  }

  function cleanMarkdownLine(line) {
    return line
      .replace(/^#{1,6}\s*/, "")
      .replace(/^[-*+]\s+/, "")
      .replace(/\*\*(.*?)\*\*/g, "$1")
      .replace(/`([^`]+)`/g, "$1")
      .trim();
  }

  function renderReleaseNotes(listEl, bodyText) {
    if (!listEl) return;
    listEl.replaceChildren();

    const lines = typeof bodyText === "string"
      ? bodyText
          .split(/\r?\n/)
          .map(cleanMarkdownLine)
          .filter(function (line) {
            return line.length > 0 && !line.startsWith("---");
          })
          .slice(0, 10)
      : [];

    if (lines.length === 0) {
      const li = document.createElement("li");
      li.textContent = currentLang === "es"
        ? "Consulta todos los detalles directamente en la página de releases de GitHub."
        : "See all release details directly on the GitHub Releases page.";
      listEl.appendChild(li);
      return;
    }

    lines.forEach(function (line) {
      const li = document.createElement("li");
      li.textContent = line;
      listEl.appendChild(li);
    });
  }

  function updateDownloadTargets(apkUrl, versionLabel, sizeLabel) {
    const safeUrl = isSafeDownloadTarget(apkUrl) ? apkUrl : FALLBACK_APK_URL;
    const downloadIds = [
      "hero-download-btn",
      "nav-download-btn",
      "bottom-download-btn",
      "footer-download-link"
    ];

    downloadIds.forEach(function (id) {
      const el = document.getElementById(id);
      if (el) {
        el.setAttribute("href", safeUrl);
      }
    });

    if (versionLabel) lastVersionLabel = versionLabel;
    if (sizeLabel) lastSizeLabel = sizeLabel;
    refreshDynamicReleaseLabels();
  }

  async function loadLatestRelease() {
    const githubLinkEl = document.getElementById("release-github-link");
    const vtLinkEl = document.getElementById("virustotal-report-link");
    const notesListEl = document.getElementById("release-notes-list");

    const localApkReady = await checkLocalApkAvailable();
    if (localApkReady) {
      updateDownloadTargets(LOCAL_APK_PATH, "", "");
    }

    try {
      const response = await fetch(LATEST_API_URL, {
        headers: {
          Accept: "application/vnd.github.v3+json"
        }
      });

      if (!response.ok) {
        throw new Error("HTTP " + response.status);
      }

      const data = await response.json();
      const tagName = typeof data.tag_name === "string" ? data.tag_name.trim() : "";
      const releaseName = typeof data.name === "string" && data.name.trim()
        ? data.name.trim()
        : tagName || "";
      const assets = Array.isArray(data.assets) ? data.assets : [];

      const apkAsset =
        assets.find(function (a) {
          return a && typeof a.name === "string" && a.name.toLowerCase() === "app-release.apk";
        }) ||
        assets.find(function (a) {
          return a && typeof a.name === "string" && a.name.toLowerCase().endsWith(".apk");
        });

      const remoteApkUrl = apkAsset && typeof apkAsset.browser_download_url === "string"
        ? apkAsset.browser_download_url
        : FALLBACK_APK_URL;
      const apkUrl = localApkReady ? LOCAL_APK_PATH : remoteApkUrl;
      const sizeLabel = apkAsset ? formatBytesToMb(apkAsset.size) : "";

      lastReleaseName = releaseName;
      lastReleaseBody = typeof data.body === "string" ? data.body : "";
      updateDownloadTargets(apkUrl, tagName || releaseName, sizeLabel);

      if (githubLinkEl && isSafeHttpsUrl(data.html_url)) {
        githubLinkEl.setAttribute("href", data.html_url);
      }

      if (vtLinkEl) {
        const vtUrl = extractVirusTotalUrl(lastReleaseBody);
        if (vtUrl && isSafeHttpsUrl(vtUrl)) {
          vtLinkEl.setAttribute("href", vtUrl);
        } else if (isSafeHttpsUrl(data.html_url)) {
          vtLinkEl.setAttribute("href", data.html_url);
        }
      }
    } catch (_) {
      updateDownloadTargets(localApkReady ? LOCAL_APK_PATH : FALLBACK_APK_URL, "", "");
      if (githubLinkEl) {
        githubLinkEl.setAttribute("href", FALLBACK_RELEASE_URL);
      }
      if (vtLinkEl) {
        vtLinkEl.setAttribute("href", FALLBACK_RELEASE_URL);
      }
      if (notesListEl) {
        notesListEl.replaceChildren();
        const li = document.createElement("li");
        li.textContent = currentLang === "es"
          ? "Descarga directa lista. Puedes consultar el historial completo en GitHub Releases."
          : "Direct download ready. You can check the full history on GitHub Releases.";
        notesListEl.appendChild(li);
      }
    }
  }

  function initFeatureTabs() {
    const tabs = document.querySelectorAll(".pill-tab");
    const panels = document.querySelectorAll(".tab-panel");

    tabs.forEach(function (tab) {
      tab.addEventListener("click", function () {
        const target = tab.getAttribute("data-tab");
        tabs.forEach(function (btn) {
          const isMatch = btn === tab;
          btn.classList.toggle("is-active", isMatch);
          btn.setAttribute("aria-selected", isMatch ? "true" : "false");
        });
        panels.forEach(function (panel) {
          panel.classList.toggle("is-active", panel.id === "tab-" + target);
        });
      });
    });
  }

  function initLanguageSwitcher() {
    document.querySelectorAll(".lang-switch__btn").forEach(function (btn) {
      btn.addEventListener("click", function () {
        const chosen = btn.getAttribute("data-lang");
        if (chosen !== "es" && chosen !== "en") return;
        try {
          localStorage.setItem(LANG_STORAGE_KEY, chosen);
        } catch (_) {}
        applyLanguage(chosen);
      });
    });
  }

  document.addEventListener("DOMContentLoaded", function () {
    cacheEnglishDefaults();
    initFeatureTabs();
    initLanguageSwitcher();
    applyLanguage(detectInitialLang());
    loadLatestRelease();
  });
})();
