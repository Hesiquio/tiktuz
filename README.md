# Tiktuz

Reproductor minimalista de música para **Android** compatible con **archivos locales del teléfono** y servidores **Navidrome / Subsonic**, enfocado en ir directo a tus canciones sin menús pesados de álbumes y en tener tu biblioteca lista para reproducir **sin Wi-Fi** ocupando muy poco espacio.

## Características

- **Música local o Navidrome (sin login obligatorio):** Al abrir la app puedes escanear automáticamente la música guardada en tu teléfono, elegir carpetas locales específicas o conectar tu servidor Navidrome / Subsonic cuando quieras (la sesión se guarda desde la primera vez).
- **Lista directa de canciones:** Abre la app y ve directo a todas tus canciones con buscador instantáneo, botón de **Aleatorio**, ordenamiento (`Recientes`, `Título A-Z`, `Artista A-Z`, `Duración`) y filtros (`Todas`, `Favoritas`, `Offline`, `Playlists`).
- **Descargas ligeras en Opus (y opción de MP3) en carpeta visible y movible:** Usa la transcodificación de Navidrome para guardar tus canciones en **`Music/Tiktuz/`** (con nombres legibles como `Artista - Título.opus`), con opción en Configuración de cambiar a **MP3**, ajustar el bitrate (`64k`, `96k`, `128k`, `192k`), activar **Solo Wi-Fi**, **abrir la carpeta** en tu gestor de archivos y **mover la carpeta** con toda tu música a otra ubicación o SD sin volver a descargar nada.
- **Reconciliación automática (cero re-descargas):** Al actualizar la app o reconectar tu carpeta de música, Tiktuz detecta automáticamente las canciones que ya tienes descargadas.
- **Reproducción offline transparente:** Si la canción ya está descargada o es local del teléfono, se reproduce directo sin usar datos ni Wi-Fi.
- **Temporizador de apagado:** Presets de 5 a 60 minutos o *«Al terminar esta canción»*, con reducción gradual de volumen (*fade-out*).
- **Modo Coche:** Interfaz de alto contraste con botones gigantes y pantalla siempre activa para manejar con seguridad.
- **Letras (sincronizadas y planas):** Soporta letras sincronizadas LRC (OpenSubsonic `getLyricsBySongId`) con auto-scroll y toque para saltar al verso, además de respaldo clásico (`getLyrics`) y caché offline.
- **Guardar dónde te quedaste:** Recuerda automáticamente tu cola, canción actual, segundo exacto, modo aleatorio y repetición al cerrar o reabrir la app.
- **Gestión fácil de caché y almacenamiento:** Consulta cuánto espacio usan tus canciones descargadas, locales, portadas y letras, y limpia la caché en un toque.
- **Ocultar portadas:** Interruptor en Configuración para ocultar carátulas en la lista y el reproductor, haciendo la vista más limpia y ahorrando datos/caché.

## Instalación en Android

1. Descarga directamente [**tiktuz-v1.0.2.apk**](https://github.com/Hesiquio/tiktuz/raw/main/releases/tiktuz-v1.0.2.apk) (o desde la sección [**Releases**](https://github.com/Hesiquio/tiktuz/releases)) en tu teléfono Android.
2. Ábrelo e instálalo (se actualiza encima sin perder tus datos ni volver a descargar canciones ya guardadas).
3. Al abrir Tiktuz, elige entre escanear música de tu teléfono, seleccionar una carpeta local o conectar tu servidor Navidrome.

## Stack tecnológico

Aplicación **100% nativa para Android** (minSdk 26 / Android 8.0+, targetSdk 35):

- **Lenguaje y concurrencia:** Kotlin 2.0 + Coroutines / Flow
- **Interfaz:** Jetpack Compose + Material 3
- **Reproducción en segundo plano:** AndroidX Media3 (ExoPlayer + `MediaSessionService`)
- **Persistencia local:** Room (SQLite) + DataStore Preferences
- **Red e imágenes:** OkHttp (API Subsonic / OpenSubsonic) + Coil
- **Almacenamiento y carpetas:** Android `MediaStore` + Storage Access Framework (`DocumentFile` / `OpenDocumentTree`)
- **Build y optimización:** Gradle 8.8, Android Gradle Plugin 8.6, KSP y R8

## Compilar desde código fuente

Requisitos: JDK 17+ y Android SDK (API 35).

```bash
./gradlew testDebugUnitTest
./gradlew assembleRelease
```

Para firmar un build de release, crea un archivo `keystore.properties` en la raíz (ignorado por Git):

```properties
storeFile=/ruta/a/tu/keystore.jks
storePassword=...
keyAlias=...
keyPassword=...
```
