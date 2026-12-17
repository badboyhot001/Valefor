# Valefor

## Regla de idioma (obligatoria)

**Responde SIEMPRE en español**: todos los mensajes al usuario, resúmenes, preguntas, avisos y descripciones de
comandos, sin excepción y sin mezclar inglés. Solo el código, los nombres técnicos y los identificadores van en inglés.

App Android personal (Kotlin + Jetpack Compose) para descargar contenido de Instagram, Facebook, X (antes Twitter),
WhatsApp y Telegram con la sesión del propio usuario. Sin anuncios, sin rastreo, sin servidores intermedios. No se publica en Play Store.

## Compilar

```powershell
powershell -ExecutionPolicy Bypass -File .\build-apk.ps1            # tests + release firmado -> dist\Valefor-<versión>.apk
powershell -ExecutionPolicy Bypass -File .\build-apk.ps1 -Debug     # APK de depuración
```

No hay Android Studio ni wrapper de Gradle: el script usa el JDK 17, el SDK y Gradle 8.11.1 instalados en el equipo.
La firma está en `signing/valefor-release.jks` + `keystore.properties` (locales, no se versionan). Si se pierden,
las nuevas versiones no se podrán instalar encima de la anterior.

## Estructura

- `data/InstagramClient.kt` y `data/Extractors.kt`: **todo lo que depende de Instagram**. Si Instagram cambia algo, se arregla aquí.
  - `SessionApiExtractor` (principal): `/api/v1/media/{pk}/info/` con las cookies del WebView.
  - `WebGraphQlExtractor` (respaldo, posts públicos): `graphql/query` con `DOC_ID`, que Instagram cambia de vez en cuando.
- `data/MediaParsers.kt`: JSON -> `IgPost`. Puro JVM, con tests en `app/src/test`.
- `data/SessionStore.kt`: la sesión activa son las cookies del `CookieManager`; nunca salen del móvil.
  Varias cuentas: cada sesión se guarda en `Accounts.kt`, cifrada con `Vault.kt` (Android Keystore), y se restaura al cambiar.
- `data/ProfileParser.kt`: @usuario/foto propios sacados del HTML de `/accounts/edit/` (web_form_data ya no trae el @usuario).
- `data/Throttle.kt`: pausa mínima + azar entre peticiones a Instagram (ajustable en la app).
- `data/MediaDownloader.kt`: MediaStore, todo en `DCIM/Valefor` (la galería de Xiaomi esconde Pictures/Movies), sin permisos.
  Vídeo en máxima calidad: `Dash.kt` elige del `video_dash_manifest` (Instagram/Facebook) y `Hls.kt` lee listas HLS fMP4
  (`.m3u8`, X); en ambos casos se une imagen+audio con `MediaMuxer` sin recodificar.
  Fecha dentro del archivo (EXIF / `Mp4Dates.kt`), porque Android ignora `DATE_TAKEN` y lo recalcula del archivo.
- `data/DownloadCenter.kt` + `DownloadService.kt`: cola de descargas de toda la app; sigue aunque salgas, con notificación.
- `data/StoriesRepository.kt`: historias (bandeja + `media/info` por id) y destacadas (leídas del HTML SSR de
  `instagram.com/stories/highlights/<id>/` vía `xdt_api__v1__feed__reels_media__connection`, con `reels_media` de respaldo).
- `data/FeedRepository.kt`: perfil (las 12 publicaciones incrustadas en el HTML de `instagram.com/<usuario>/`; las rutas
  `feed/user`, `topsearch` y `web_profile_info` dan 404 desde 2026) y guardados (`/api/v1/feed/saved/posts/`).
- `data/WhatsAppStatuses.kt`: estados de WhatsApp / Business. Solo lee la carpeta `.Statuses` que WhatsApp deja en el
  móvil (permiso SAF que el usuario concede una vez); sin internet. Se copian a `DCIM/Valefor/WhatsApp`.
- `data/TelegramStories.kt` + `ui/telegram/`: estados (historias) de Telegram vía visor integrado de Telegram Web K
  (`web.telegram.org/k/`). Al abrir una historia (foto o vídeo, respetando historias protegidas `no-forwards`), captura
  el medio en bloques y lo guarda en `DCIM/Valefor/Telegram`. `CookieJar` limpia `WebStorage` por origen para no borrar
  nunca la sesión de Telegram Web al cambiar de cuenta en Instagram, Facebook o X.
- `data/Favorites.kt`: cuentas con estrella y aviso de publicaciones nuevas (se guardan en `Prefs`).
- `data/Updates.kt` y `data/AppUpdater.kt`: detecta automáticamente versiones nuevas en GitHub (`badboyhot001/Valefor`)
  al abrir/volver a la app, notifica la primera vez, mantiene una alerta discreta en la barra superior y descarga/lanza
  el APK directamente desde la propia app vía `FileProvider`.
- `data/FacebookClient.kt`, `data/FacebookPageBridge.kt`, `data/FacebookParsers.kt`: **todo lo que depende de Facebook**.
  `FacebookPageBridge` abre la página real en un WebView oculto (con tu sesión) y lee su HTML ya cargado; a diferencia
  de Instagram, no hace falta imitar llamadas internas porque el vídeo, la foto o las historias ya vienen dentro de esa misma página.
  `FacebookParsers` saca de ahí el DASH (varios vídeos pueden convivir en una página; cada representación se identifica
  por su `video_id` para no mezclar el audio de uno con el vídeo de otro), álbumes y publicaciones multi-foto/vídeo
  (en vista escritorio, desde `all_subattachments`/`subattachments` emparejando por `pfbid`/`post_id`), las historias y su
  bandeja (en vista escritorio, desde `unified_stories_with_notes` y `unified_stories_buckets` en `<script type="application/json">`,
  sin reproducirlas ni marcarlas como vistas) y tu nombre/foto propios (`CurrentUserInitialData` + `viewer.actor.profile_picture`).
- `data/FacebookSession.kt`, `data/FbAccounts.kt`: sesión y varias cuentas de Facebook, mismo patrón cifrado que
  Instagram. `data/FbLinks.kt`: enlaces de `facebook.com`/`fb.watch`.
- `data/XClient.kt`, `data/XPageBridge.kt`, `data/XParsers.kt`: **todo lo que depende de X (Twitter)**.
  Cadena de dos vías: primero el endpoint público de embeds (`cdn.syndication.twimg.com`, rápido y sin sesión) para posts
  públicos; si el post es sensible (+18) o de una cuenta privada que sigues, pasa a `XPageBridge`, que abre la página real
  con tu sesión, observa las fotos del post y la lista maestra HLS `.m3u8` / MP4 de `video.twimg.com` (que `Hls.kt` +
  `MediaDownloader` unen en 1080p) y resuelve tu propio `@usuario` y foto desde `x.com/i/user/<id>`.
- `data/XSession.kt`, `data/XAccounts.kt`, `data/XLinks.kt`: sesión opcional multicuenta cifrada con `Vault` y enlaces
  `x.com`/`twitter.com`/`t.co`. `data/CookieJar.kt`: preserva las cookies de las otras dos redes al cambiar de cuenta en
  cualquiera de las tres (Instagram, Facebook y X).
- `data/PlatformTab.kt`: las 5 pestañas inferiores (Instagram, Facebook, X, WhatsApp y Telegram), carga perezosa por
  plataforma, detección automática de enlaces compartidos/pegados hacia su pestaña y filtrado del botín reciente por red.
- `ui/`: tema y componentes propios (ver `assets/brand/BRAND.md`), pantalla principal con 5 pestañas inferiores solo con
  iconos, botón global de Invocar (panel deslizante), gestión completa de cuentas en cada pestaña, Login (WebView) y Ajustes.

## Hoja de ruta

1. ✅ Fase 1: login, posts, reels y carruseles (compartir / pegar / portapapeles).
2. ✅ Fase 2: historias de las cuentas seguidas, varias cuentas.
3. ✅ Fase 3 (0.4.0): modo rápido al compartir, descargas en segundo plano, vídeo 1080p, historias de varias cuentas
   de golpe, carpeta por cuenta, copiar texto, fecha en la galería, bloqueo con huella, aviso de sesión caducada,
   aviso de versiones nuevas, botín por creador. Sin confirmar en el móvil: modo rápido y huella.
4. ✅ Fase 4 (inspirada en Rposty, 0.4.0): perfil de una cuenta, tus guardados y favoritos con novedades.
5. ✅ Fase 5 (0.5.0): estados de WhatsApp / Business.
6. ✅ Fase 6 (0.6.0): Facebook — varias cuentas, vídeos/reels/fotos (enlace o compartir), tu nombre y foto propios.
7. ✅ Fase 7 (0.7.0): historias de Facebook (enlaces, tira de historias en inicio y descarga en lote sin marcar como vistas),
   nombre y foto fiables de cuentas de Facebook, destacadas de Instagram y aviso funcional de actualizaciones en Ajustes.
8. ✅ Fase 8 (0.8.0–0.8.1): módulo completo de X (Twitter) con vía pública sin sesión y sesión opcional multicuenta cifrada
   (fotos originales `name=orig`, GIFs y vídeos 1080p por MP4/HLS fMP4, incluidos posts +18 y cuentas privadas),
   tarjetas de cuenta de Facebook y X en inicio, cabecera «Centro de descargas» y álbumes/publicaciones multi-foto de Facebook.
9. ✅ Fase 9 (0.9.0): estados (historias) de Telegram mediante visor integrado de Telegram Web con captura a `DCIM/Valefor/Telegram`
   y aislamiento de `WebStorage` por origen en `CookieJar`.
10. ✅ Fase 10 (0.10.0): navegación en 5 pestañas inferiores (solo iconos) con carga perezosa por plataforma, botín reciente
    separado por red, acceso global a Ajustes e Invocar con salto automático al compartir/pegar enlaces, gestión/borrado de
    cuentas directamente en cada pestaña (fuera de Ajustes) y detección reforzada de historias abiertas en Telegram Web.
11. ✅ Fase 11 (0.11.0–0.11.1): historias completas del creador al compartir una historia de Instagram (SSR + bandeja
    actualizada + respaldo `reels_media`), buscador de creadores en las bandejas de historias de seguidos (Instagram y
    Facebook) con consulta directa de historias fuera de las 120 de la bandeja, memoria local y sugerencias de cuentas
    buscadas (`KnownCreators.kt`), copiado de texto incluyendo `@creador` y botón rápido de copiar `@creador` en todas
    las pestañas (`PostCopy.kt`), y detección automática de nuevas versiones al acceder a la app con aviso inicial,
    alerta discreta en la barra superior y actualización directa del APK desde la propia app.
