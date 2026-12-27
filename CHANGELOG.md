# Changelog

## v1.8.0 (versionCode 12)

### Modo FIP
- Novo modo `FIP` com perfil Camera2 FAST, zoom 1×, bracketing assimétrico `0 / -1,5 / +0,7 EV` condicional (viés de realces em backlight/sol forte), restauração de EV e AE convergente com timeout de 350 ms.
- Pipeline computacional local `FipEngine`: alinhamento em dois estágios, fusão linear com supressão de ghosting, LTM local 1/8, shoulder fílmico, LUT gamma, proteção de pele/céu/verdes, denoise/sharpen por ISO, clarity e grain determinístico.
- Quatro estilos (Padrão, Contraste, Quente, Frio) com receita de preview própria, barra `FipStyleBar`, badge/pill de processamento e bloqueio de presets/EV manual no modo FIP.
- Ultra HDR (API 34+) com detecção de capability e fallback automático para JPEG de alta qualidade; original preservado e fila `pendingFipCaptures` para capturas consecutivas.
- 10 testes JVM para bracketing, ISO, estilos, curvas tonais, máscara de pele e alinhamento; perfil de cor P3 mantido como opção após o processamento.

### Resolução e diagnóstico
- `DeviceInspector` coleta JPEG padrão, high-resolution, `SCALER_STREAM_CONFIGURATION_MAP_MAXIMUM_RESOLUTION`, RAW/RAW máximo, pixel array, UHR, `CONTROL_ZOOM_RATIO_RANGE`, câmeras físicas declaradas e IDs auxiliares; a resolução máxima real (12.5 MP / 4080×3060 no Redmi Note 13 Pro) aparece em Configurações e no texto copiado.
- `ImageCapture` usa resolução 4:3 máxima com `PREFER_HIGHER_RESOLUTION_OVER_CAPTURE_RATE`; captura/descrição do MediaStore guarda a resolução efetiva, e a Galeria e o Estúdio exibem `MP • largura×altura`.
- Galeria consulta `WIDTH`/`HEIGHT` do MediaStore e mostra a resolução real em cada miniatura; Estúdio lê a resolução original da fonte antes do downscale de preview.

### Ultra-wide e câmeras físicas
- IDs de ultra-wide são validados contra as câmeras acessíveis do CameraX; câmeras físicas não lógicas usam `setPhysicalCameraId` em Preview, ImageCapture, ImageAnalysis e VideoCapture, e candidatas bloqueadas/não expostas ficam registradas no diagnóstico.
- Removido o falso 0.6× frontal por software (`FIT_CENTER`/crop 16:9 ignorado); zoom mínimo nativo ou 0.6× só aparece quando há lente wide acessível. Seletor de zoom perdeu o texto duplicado e ganhou pills `0.6×/1×/2×/4×`.

### Rostos e foco
- Estatísticas Camera2 `STATISTICS_FACE_DETECT_MODE_SIMPLE` habilitadas quando suportadas, com callback por sessão, geração de bind para descartar resultados antigos, mapeamento por crop/active array/orientação/espelho/FILL_CENTER e EMA no ViewModel.
- Overlay de rostos no visor, auto-foco e AE no rosto principal com throttle de 1,6 s/respeito a travas/manual/captura, e novos toggles de Configurações para rastreamento e auto-foco facial.
- Correção do `FocusReticle`/`FocusEvSlider`: offset em dp, slider vertical ao lado do retângulo (invertendo na borda direita), ícone de sol, thumb contínuo e drag em dp com acumulação de terços de EV.

### Exposição, Auto EV e captura
- `applyManualSettings` aplica AE/AWB/EV juntos via `CaptureRequestOptions`; após captura, zoom, bind, cancelamento de foco ou auto-cancel de 4 s os controles são reaplicados. Bracketing HDR+/Noite usa `applyExposureCompensationAndCapture` atômico.
- Auto EV usa EMA de `LiveAnalysis`, histerese e um override manual que impede sobrescrita; double-tap no indicador EV (ou reset) volta ao automático.
- Receita `AUTO_AI` congelada no shutter é usada no pós-processamento; preview também congela durante captura/processamento.

### Interface e preview
- `PreviewView` recebe `RenderEffect` real: RuntimeShader AGSL no Android 13+ e ColorMatrix no Android 12/12L; removidos os overlays translúcidos que simulavam cor.
- Barra superior com pills translúcidos compactos, Golden Hour reposicionado para não colidir com Coach/gravação, deck inferior com gradiente mais leve, ferramentas roláveis em todos os modos e sem botão Galeria duplicado.
- Badge Auto IA/chip de vídeo reposicionados em relação ao zoom, toque no visor fecha painéis abertos, `enableEdgeToEdge` com barras escuras/transparentes e textos de ferramentas em linha única.

### Testes
- Novos testes para o rótulo de resolução real, FIP (10), alinhamento/processamento, vídeo, periféricos e casos inválidos; suíte JVM com 42 testes mantida.

## v1.7.0 (versionCode 11)

### Captura e processamento
- HDR+ com bracketing real de exposição (±1 EV usando o passo de EV informado pela câmera) aplicado antes de cada captura; fusão Mertens com estimativa/compensação de translação entre quadros.
- Modo Noite também alinha os quadros e reduz ghosting ponderando pixels que diferem do quadro de referência.
- Light Trails 2s/4s/8s usa o shutter máximo do sensor com ISO mínimo e empilhamento computacional em rajada alinhada (máximo luminoso por pixel, sessão de memória limitada); respeita a duração e encerra com segurança em erro.
- Contagem de rostos da análise ao vivo passa a alimentar a análise da foto processada; limpeza dos arquivos temporários extras e reciclagem correta de bitmaps intermediários.
- EXIF deixa de propagar `ColorSpace` divergente ao exportar em Display P3.

### Vídeo e câmera
- Estabilização por modos OIS+EIS, só OIS, só EIS e desligada; microfone externo roteado com comunicação/sco; trava AE/AF/AWB.
- Timelapse encerra e codifica ao pausar o app; ThermalGuard monitora a cada 5 s e interrompe 60fps/4K em carga alta com downgrade para 30fps/FHD.
- Retry único de gravação em erros recuperáveis do encoder/câmera; liberação completa de jobs, áudio e callbacks no `onCleared`.
- Gesto do visor unificado: pinch zoom, arraste horizontal para trocar modo, toque para focar, toque duplo para trocar lente e toque longo para travar foco sem conflito entre detectores.
- Coach HUD dispensável, fileira de zoom com valor atual/labels fixos, modo mãos-livres e alvos de toque de 44dp; interface sem emojis.

### Sistema e plataforma
- Atalhos dinâmicos/estáticos para câmera, vídeo, galeria, estúdio e dicas; deep links `cameraapp://open/...`; `CameraButtonReceiver` para botão físico de câmera; `CameraTileService` com fallback de API para Android 8–13.
- `onNewIntent`, `BackHandler` e `singleTop`; `READ_MEDIA_VIDEO` em Android 13+; teclas de câmera/volume disparam o shutter sem repetição.
- Galeria: confirmação antes de excluir, `MediaStore.createDeleteRequest` apenas em API 30+ e exclusão direta em API 26–29, com alvos de toque ampliados e estado vazio ilustrado.
- Previsão Golden/Blue Hour usa localização do aparelho quando permitida, com timezone local e fallback para São Paulo, atualizada a cada 60 s.
- Zebra e foco peaking agora usam máscaras espaciais reais do `FrameAnalyzer` (YUV) reposicionadas para o enquadramento FILL_CENTER; preview AGSL ganha fallback em Canvas quando indisponível.

### Dicas e tema
- Checkpoint persistente de dicas praticadas ("Checklist de prática X de 37") com ação de limpar.
- Categorias de dicas com ícones vetoriais; tokens de shapes/typography no `CameraTheme`.

### Testes
- Novos testes JVM para normalização de FPS e recuperação de translação do alinhador de quadros, incluindo cena plana sem deslocamento espúrio.

## v1.6.2 (versionCode 10)

### Correções
- Zoom 0.6× traseiro: detecção de câmera ultra-wide ampliada (IDs físicos, IDs ocultos 1–10/20–29, resolução mínima flexível e fallback pelo DeviceInspector), exibindo o seletor 0.6× na traseira como já ocorria na frontal.
- Selfie frontal: removido o limite de 4200 px que reduzia fotos de 16 MP (4608×3456) para ~4 MP; processamento agora preserva até 4800 px no maior lado.
- 1080p@60fps: detecção de FPS unificada entre todas as câmeras do sensor, com fallback por `CamcorderProfile`, encoder e modelo; taxa de quadros forçada via `CONTROL_AE_TARGET_FPS_RANGE` e `VideoCapture.setTargetFrameRate`, com retorno seguro para 30fps se o HAL recusar.
- Configurações → Vídeo agora exibe chips explícitos de FPS (30/60) além do botão no visor.

### Melhorias
- Timelapse com pausa/retomada e duração correta descontando o tempo pausado; comandos de voz permanecem ativos durante timelapse.
- `CameraViewModel` dividido também em `CameraViewModelSystem.kt` (sensores, mãos livres, TTS) e `CameraViewModelActions.kt` (navegação, favoritos, toasts, háptica), e `analysis` removido de `CameraUiState` (fluxo exclusivo `liveAnalysis`).
- Comandos de voz mais seguros: não trocam lente durante gravação e orientam o usuário em vez de ignorar comandos.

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
