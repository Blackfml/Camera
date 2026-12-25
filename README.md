# camera (Android)

Aplicativo nativo Android de câmera inteligente e assistente de fotografia desenvolvido especialmente para extrair o máximo de qualidade do **Redmi Note 13 Pro 4G (MediaTek Helio G99-Ultra / Sensor 200MP ISOCELL HP3 com OIS)**, com dicas profissionais em tempo real inspiradas no estilo didático do Fabiano Martins / Editaí.

## 📥 Downloads diretos (APKs prontos)

- **[camera-v1.4.0-debug.apk (55 MB)](https://github.com/Blackfml/Camera/raw/main/releases/camera-v1.4.0-debug.apk)** — **mais recente**: **0.6× ultra-wide real na traseira** e **0.6× grande angular na frontal**.
- **[camera-release.apk (Recomendado)](https://github.com/Blackfml/Camera/releases/latest/download/camera-release.apk)** — versão otimizada com R8, gerada automaticamente pelo GitHub Actions na release mais recente.
- **[camera-v1.3.0-debug.apk (55 MB)](https://github.com/Blackfml/Camera/raw/main/releases/camera-v1.3.0-debug.apk)** — versão anterior com Retrato FX, rajada sem travar e Estúdio 5 versões Auto IA.

## ✨ Novidades da v1.4

- **Zoom 0.6× na câmera traseira (ultra-wide real)**: o app detecta a lente ultra-wide de 8 MP (120°) via Camera2 e troca automaticamente para ela ao tocar em `0.6×`, com chips `0.6 / 1 / 2 / 4` e pinch-to-zoom contínuo. Ao voltar para `1×` ele rebinda para o sensor principal HP3 de 200 MP (com OIS e extensões OEM). Em vídeo e nos modos com extensão o 0.6× é seguro (sem OIS/efeitos incompatíveis na auxiliar).
- **Zoom 0.6× na câmera frontal (grande angular / wide selfie)**: como a frontal do Redmi Note 13 Pro 4G é uma lente única de 16 MP, o `0.6×` frontal ativa o enquadramento **Grande Angular** usando todo o campo 4:3 do sensor, com prévia expandida (letterbox) e em 16:9 salva o quadro 4:3 mais largo sem cortar as laterais. Quando o aparelho tiver uma lente frontal ultra-wide física, o app também passa a usá-la automaticamente.
- **Chip 0.6× automático**: aparece tanto na traseira quanto na frontal; o zoom mínimo lógico vira 0.6× e o máximo continua o do sensor principal. Troca de lente traseira/frontal reinicia em 1×.

## ✨ Novidades da v1.3

- **Modo Retrato com desfoque de fundo de verdade (FX 0–16)**: usa segmentação de pessoa do ML Kit (modelo embutido, 100% offline) para manter o sujeito nítido e aplicar bokeh suave no fundo, com fallback de elipse central. O nível **FX** vai de 0 (sem desfoque) a 16 (forte) e é ajustável direto no visor do modo `RETRATO` e no Estúdio (aba Detalhe).
- **Captura em sequência sem bloqueio**: depois de disparar, a foto é otimizada em segundo plano numa fila (até 12 capturas). Você pode tirar a próxima foto imediatamente; a pill no topo mostra `Otimizando N fotos…` sem bloquear o visor nem o obturador.
- **Resolução máxima de verdade**: a captura agora usa sempre 4:3 na maior resolução disponível do sensor e recorta para a proporção escolhida (16:9, 1:1 etc.) no processamento — acabando com as fotos 16:9 limitadas a 3,7 MP.
- **Noite e baixa luz melhores**: nova redução de ruído adaptativa (denoise edge-aware que preserva bordas), receita `CLEAN_NIGHT` recalibrada e otimizações Camera2 no modo Noite (faixa de FPS mais estável, NR/EDGE/HOT_PIXEL em alta qualidade).
- **Correção do Endireitar/Auto-Level**: o rotate agora recorta o maior retângulo inscrito na mesma proporção — nunca mais bordas pretas ou imagem torta salva pelo autosave do Estúdio.
- **Estúdio turbinado**: preview maior com modo **tela cheia**, avaliação compacta expansível, **5 versões Auto IA** com miniaturas (`Natural`, `Viva`, `Quente`, `Fria`, `Noturna`), chips de balanço de branco, sliders de **Reduzir ruído** e **FX Retrato**.
- **Qualidade das fotos reais revisada**: com base em fotos capturadas no Redmi Note 13 Pro 4G, Auto IA ficou mais natural em baixa luz, preserva o gato preto sem esmagar sombras e evita aspecto pálido/artificial.

## ✨ Novidades da v1.2

- **Modo Vídeo em alta qualidade**: novo modo `VÍDEO` no seletor de modos, gravando com `Recorder`/Camera2 em **4K, Full HD ou HD** conforme o suporte do aparelho, com taxa de bits elevada (até 40 Mbps em 4K / 20 Mbps em 1080p), estabilização eletrônica + OIS, foco contínuo, gravação com áudio (microfone) e lanterna/Flash como tocha na câmera traseira.
  - Botão de gravação vermelho (círculo → quadrado), pill **REC** com tempo decorrido, **pausa/retomada**, seletor de qualidade e chips de status.
  - Vídeos salvos em `Filmes/camera`; miniatura atualizada no canto e toque abre o player.
  - Troca de modo, lente, qualidade e ajustes ficam bloqueados durante a gravação para não corromper o arquivo.
- **Fotos com Camera2 API turbinada**: mantém as extensões OEM (HDR/Noite/Bokeh) e adiciona opções Camera2 de captura de alta qualidade (OIS, AF contínuo, HOT_PIXEL/EDGE/NOISE_REDUCTION/ABERRATION em alta qualidade, anti-banding automático) com **JPEG 100%** por padrão.
- **Auto IA natural**: o pós-processamento agora é bem mais conservador — menos contraste, vibrância, claridade, dehaze e nitidez, correção de branco mais suave e unsharp sem halos, evitando o visual “artificial/HDR” e preservando tons de pele e cores reais.

## ✨ Novidades da v1.1

- **Preview em tela cheia (v1.1.1)**: o viewfinder agora ocupa toda a tela atrás dos controles, com degradês no topo e na base para leitura — muito maior que a janela 4:3 anterior. O deck inferior também ficou mais compacto.
- **Auto IA por cena de verdade**: a receita é recalibrada na cena real da foto capturada (pouca luz, contra-luz, sol forte, paisagem, comida, retrato, lente embaçada), com correção de exposição, balanço de branco, dehaze, claridade, saturação/vibrância, proteção de tons de pele e recuperação de realces.
- **Prévia ao vivo do Auto IA no visor**: tinta sutil de cor em tempo real + chip no HUD mostrando a cena detectada e os ajustes previstos (ex.: `Auto IA · Paisagem · −Névoa`).
- **Estúdio honesto (Antes × Depois)**: o "Antes" é o original real da captura (não a foto já processada) e o botão **Auto IA** liga/desliga o efeito de verdade.
- **Salvamento automático no Estúdio**: pare de ajustar e a foto é salva sozinha em `Pictures/camera` (sobrescreve a captura do app ou atualiza um único arquivo `IA` para fotos importadas). O botão **Salvar Cópia** continua disponível para gerar uma cópia extra.
- **Novos recursos**: Auto-Level na captura e no Estúdio, espelho para selfie frontal, assinatura estilo câmera premium, comandos rápidos por IA (Pele natural, Cinema, Comida, Céu azul, Verde vivo), favoritos, guias de pose/enquadramento, HSL seletivo, sliders de Claridade/Dehaze e modo de voz (TTS em pt-BR).


## Principais Recursos

- **Assistente de Dicas ao Vivo (Coach Pro)**
  - Analisa a cena a ~4 fps (zero peso no Helio G99) usando `YUV_420_888` + detecção de rostos do ISP + acelerômetro.
  - Detecta contra-luz, céu estourando, pouca luz/tremor, horizonte inclinado, lente com gordura, paisagem, retratos e comida/tons quentes.
  - Pill discreta no topo do visor + cartão expansível com botão de **1 toque para aplicar o ajuste sugerido**.

- **Motor Inteligente G99 (Exposição, Cor, Saturação & Nitidez)**
  - **Exposição Automática Inteligente (EV)** que protege realces no céu e abre sombras em contra-luz.
  - Pipeline pós-foto local ultrarrápido com LUT tonal, recuperação de realces, abertura de sombras, **vibrância que protege tons de pele**, ajuste sutil de temperatura, **Unsharp Mask anti-halo**, vinheta e grão 35mm.
  - Preserva metadados EXIF originais e salva em `Pictures/camera` com qualidade JPEG 92/98/100% (padrão 100%).
  - Captura via **Camera2 API** (Camera2Interop): OIS, foco contínuo, alta qualidade de nitidez/redução de ruído/aberração e pixels quentes.

- **Modo Vídeo em Alta Qualidade**
  - Grava em **4K / Full HD / HD** (conforme suporte do aparelho) com taxa de bits elevada, OIS + estabilização eletrônica, foco contínuo e áudio do microfone.
  - Pausa/retomada, seletor de qualidade, tocha (flash ON) e indicador REC com cronômetro.
  - Arquivos salvos em `Filmes/camera` e miniatura com atalho para reprodução.

- **Guias de Enquadramento & Nível Eletrônico**
  - Grade 3×3 (Regra dos Terços), Proporção Áurea (espiral), Simetria, Silhueta de Retrato e Mesa / Comida (com nível bolha 90° flat-lay!).
  - Histograma de luminância ao vivo opcional.

- **Perfis Prontos & Modo Manual Pro**
  - 8 estilos calibrados: `Auto IA`, `Natural`, `Retrato`, `Paisagem`, `Noite`, `Comida`, `Filme 35mm` e `P&B Pro`.
  - Controles Camera2: `EV`, `ISO`, `Velocidade do Obturador`, `Balanço de Branco`, `AE/AF Lock` (toque longo) e zoom `0.6× / 1× / 2× / 4×`.
  - Suporte automático a extensões OEM (`HDR`, `Noite`, `Bokeh`) e `OIS` quando expostos pelo HyperOS.

- **Estúdio Pós-Foto (Antes & Depois)**
  - Slider interativo Antes/Depois arrastando sobre a foto — com o "Antes" sendo o original real da captura.
  - **Avaliação da Foto (0–100)** com pontos fortes, sugestões práticas e botão **Auto IA** (liga/desliga com efeito real).
  - **Salvamento automático** em `Pictures/camera` após cada ajuste, além do botão **Salvar Cópia**.
  - Ajustes completos: exposição, contraste, realces, sombras, temperatura, tint, saturação, vibrância, claridade, dehaze, nitidez, vinheta, grão e HSL seletivo (cor, saturação e luminância).
  - Importação de qualquer foto da galeria + compartilhamento direto.

- **Guia de Dicas Pro**
  - Biblioteca em português com busca e filtros, incluindo seção exclusiva **Redmi Note 13 Pro 4G** (como usar 2× lossless, evitar a macro 2MP, aproveitar o OIS à noite, etc.) e botão **"Testar na Câmera"**.

- **Diagnóstico do Hardware**
  - Em Configurações, exibe em tempo real o nível Camera2 API, suporte a OIS, RAW/DNG, controle manual ISO/velocidade, resoluções JPEG máximas e lentes detectadas no aparelho.

## Compilar o APK

```bash
cd camera-app
gradle assembleDebug
```

O APK final será gerado em:
`app/build/outputs/apk/debug/app-debug.apk`
