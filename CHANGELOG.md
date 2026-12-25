# Changelog

## v1.6.1 (versionCode 9)

### Arquitetura e desempenho
- `CameraViewModel` modularizado em `CameraViewModelStudio.kt`, `CameraViewModelVideo.kt` e `CameraViewModelCapture.kt` (de ~2.537 para ~1.030 linhas no núcleo).
- Análise ao vivo separada em `liveAnalysis: StateFlow<LiveAnalysis>`; UI do visor deixa de recompor o estado inteiro em cada frame.

### Interface
- Configurações reorganizadas em 4 abas: Câmera, Vídeo, Captura e Sistema.
- Galeria com skeleton de carregamento, estado vazio ilustrado e ação "Abrir Câmera".
- Dicas com ilustrações por categoria.

### Cor e qualidade
- Perfil de cor selecionável: sRGB ou Display P3, aplicado na captura e na exportação do Estúdio.
- Novos testes unitários para Auto EV suave, compensação de exposição, perfis de cor e geometria.

### Entrega
- Assinatura release com keystore próprio configurada via secrets (`RELEASE_KEYSTORE_BASE64` etc.).
- Histórico Git limpo de APKs antigos.

## v1.6.0 (versionCode 8)

### Captura e processamento
- HDR+ e Modo Noite multi-frame (3 quadros) com fusão local.
- Retrato ML Kit com cache LRU, timeout e fallback seguro sem rosto.
- EXIF completo preservado, descrição com estilo/cena/nota, GPS opcional (quando permitido).
- Longa exposição via controle manual (ISO baixo + shutter do sensor).
- RAW/DNG real via CameraX 1.5.3 (saída JPEG + DNG em Pictures/camera/RAW) quando o hardware expõe RAW.
- ThermalGuard para 60fps/4K, limpeza de cache, retry de encerramento seguro de vídeo e reconexão de câmera com backoff exponencial.

### Vídeo
- 1080p@60fps quando suportado, bitrate dinâmico, OIS+EIS/OIS/Off, AF contínuo de vídeo.
- Mudo, VU meter, microfone externo, snapshot durante gravação, pausa/retomada e parada segura.
- HEVC/H.265 real: após gravar em H.264, o vídeo é transcodificado para H.265 no aparelho (MediaCodec + MediaMuxer), com áudio copiado sem recodificar.
- Timelapse real: captura automática a cada 1s/2s/5s e codificação H.264 720p via MediaCodec/MediaMuxer.

### Estúdio
- Split toning e curva de tons aplicados no pipeline.
- LUT `.cube` (1D/3D até 64), histograma RGB/EXIF, geometria (rotação, crop, keystone, espelho).
- Undo/Redo (25), copiar/colar receita, pinch zoom, colagem Antes/Depois e exportação 1:1/4:5/9:16.
- Auto-save com Mutex/debounce e preservação de EXIF.

### Interface, organização e extras
- Galeria interna com filtros, badges e exclusão via MediaStore.
- Atalhos, TileService, zebra, focus peaking, preview AGSL, gestos e Golden/Blue Hour.
- Captura mãos livres por palmas e comandos de voz pt-BR ("foto", "trocar câmera", "vídeo", "parar").
- Onboarding em 3 cards, botão "Copiar Diagnóstico" e fluxo de permissão de localização sob demanda.
- 35 dicas Pro, backup/importação JSON de favoritos, previsão solar offline.
- ABI `arm64-v8a`, R8/shrink, release assinada via secrets ou debug fallback.
- Workflow CI com testes, debug/release, SHA256SUMS e anexo em tag.
- Testes JUnit para RecipeHistory, CubeLutParser, geometria, previsão solar e histerese.
- CameraX 1.5.3 e AGP 8.6.1 (com override local de aapt2 no Termux).
