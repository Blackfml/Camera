# camera

Câmera Android (Compose + CameraX) para o Redmi Note 13 Pro 4G, com foco em controle manual, Auto IA local, Estúdio de edição e modo Vídeo.

## Versão atual: v1.9.2 (versionCode 18)

Novidades v1.9.2: atualização in-app via GitHub Releases — o app verifica automaticamente a cada 6h (e pelo botão em Configurações › Sistema › Atualizações) se há uma release mais nova, mostra uma tela com as novidades e o botão **Atualizar**, baixa o APK com progresso, confere SHA-256 e assinatura antes de abrir a tela de instalação do Android (com fluxo de permissão para instalar apps desconhecidos). O workflow de release agora publica também o `update.json` usado pelo atualizador.

Novidades v1.9.1: integra a v1.8.3 (modo FOTO padrão com ZSL quando suportado, biblioteca de presets/receitas com importação XMP e LUTs `.cube`, looks e histórico do Estúdio, temperatura Kelvin com CCM, melhorias do motor FIP) às Fases 1–3: vídeo até 1080p@60fps com preview limitado a 1080p e proteção térmica com histerese, correções de captura/MediaStore/timelapse/HEVC/RAW/EV/brackets, fidelidade e exportação full-res do Estúdio, e novo visual glow/3D com deck inferior reorganizado.

Novidades v1.8.0: novo modo FIP com bracketing assimétrico (0 / -1,5 / +0,7 EV), fusão computacional local, quatro estilos, preview dedicado e saída sRGB/Display P3; resolução real do sensor (12.5 MP / 4080×3060 no Redmi Note 13 Pro) diagnosticada e exibida na Galeria, Estúdio e exportação; ultra-wide validada como câmera física via Camera2, com remoção do falso 0.6× frontal e ocultação segura quando o HyperOS bloqueia; rastreamento de rostos Camera2 com auto-foco e overlay ao vivo; AE/AWB/EV reaplicados de forma atômica; Auto EV com histerese e override manual com double-tap para resetar; preview real com AGSL no Android 13+ e ColorMatrix RenderEffect no Android 12/12L; nova barra superior em pills translúcidos, deck inferior mais leve, ferramentas roláveis, zoom/badges sem colisão e controle EV vertical corrigido.

Novidades v1.7.0: HDR+ com bracketing real de ±1 EV, alinhamento e supressão de ghosting em HDR+/Noite, Light Trails computacional em rajada alinhada, vídeo com OIS/EIS/Off e microfone externo, zebra/foco peaking baseados nos pixels reais, atalhos e deep links, galeria com confirmação de exclusão compatível com Android 8+, dicas com checklist de prática, alvos de toque ampliados e remoção de emojis da interface.

- **Modo FOTO** (padrão) com captura direta sem realce automático de IA e ZSL/`PhotoCapturePolicy` (perfis de latência quando o hardware suporta); Auto IA, FIP, Noite/Light Trails e Vídeo ficam nos modos próprios.
- Captura 4:3 full-res + crop 16:9, ultra-wide física validada pelo CameraX, Retrato ML Kit com fallback seguro e fila de rajada.
- Auto IA com histerese e dicas em PT-BR; EXIF preservado (sem metadado de espaço de cor divergente em P3) e descrição com estilo/cena/nota/resolução.
- Modo FIP com motor próprio (`FipEngine`): alinhamento em dois estágios, fusão linear anti-ghosting, LTM local, shoulder fílmico, WB estável, máscara de pele, denoise/sharpen por ISO e estilos Padrão/Contraste/Quente/Frio; Ultra HDR (API 34+) com fallback automático para JPEG.
- HDR+/Noite multi-quadro alinhados, contagem de rostos preservada da análise ao vivo, Light Trails 2s/4s/8s com sensor no limite + empilhamento local, guarda térmica.
- Vídeo até 1080p@60fps quando suportado (faixa fixa de FPS, EIS desligado em ≥60fps, preview ≤1080p), OIS/EIS/Off, microfone externo, trava AE/AF, bitrate dinâmico, mudo, VU meter, snapshot e pausa segura.
- Presets: salve receitas da câmera e do Estúdio, renomeie, exclua, aplique, importe presets `.xmp` e LUTs `.cube` e faça backup/restauração em JSON; nomes únicos e validação de JSON.
- Zebra e foco peaking espaciais gerados pelo `FrameAnalyzer`; preview real com AGSL (Android 13+) e fallback ColorMatrix RenderEffect (Android 12/12L).
- Rostos Camera2 (SIMPLE) com overlay, auto-foco com throttle e controles para desligar rastreamento ou AF facial nas Configurações.
- Controle manual: temperatura de cor Kelvin com CCM, EV combinado (inclui ultra-wide via CameraX), RAW por lente com fallback, locks 3A, bracket HDR real e reset manual por modo.
- Estúdio: split toning, curva de tons, HSL, geometria com rotação/snap, looks, histórico por snapshots, LUTs CUBE/XMP com intensidade, Undo/Redo, receitas favoritas, pinch zoom, colagem antes/depois e exportação full-res com EXIF/GPS (sem auto-save destrutivo).
- Galeria interna com filtros, favoritos, confirmação de exclusão (MediaStore API 30+ e fallback 26–29), atalhos, TileService, deep links `cameraapp://open/...`, botão físico de câmera e backup/importação de presets.
- Dicas Pro com ícones por categoria e checklist de prática persistente; previsão Golden/Blue Hour com localização e timezone do aparelho.
- Diagnóstico de câmera detalhado em Configurações: resoluções JPEG padrão/high-res/máxima, RAW, pixel array, UHR, zoom mínimo, câmeras físicas e sondagem de IDs auxiliares.
- Atualização in-app: checagem de `releases/latest` do GitHub, comparação por `versionCode`, dispensa por versão, download em cache com progresso, verificação SHA-256/tamanho, validação de pacote/versão/assinatura do APK e instalação via FileProvider + `ACTION_VIEW` (com `REQUEST_INSTALL_PACKAGES`).

## Atualizações (in-app)

O app consulta `https://api.github.com/repos/Blackfml/Camera/releases/latest`, baixa o asset `update.json` da release e só oferece atualização quando `versionCode` é maior que o instalado. O `update.json` tem `versionCode`, `versionName`, `apk`, `sha256`, `size` e `notes`; o APK é baixado apenas de `https://github.com/Blackfml/Camera/releases/download/...`, com hash conferido antes de abrir o instalador. Versão dispensada fica registrada por `versionCode` (a checagem manual ignora a dispensa).

Para publicar uma atualização:

1. Suba `versionCode` e `versionName` em `app/build.gradle.kts` (ex.: 19 / `1.9.3`).
2. Gere o APK de release assinado com as variáveis `RELEASE_KEYSTORE_*` (precisa ser a mesma chave `CN=Blackfml` do app instalado).
3. Gere o manifesto e publique a release:

```bash
mkdir -p dist
cp app/build/outputs/apk/release/app-release.apk dist/camera-release.apk
python3 scripts/generate_update_json.py --apk dist/camera-release.apk --out dist/update.json \
  --version-code 19 --version-name 1.9.3 --apk-name camera-release.apk --notes "- Novidades..."
cd dist && sha256sum camera-release.apk > SHA256SUMS.txt && cd ..
gh release create v1.9.3 --title "v1.9.3" --notes "Novidades da v1.9.3" \
  dist/camera-release.apk dist/update.json dist/SHA256SUMS.txt
```

Alternativamente, faça push da tag `v1.9.3` para o workflow `Build, Test & Release` gerar `dist/*` (incluindo `update.json` e `camera-release.apk`) e anexar à release automaticamente — desde que os secrets `RELEASE_KEYSTORE_BASE64`, `RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS` e `RELEASE_KEY_PASSWORD` estejam configurados no repositório; sem eles o CI assina com a chave de debug e o APK não instala por cima do app release.

## Build

Requisitos: JDK 17, Android SDK 35 e Gradle 8.7+ (o CI usa Gradle 8.8 via `setup-gradle`).

```bash
gradle :app:testDebugUnitTest
gradle :app:assembleDebug
gradle :app:assembleRelease
```

Release assinada usa `RELEASE_KEYSTORE_PATH`, `RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS` e `RELEASE_KEY_PASSWORD`; sem secrets cai na chave de debug.

Validação: `gradle :app:testDebugUnitTest --offline` cobre 117 testes em 17 suítes (Auto EV, normalização de FPS, perfis de cor, geometria, LUT, alinhamento de quadros, política de ZSL/PhotoCapturePolicy, presets/LUTs, fidelidade do Estúdio, estados da UI, políticas de captura e parser do atualizador). Recursos dependentes de hardware (1080p60, ZSL, OIS/EIS, RAW, microfone externo, thermal e Light Trails no limite do sensor) e a instalação física da atualização precisam ser conferidos em aparelho físico; a fusão, os fallbacks e as regras puras são testados localmente.

## Saída

- Debug: `app/build/outputs/apk/debug/app-debug.apk`
- Release: `app/build/outputs/apk/release/app-release.apk` (ABI `arm64-v8a`)
