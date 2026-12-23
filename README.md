# camera (Android)

Aplicativo nativo Android de câmera inteligente e assistente de fotografia desenvolvido especialmente para extrair o máximo de qualidade do **Redmi Note 13 Pro 4G (MediaTek Helio G99-Ultra / Sensor 200MP ISOCELL HP3 com OIS)**, com dicas profissionais em tempo real inspiradas no estilo didático do Fabiano Martins / Editaí.

## 📥 Downloads diretos (APKs prontos)

- **[camera-v1.0.0-release.apk (2,2 MB — Recomendado)](https://github.com/Blackfml/Camera/raw/main/releases/camera-v1.0.0-release.apk)** — versão otimizada com R8 e redução de recursos (mais leve e rápida no Helio G99).
- **[camera-v1.0.0-debug-18mb.apk (18 MB)](https://github.com/Blackfml/Camera/raw/main/releases/camera-v1.0.0-debug-18mb.apk)** — versão debug completa (sem minificação R8).


## Principais Recursos

- **Assistente de Dicas ao Vivo (Coach Pro)**
  - Analisa a cena a ~4 fps (zero peso no Helio G99) usando `YUV_420_888` + detecção de rostos do ISP + acelerômetro.
  - Detecta contra-luz, céu estourando, pouca luz/tremor, horizonte inclinado, lente com gordura, paisagem, retratos e comida/tons quentes.
  - Pill discreta no topo do visor + cartão expansível com botão de **1 toque para aplicar o ajuste sugerido**.

- **Motor Inteligente G99 (Exposição, Cor, Saturação & Nitidez)**
  - **Exposição Automática Inteligente (EV)** que protege realces no céu e abre sombras em contra-luz.
  - Pipeline pós-foto local ultrarrápido com LUT tonal, recuperação de realces, abertura de sombras, **vibrância que protege tons de pele**, ajuste sutil de temperatura, **Unsharp Mask anti-halo**, vinheta e grão 35mm.
  - Preserva metadados EXIF originais e salva em `Pictures/camera` com qualidade JPEG 92/98/100%.

- **Guias de Enquadramento & Nível Eletrônico**
  - Grade 3×3 (Regra dos Terços), Proporção Áurea (espiral), Simetria, Silhueta de Retrato e Mesa / Comida (com nível bolha 90° flat-lay!).
  - Histograma de luminância ao vivo opcional.

- **Perfis Prontos & Modo Manual Pro**
  - 8 estilos calibrados: `Auto IA`, `Natural`, `Retrato`, `Paisagem`, `Noite`, `Comida`, `Filme 35mm` e `P&B Pro`.
  - Controles Camera2: `EV`, `ISO`, `Velocidade do Obturador`, `Balanço de Branco`, `AE/AF Lock` (toque longo) e zoom `0.6× / 1× / 2× / 4×`.
  - Suporte automático a extensões OEM (`HDR`, `Noite`, `Bokeh`) e `OIS` quando expostos pelo HyperOS.

- **Estúdio Pós-Foto (Antes & Depois)**
  - Slider interativo Antes/Depois arrastando sobre a foto.
  - **Avaliação da Foto (0–100)** com pontos fortes, sugestões práticas e botão **Melhorar (1 toque)**.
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
