# Valefor

App Android personal (Kotlin + Jetpack Compose) para descargar contenido de Instagram con la sesión del propio usuario.
Sin anuncios, sin rastreo, sin servidores intermedios. No se publica en Play Store.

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
- `ui/`: tema y componentes propios (ver `assets/brand/BRAND.md`), pantallas Home, Login (WebView) y Ajustes.

## Hoja de ruta

1. ✅ Fase 1: login, posts, reels y carruseles (compartir / pegar / portapapeles).
2. Fase 2: historias de las cuentas seguidas.
