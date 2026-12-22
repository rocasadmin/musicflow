# MusicFlow M01 — acquisition lab 0.1.0-lab.1

Standalone Android app (package com.rocasadmin.musicflow.m01, API 29–35). Does not alter or install over Alpha 5.

- Internet Archive: explicitly open-licensed audio items only; audio files, declared format and estimated bitrate from bytes/duration. 
- Wikimedia Commons: open-license or declared public-domain audio; format and file size when available.
- Jamendo: optional personal developer client ID, only tracks with audiodownload_allowed and returned HTTPS download URL. Requests FLAC, high-quality VBR MP3 and Ogg variants; available format is provider-declared until verified.
- Audius: public discovery results; official original download only if the API explicitly declares it downloadable, ungated and with supported original format. Otherwise links to track pages. No streaming extraction. Other catalogs open official searches only.
- Local file import; selected audio downloaded or copied without conversion. Verifies nonempty file, expected byte count when available, SHA-256 and audio packet readability via MediaExtractor. Writes a JSON result beside original in Downloads/MusicFlow M01.
- No full decode certification, authentication, master verification, tagging, playlist queue, conversion, art, or other modules. Actual provider connectivity and Android 15 acceptance must be tested on device.

Build: Android SDK platform 35 and build-tools 35.0.0 + JDK 21, bash m01-lab/build.sh. CI validates policy tests, build, package and signature. Debug key generated per build; successive builds may need uninstall/reinstall (back up files if asked).

## Spotify: estado y límites

- M01 **no integra aún el catálogo de Spotify**: el botón abre la búsqueda oficial fuera de M01, sin importar resultados ni metadatos. No hay archivo, formato ni bitrate de Spotify que verificar o descargar en M01. Las otras fuentes no son sustitutos de Spotify.
- Spotify Free permite escuchar con las restricciones de su servicio; para escuchar sin conexión, Spotify distingue podcasts en Free de música en Premium. La escucha sin conexión de la aplicación oficial no equivale a una autorización para exportar archivos de música. No se encontró ni se probó una vía autorizada para adquirir directamente archivos de música con Free. No se intentó extraer streaming ni cachés. Consultar las [condiciones de Spotify](https://www.spotify.com/legal/end-user-agreement/) y su [ayuda sobre descargas](https://support.spotify.com/us/article/using-spotify-offline/); estas páginas no pudieron verificarse desde este entorno.
- El acceso de catálogo mediante la Web API requiere una aplicación registrada y autorización apropiada; los [ejemplos oficiales](https://github.com/spotify/web-api-examples/tree/master/authorization) distinguen Client Credentials y OAuth/PKCE. No se dispuso de una aplicación registrada ni se validaron las políticas y cuotas actuales, por lo que no se implementó ni probó el adaptador. No se solicitaron contraseñas ni se crearon servicios de pago. Una futura integración debe verificar elegibilidad, políticas y coste antes de activarse; metadatos no autorizan la descarga.

## Evaluación de Zotify

Se revisaron los metadatos públicos en el commit [`08d844fe3e644ae6cd9bea34a3b4982e61129f33`](https://github.com/zotify-dev/zotify/tree/08d844fe3e644ae6cd9bea34a3b4982e61129f33). Su [LICENSE](https://github.com/zotify-dev/zotify/blob/08d844fe3e644ae6cd9bea34a3b4982e61129f33/LICENSE) contiene términos tipo zlib, mientras que [setup.cfg](https://github.com/zotify-dev/zotify/blob/08d844fe3e644ae6cd9bea34a3b4982e61129f33/setup.cfg) declara Unlicense; esta discrepancia requiere aclaración antes de reutilizar código. Ninguna licencia de software concede derechos sobre el catálogo de Spotify. No se importó código ni dependencias de Zotify.

Sus [requirements.txt](https://github.com/zotify-dev/zotify/blob/08d844fe3e644ae6cd9bea34a3b4982e61129f33/requirements.txt) y setup.cfg difieren y tienen dependencias sin fijar; la rama `rewrite` indicada para librespot-python no estaba disponible. Las licencias observadas en los proyectos originales incluyen MIT para ffmpy, music-tag, pwinput y tabulate; MIT-CMU para Pillow; BSD-3-Clause para protobuf 3.20.1; y avisos MIT/MPL-2.0 para tqdm. music-tag depende de mutagen (GPL-2.0-or-later); FFmpeg tiene condiciones que dependen de su configuración. Esto no es una auditoría completa de versiones transitivas ni una aprobación de distribución. Búsqueda, metadatos y coordinación no se reutilizaron: requieren una revisión de licencia y autorización independiente.

## Evidencia de esta rama

- El script existente se ejecutó localmente con JDK 21, plataforma Android 35 y build-tools 35.0.0: 14 comprobaciones `QualityTest` pasaron; APK `com.rocasadmin.musicflow.m01`, target 35, firma de depuración v3 verificada. SHA-256 del APK local: `0c1531d291f8cd0dde52329411064550277ac28fcad45c3f857e5bc3c032e878`. La clave es efímera y el archivo local no es un artefacto CI publicado.
- El [CI M01 de la base](https://github.com/rocasadmin/musicflow/actions/runs/50979396818) pasó para `3ef4b83fc8b54d853a21e16290afba36b5102ead`; su artefacto corresponde a esa base, **no** a esta rama. El workflow solo se dispara automáticamente en la rama base; no se activó otra ejecución. El [PR #3](https://github.com/rocasadmin/musicflow/pull/3) apunta a dicha base.
- No había dispositivo conectado ni AVD configurado. No se probaron en Android 15/ARM64 la interfaz, permisos, errores de red, adquisición, validación de archivos ni reproducción; tampoco se probó una descarga de Spotify. No hay aceptación en dispositivo real ni APK de esta rama disponible en CI.
