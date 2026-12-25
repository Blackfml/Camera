# Changelog

## v1.6.0 (versionCode 8)

### Captura e processamento
- HDR+ e Modo Noite multi-frame (3 quadros) com fusão local.
- Retrato ML Kit com cache LRU, timeout e fallback seguro sem rosto.
- EXIF completo preservado, descrição com estilo/cena/nota, GPS opcional (quando permitido).
- Longa exposição via controle manual (ISO baixo + shutter do sensor).
- ThermalGuard para 60fps/4K, limpeza de cache e retry de encerramento seguro de vídeo.

### Vídeo
- 1080p@60fps quando suportado, bitrate dinâmico, OIS+EIS/OIS/Off, AF contínuo de vídeo.
- Mudo, VU meter, microfone externo, snapshot durante gravação, pausa/retomada e parada segura.
- HEVC detectado e preferência salva; gravação nativa H.265 depende do suporte do CameraX/encoder.

### Estúdio
- Split toning e curva de tons aplicados no pipeline.
- LUT `.cube` (1D/3D até 64), histograma RGB/EXIF, geometria (rotação, crop, keystone, espelho).
- Undo/Redo (25), copiar/colar receita, pinch zoom, colagem Antes/Depois e exportação 1:1/4:5/9:16.
- Auto-save com Mutex/debounce e preservação de EXIF.

### Interface, organização e extras
- Galeria interna com filtros, badges e exclusão via MediaStore.
- Atalhos, TileService, zebra, focus peaking, preview AGSL, gestos e Golden/Blue Hour.
- 35 dicas Pro, backup/importação JSON de favoritos, previsão solar offline.
- ABI `arm64-v8a`, R8/shrink, release assinada via secrets ou debug fallback.
- Workflow CI com testes, debug/release, SHA256SUMS e anexo em tag.
- Testes JUnit para RecipeHistory, CubeLutParser, geometria, previsão solar e histerese.
