# camera

Câmera Android (Compose + CameraX) para o Redmi Note 13 Pro 4G, com foco em controle manual, Auto IA local, Estúdio de edição e modo Vídeo.

## Versão atual: v1.6.2 (versionCode 10)

Novidades v1.6.2: correção do zoom 0.6× traseiro (detecção robusta de ultra-wide), selfies frontais em resolução máxima (16 MP sem redução), seleção explícita de 30/60 fps e gravação 1080p60 real quando o sensor suporta, pausa no timelapse e modularização ampliada do ViewModel.

Novidades v1.6.0: RAW/DNG real, timelapse 1s/2s/5s, HEVC por transcodificação local, comandos de voz, HDR+/Noite multi-quadro, Estúdio com LUT/curvas/geometria/histórico, galeria interna, onboarding e 35 dicas Pro.

- Captura 4:3 full-res + crop 16:9, zoom 0.6× real na ultra-wide traseira, Retrato ML Kit com fallback seguro, fila de rajada.
- Auto IA com histerese e dicas em PT-BR; EXIF preservado e descrição com estilo/cena/nota.
- HDR+ e Noite multi-frame (3 quadros), guarda térmica, preview AGSL (Android 13+), zebra e foco peaking.
- Vídeo até 1080p@60fps quando suportado, OIS/EIS/Off, bitrate dinâmico, mudo, VU meter, snapshot e pausa segura.
- Estúdio: split toning, curva de tons, HSL, rotação 90°, Undo/Redo (25), copiar/colar receita, pinch zoom, colagem antes/depois e exportação.
- Galeria interna, atalhos, TileService, backup/importação de favoritos, previsão Golden/Blue Hour e limpeza de cache.

## Build

Requisitos: JDK 17, Android SDK 35 e Gradle 8.7+ (o CI usa Gradle 8.8 via `setup-gradle`).

```bash
gradle :app:testDebugUnitTest
gradle :app:assembleDebug
gradle :app:assembleRelease
```

Release assinada usa `RELEASE_KEYSTORE_PATH`, `RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS` e `RELEASE_KEY_PASSWORD`; sem secrets cai na chave de debug.

## Saída

- Debug: `app/build/outputs/apk/debug/app-debug.apk`
- Release: `app/build/outputs/apk/release/app-release.apk` (ABI `arm64-v8a`)
