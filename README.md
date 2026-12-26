# camera

Câmera Android (Compose + CameraX) para o Redmi Note 13 Pro 4G, com foco em controle manual, Auto IA local, Estúdio de edição e modo Vídeo.

## Versão atual: v1.7.0 (versionCode 11)

Novidades v1.7.0: HDR+ com bracketing real de ±1 EV, alinhamento e supressão de ghosting em HDR+/Noite, Light Trails computacional em rajada alinhada, vídeo com OIS/EIS/Off e microfone externo, zebra/foco peaking baseados nos pixels reais, preview AGSL com fallback, atalhos e deep links, galeria com confirmação de exclusão compatível com Android 8+, dicas com checklist de prática, alvos de toque ampliados e remoção de emojis da interface.

Novidades v1.6.2: zoom 0.6× traseiro robusto, selfies frontais em resolução máxima, 30/60 fps com 1080p60 real quando o sensor suporta e pausa no timelapse.

- Captura 4:3 full-res + crop 16:9, zoom 0.6× real na ultra-wide traseira, Retrato ML Kit com fallback seguro e fila de rajada.
- Auto IA com histerese e dicas em PT-BR; EXIF preservado (sem metadado de espaço de cor divergente em P3) e descrição com estilo/cena/nota.
- HDR+/Noite multi-quadro alinhados, contagem de rostos preservada da análise ao vivo, Light Trails 2s/4s/8s com sensor no limite + empilhamento local, guarda térmica.
- Vídeo até 1080p@60fps quando suportado, OIS/EIS/Off, microfone externo, trava AE/AF, bitrate dinâmico, mudo, VU meter, snapshot e pausa segura.
- Zebra e foco peaking espaciais gerados pelo `FrameAnalyzer`; preview AGSL (Android 13+) com gradiente de fallback.
- Estúdio: split toning, curva de tons, HSL, geometria com rotação/snap, Undo/Redo (25), receitas favoritas, pinch zoom, colagem antes/depois e exportação.
- Galeria interna com filtros, favoritos, confirmação de exclusão (MediaStore API 30+ e fallback 26–29), atalhos, TileService, deep links `cameraapp://open/...`, botão físico de câmera e backup/importação de favoritos.
- Dicas Pro com ícones por categoria e checklist de prática persistente; previsão Golden/Blue Hour com localização e timezone do aparelho.

## Build

Requisitos: JDK 17, Android SDK 35 e Gradle 8.7+ (o CI usa Gradle 8.8 via `setup-gradle`).

```bash
gradle :app:testDebugUnitTest
gradle :app:assembleDebug
gradle :app:assembleRelease
```

Release assinada usa `RELEASE_KEYSTORE_PATH`, `RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS` e `RELEASE_KEY_PASSWORD`; sem secrets cai na chave de debug.

Validação: `gradle :app:testDebugUnitTest --offline` cobre Auto EV, normalização de FPS, perfis de cor, geometria, LUT e alinhamento de quadros. Recursos dependentes de hardware (1080p60, OIS/EIS, RAW, microfone externo, thermal e Light Trails no limite do sensor) precisam ser conferidos em aparelho físico; a fusão e o fallback de overlay são testados localmente.

## Saída

- Debug: `app/build/outputs/apk/debug/app-debug.apk`
- Release: `app/build/outputs/apk/release/app-release.apk` (ABI `arm64-v8a`)
