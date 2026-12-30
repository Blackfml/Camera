package br.com.camera.app.data

import br.com.camera.app.model.CameraMode
import br.com.camera.app.model.GridOverlayType
import br.com.camera.app.model.PhotoPreset
import br.com.camera.app.model.ProTipItem
import br.com.camera.app.model.TipCategory

object ProTipsLibrary {

    val allTips: List<ProTipItem> = listOf(
        // === REDMI NOTE 13 PRO 4G ===
        ProTipItem(
            id = "rn13_2x_magic",
            category = TipCategory.REDMI,
            title = "Use o zoom 2× para retratos e produtos",
            summary = "O sensor de 200MP permite recorte lossless em 2× que deixa o rosto sem distorção e o fundo mais bonito.",
            howTo = "Dê dois passos para trás e toque em 2×. Isso aproxima a perspectiva de uma lente 46mm profissional — rostos, comidas e objetos ficam muito mais naturais.",
            redmiNote = "No Redmi Note 13 Pro 4G, o 2× usa o sensor principal ISOCELL HP3 (f/1.65 + OIS) em vez de uma lente secundária fraca.",
            tryMode = CameraMode.PORTRAIT,
            tryGrid = GridOverlayType.PORTRAIT,
            tryPreset = PhotoPreset.PORTRAIT_WARM,
            tryZoom = 2f
        ),
        ProTipItem(
            id = "rn13_avoid_macro",
            category = TipCategory.REDMI,
            title = "Esqueça a lente macro 2MP — use 2× ou 4×",
            summary = "A câmera macro dedicada de 2MP perde cor e nitidez rápido. A principal com recorte entrega muito mais qualidade.",
            howTo = "Afaste o celular cerca de 18–25 cm do objeto, ative o zoom 2× ou 4× e toque para focar exatamente no detalhe principal.",
            redmiNote = "A lente principal tem abertura f/1.65 e sensor 1/1.4\" gigante comparado ao macro 2MP f/2.4.",
            tryMode = CameraMode.AUTO_PRO,
            tryPreset = PhotoPreset.AUTO_AI,
            tryZoom = 2f
        ),
        ProTipItem(
            id = "rn13_4_3_native",
            category = TipCategory.REDMI,
            title = "Fotografe sempre em 4:3 para qualidade máxima",
            summary = "O modo 16:9 apenas corta partes da foto em cima e embaixo, jogando megapixels fora.",
            howTo = "Deixe a proporção em 4:3 nas configurações. Se precisar postar em 16:9 ou Stories depois, você recorta escolhendo o melhor enquadramento!",
            redmiNote = "Aproveita 100% da área útil do sensor HP3."
        ),
        ProTipItem(
            id = "rn13_ois_night",
            category = TipCategory.REDMI,
            title = "Aproveite o OIS em fotos noturnas",
            summary = "Seu aparelho tem estabilização óptica física na câmera principal — mas a firmeza da mão faz diferença gigante.",
            howTo = "Segure o celular com as duas mãos, encoste os cotovelos nas costelas, prenda a respiração por 1 segundo e aperte o botão suavemente (ou use timer de 3s).",
            redmiNote = "Evite usar a ultra-wide (0.6×) à noite: ela não tem OIS e gera muito ruído.",
            tryMode = CameraMode.NIGHT,
            tryPreset = PhotoPreset.CLEAN_NIGHT,
            tryZoom = 1f
        ),
        ProTipItem(
            id = "rn13_clean_lens",
            category = TipCategory.REDMI,
            title = "Limpe a lente antes de cada foto",
            summary = "O motivo número 1 de fotos 'embaçadas' ou luzes estouradas com riscos à noite é gordura de dedo no vidro.",
            howTo = "Passe uma camiseta de algodão limpa suavemente sobre a lente grande de 200MP. A nitidez e o contraste voltam na hora!",
            redmiNote = "Módulos grandes acumulam marcas de dedo facilmente ao segurar o celular na horizontal."
        ),
        ProTipItem(
            id = "rn13_helio_hdr",
            category = TipCategory.REDMI,
            title = "Como evitar céu branco no Helio G99",
            summary = "Em dias ensolarados, baixar um pouco a exposição salva os detalhes do céu sem perder o restante da cena.",
            howTo = "Toque na área mais clara do céu ou baixe a barrinha EV para -0.3 a -0.7. O Motor Inteligente recupera as sombras com naturalidade.",
            redmiNote = "Usar -0.5 EV dá ao processador Helio G99 margem extra de alcance dinâmico.",
            tryMode = CameraMode.AUTO_PRO,
            tryPreset = PhotoPreset.VIVID_LANDSCAPE,
            tryZoom = 1f
        ),

        // === LUZ & EXPOSIÇÃO ===
        ProTipItem(
            id = "light_window",
            category = TipCategory.LIGHT,
            title = "Luz de janela é o melhor estúdio grátis",
            summary = "Posicione o assunto de lado para uma janela — a luz suave modela o rosto e cria profundidade profissional.",
            howTo = "Apague a lâmpada amarela do teto para não misturar temperaturas de cor e fique a cerca de 1 metro da janela."
        ),
        ProTipItem(
            id = "light_golden_hour",
            category = TipCategory.LIGHT,
            title = "Golden Hour: a hora mágica",
            summary = "1 hora após o nascer do sol e 1 hora antes do pôr do sol deixam qualquer foto com cara de cinema.",
            howTo = "Deixe o sol bater de lado ou levemente por trás do cabelo para um contorno dourado incrível.",
            tryPreset = PhotoPreset.PORTRAIT_WARM
        ),
        ProTipItem(
            id = "light_expose_highlights",
            category = TipCategory.LIGHT,
            title = "Sempre proteja os pontos mais claros",
            summary = "Sombras escuras você recupera fácil na edição. Um céu ou rosto totalmente branco estourado não volta mais.",
            howTo = "Se notar alerta âmbar de 'Céu estourando', aceite o ajuste de -0.5 EV antes de fotografar."
        ),

        // === RETRATOS & POSES ===
        ProTipItem(
            id = "portrait_eye_line",
            category = TipCategory.PORTRAIT,
            title = "Olhos sempre na linha superior da grade",
            summary = "Evite deixar metade da foto vazia acima da cabeça da pessoa.",
            howTo = "Ative a grade Retrato ou Terços 3×3 e alinhe os olhos próximos da linha horizontal superior.",
            tryMode = CameraMode.PORTRAIT,
            tryGrid = GridOverlayType.PORTRAIT,
            tryPreset = PhotoPreset.PORTRAIT_WARM,
            tryZoom = 2f
        ),
        ProTipItem(
            id = "portrait_angle_pose",
            category = TipCategory.PORTRAIT,
            title = "Pose que valoriza qualquer pessoa",
            summary = "Pequenos ajustes no corpo mudam totalmente o resultado — nada de ficar travado de frente como foto 3×4!",
            howTo = "Gire o tronco levemente a 45°, projete o queixo um pouquinho para frente e para baixo, e apoie o peso na perna de trás."
        ),
        ProTipItem(
            id = "portrait_height",
            category = TipCategory.PORTRAIT,
            title = "Abaixe o celular para alongar a silhueta",
            summary = "Fotografar de cima achata a pessoa. Fotografar da altura do peito ou cintura deixa a foto imponente.",
            howTo = "Para corpo inteiro, segure o celular na altura da cintura e mantenha o nível reto (barra verde!).",
            tryGrid = GridOverlayType.SYMMETRY,
            tryZoom = 1f
        ),

        // === COMPOSIÇÃO ===
        ProTipItem(
            id = "comp_thirds",
            category = TipCategory.COMPOSITION,
            title = "Regra dos Terços na prática",
            summary = "Colocar o assunto nos cruzamentos das linhas cria fotos mais interessantes e equilibradas.",
            howTo = "Em paisagens, coloque o horizonte na linha inferior (se o céu estiver incrível) ou na superior (se o primeiro plano mandar).",
            tryGrid = GridOverlayType.THIRDS
        ),
        ProTipItem(
            id = "comp_horizon",
            category = TipCategory.COMPOSITION,
            title = "Horizonte torto estraga foto boa",
            summary = "Mesmo 2 ou 3 graus de inclinação já deixam a imagem amadora.",
            howTo = "Olhe para o Nível Eletrônico no centro do visor: quando ele ficar verde, é hora de clicar!"
        ),
        ProTipItem(
            id = "comp_clean_bg",
            category = TipCategory.COMPOSITION,
            title = "Limpe o fundo antes de fotografar",
            summary = "Olhe nos cantos da tela por postes saindo da cabeça, lixeiras ou fios chamando atenção.",
            howTo = "Dê apenas um passo para o lado ou suba um pouco o celular — você transforma o fundo sem usar nenhum aplicativo."
        ),
        ProTipItem(
            id = "comp_leading_lines",
            category = TipCategory.COMPOSITION,
            title = "Use linhas que levam o olhar",
            summary = "Calçadas, corrimãos, ruas e sombras criam profundidade 3D imediata.",
            howTo = "Abaixe perto da linha guia e direcione-a até o personagem ou ponto principal.",
            tryGrid = GridOverlayType.SYMMETRY
        ),

        // === COMIDA & PRODUTO ===
        ProTipItem(
            id = "food_45_or_90",
            category = TipCategory.FOOD,
            title = "Ângulo 45° para pratos altos, 90° para mesas",
            summary = "Hambúrguer, café e bolos ficam melhores a 45°. Pizzas, cafés da manhã e pratos planos brilham em 90° (flat-lay).",
            howTo = "Ative a grade Mesa / Comida e aproxime com o zoom 2× para não fazer sombra no prato com o celular!",
            tryGrid = GridOverlayType.FLAT_LAY,
            tryPreset = PhotoPreset.FOOD_APPETITE,
            tryZoom = 2f
        ),
        ProTipItem(
            id = "food_no_flash",
            category = TipCategory.FOOD,
            title = "Nunca use o flash direto em comida",
            summary = "O flash frontal deixa a comida oleosa, pálida e sem apetite.",
            howTo = "Sente perto de uma janela ou peça para alguém segurar um guardanapo branco rebatendo a luz suave do lado oposto."
        ),

        // === EDIÇÃO NATURAL ===
        ProTipItem(
            id = "edit_vibrance_vs_sat",
            category = TipCategory.EDITING,
            title = "Prefira Vibrância em vez de Saturação",
            summary = "A Saturação empurra todas as cores e deixa a pele laranja. A Vibrância realça só as cores apagadas!",
            howTo = "No Estúdio Pós-Foto, suba Vibrância entre +10% e +25% e mantenha Saturação bem discreta."
        ),
        ProTipItem(
            id = "edit_less_is_more",
            category = TipCategory.EDITING,
            title = "O teste dos 2 segundos",
            summary = "Depois de editar, use o slider Antes/Depois. Se parecer artificial, volte cerca de 30% nos ajustes.",
            howTo = "As fotos mais elogiadas parecem ter sido tiradas exatamente naquela luz perfeita — sem cara de filtro pesado."
        ),

        ProTipItem(
            id = "redmi_uw_06",
            category = TipCategory.REDMI,
            title = "Use o 0,6× só em espaços apertados",
            summary = "A ultra-wide de 8 MP resolve grupos e arquitetura, mas tem menos detalhe e faixa dinâmica.",
            howTo = "Fique em 1× para retratos e ative 0,6× quando precisar incluir mais gente ou prédio inteiro."
        ),
        ProTipItem(
            id = "redmi_200mp",
            category = TipCategory.REDMI,
            title = "200 MP não é para foto noturna",
            summary = "O modo full-res ganha detalhe em luz do dia, porém perde ruído e HDR.",
            howTo = "Use 200 MP em paisagens com sol; à noite prefira 12 MP (ou 12,5 MP 4:3) com Modo Noite."
        ),
        ProTipItem(
            id = "redmi_60fps",
            category = TipCategory.REDMI,
            title = "1080p60 para ação, 30fps para pouca luz",
            summary = "60fps dobra a taxa de leitura e exige mais luz e aquecimento.",
            howTo = "Grave crianças, animais e esportes em 60fps; ambientes escuros ficam melhores em 30fps."
        ),
        ProTipItem(
            id = "redmi_thermal",
            category = TipCategory.REDMI,
            title = "Deixe o celular respirar em vídeos longos",
            summary = "O Helio G99 reduz desempenho se ficar aquecido dentro de capa grossa.",
            howTo = "Grave em 1080p30, tire a capa em sessões longas e feche apps em segundo plano."
        ),
        ProTipItem(
            id = "light_golden_hour_sunset",
            category = TipCategory.LIGHT,
            title = "Golden Hour: 1h antes do pôr do sol",
            summary = "A luz fica dourada, baixa e suave, com sombras longas.",
            howTo = "Coloque o sol atrás ou ao lado do modelo e use o chip Golden Hour na tela da câmera."
        ),
        ProTipItem(
            id = "light_blue_hour",
            category = TipCategory.LIGHT,
            title = "Blue Hour: 20 min após o pôr do sol",
            summary = "O céu azul profundo combina com luzes amarelas da cidade.",
            howTo = "Apoie o celular em um muro ou tripé e deixe o Modo Noite capturar 3 quadros."
        ),
        ProTipItem(
            id = "light_window_side",
            category = TipCategory.LIGHT,
            title = "Janela lateral é o softbox natural",
            summary = "A luz vem de lado e cria volume no rosto sem achatar os traços.",
            howTo = "Posicione o modelo a 45° da janela e use um papel branco do outro lado para preencher."
        ),
        ProTipItem(
            id = "light_backlight",
            category = TipCategory.LIGHT,
            title = "Contra-luz controlado sem HDR artificial",
            summary = "Toque no rosto para expor a pele e deixe o fim de tarde estourar de propósito.",
            howTo = "Ative HDR+ e reduza -0,3 EV no slider para manter o céu e o rosto equilibrados."
        ),
        ProTipItem(
            id = "portrait_hand_pose",
            category = TipCategory.PORTRAIT,
            title = "Mãos precisam de ocupação",
            summary = "Mãos soltas parecem desengonçadas; segure um objeto ou bolso.",
            howTo = "Peça para tocar o cabelo, segurar a alça da bolsa ou apoiar no queixo levemente."
        ),
        ProTipItem(
            id = "portrait_eye_level",
            category = TipCategory.PORTRAIT,
            title = "Câmera na altura dos olhos",
            summary = "Fotos de cima com celular alto distorcem proporções e encurtam pernas.",
            howTo = "Abaixe o celular até a linha dos olhos; para corpo inteiro, use 0,6× na traseira com nível ligado."
        ),
        ProTipItem(
            id = "portrait_clean_bg",
            category = TipCategory.PORTRAIT,
            title = "Fundo limpo vale mais que blur forte",
            summary = "Retrato artificial exagera bordas de cabelo e óculos.",
            howTo = "Escolha fundo uniforme, ative Retrato em FX 6–10 e confira o cabelo no Antes/Depois."
        ),
        ProTipItem(
            id = "comp_symmetry",
            category = TipCategory.COMPOSITION,
            title = "Simetria pede linha central perfeita",
            summary = "Espelhos, escadas e corredores ficam poderosos quando o eixo está exato.",
            howTo = "Ative a grade Simetria e alinhe o horizonte pelo nível antes de disparar."
        ),
        ProTipItem(
            id = "comp_fill_frame",
            category = TipCategory.COMPOSITION,
            title = "Preencha o quadro com o assunto",
            summary = "Aproxime-se antes de usar zoom digital.",
            howTo = "Dê dois passos à frente; no máximo use 2× digital em boa luz para não perder textura."
        ),
        ProTipItem(
            id = "comp_space_direction",
            category = TipCategory.COMPOSITION,
            title = "Dê espaço para o olhar",
            summary = "Deixe ar na direção para onde o modelo olha ou caminha.",
            howTo = "Coloque os olhos no terço oposto à direção do olhar, nunca colados na borda."
        ),
        ProTipItem(
            id = "food_side_light",
            category = TipCategory.FOOD,
            title = "Luz lateral revela textura da comida",
            summary = "Frente reta achata o brilho e o relevo dos alimentos.",
            howTo = "Sente ao lado da janela e posicione o prato entre a luz e o celular."
        ),
        ProTipItem(
            id = "edit_skin_natural",
            category = TipCategory.EDITING,
            title = "Pele natural acima de saturação",
            summary = "Laranja demais entrega edição exagerada; vibrância protege o tom de pele.",
            howTo = "Use o comando Pele mais natural e mantenha a saturação entre -5% e +5%."
        ),
        ProTipItem(
            id = "edit_black_white",
            category = TipCategory.EDITING,
            title = "Preto e branco usa contraste e grão",
            summary = "Sem cor, o olhar vai para textura, forma e luz.",
            howTo = "Leve Saturação a -100%, suba Contraste +15%, adicione grão 15% e ajuste a curva de tons."
        )
    )
}
