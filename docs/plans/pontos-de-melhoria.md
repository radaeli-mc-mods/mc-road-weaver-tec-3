# Pontos de melhoria do RoadWeaver

Registro interno e incremental de problemas observados e melhorias propostas. Os itens abaixo ainda não representam correções implementadas.

Contexto inicial: validação visual em Minecraft 1.21.1 / NeoForge com Tectonic 3.0.28, reportada em 01/11/2026. Comparação estática com a base original do RoadWeaver (`acf6683`) e, quando indicado, com o histórico local do Tectonic 2.4.3. Não foi realizado teste comparativo de gameplay entre Tectonic 2 e 3.

## MEL-001 — Continuidade de altura entre ponte e estrada

**Status:** aberto; investigação inicial realizada.

**Relato:** no primeiro print, a ponte sobre a água chega à encosta em uma altura muito inferior à continuação elevada do caminho. A transição não oferece continuidade de passagem.

**Ocorrência adicional:** novo print de uma ponte de madeira entre estradas de stone bricks, na transição dos biomas vanilla `minecraft:forest` → `minecraft:stony_shore` (informados pelo usuário). O tabuleiro apresenta degraus e o encontro com a estrada elevada, especialmente na margem esquerda da imagem, não forma uma ligação contínua e alinhada. Registrar como outro exemplo do MEL-001; a coincidência com a transição de biomas não comprova que ela seja a causa.

**Evidências no código:**

- `PathFeature` aplica `BridgeTransitionAdjuster` ao perfil de altura usado pela estrada.
- Pontes curtas, ou sem template aplicável, usam `BridgeSegmentPlanner`, que recebe esse perfil e calcula rampas.
- Para linhas com comprimento superior a 15, o código tenta `BridgeSegmentPlannerNew`. Esse método não recebe o perfil ajustado nem os parâmetros de rampa.
- `BridgeSegment` constrói a linha do template a partir das posições originais dos extremos do trecho, permitindo divergência em relação à altura usada pela pavimentação adjacente.
- Essa lógica está presente na base original, sem alterações na adaptação para Tectonic 3.

**Diagnóstico provisório:** existe uma possibilidade concreta de desencontro entre as alturas da ponte por template e da estrada. A causa exata da ponte do print ainda exige identificar seu trecho persistido; o print sozinho não prova que ambos os trechos pertencem à mesma conexão.

**Relação com Tectonic 2:** um relevo diferente pode reduzir ou ocultar o problema, mas a lógica permite que ele ocorra também com v2. Não há evidência de que seja uma regressão específica do v3.

**Direção de melhoria:**

- Unificar a referência de altura usada por estrada, ponte e suas entradas.
- Fazer pontes por template respeitarem os encontros e a inclinação permitida.
- Validar margens assimétricas, encostas abruptas e trechos atravessando limites de chunks.
- Incluir a transição `minecraft:forest` → `minecraft:stony_shore`, com ponte de madeira conectada a estradas de stone bricks, verificando as duas cabeceiras e a continuidade dos degraus do tabuleiro.

**Critério de aceite proposto:** percurso contínuo e transitável entre as duas margens, sem saltos de altura nas junções e respeitando os limites de inclinação configurados, tanto em pontes por template quanto no construtor alternativo.

**Referências:**

- [PathFeature](../../common/src/main/java/net/shiroha233/roadweaver/features/path/PathFeature.java)
- [BridgeSegment](../../common/src/main/java/net/shiroha233/roadweaver/features/path/bridge/BridgeSegment.java)
- [BridgeSegmentPlannerNew](../../common/src/main/java/net/shiroha233/roadweaver/features/path/pathlogic/bridge/BridgeSegmentPlannerNew.java)
- [BridgeTransitionAdjuster](../../common/src/main/java/net/shiroha233/roadweaver/features/path/pathlogic/pathfinding/BridgeTransitionAdjuster.java)

## MEL-002 — Visibilidade e detalhe das estradas em neve e gelo

**Status:** aberto; investigação inicial realizada.

**Relato:** nos prints 2 a 4, a estrada na montanha nevada se confunde com o terreno. O piso parece fragmentado, com pouca distinção entre caminho, blocos de neve e gelo.

**Evidências no código e na configuração do client:**

- Os presets naturais já escolhem neve e gelo como materiais da própria estrada.
- Grove: bloco de neve, neve fofa e caminho de terra; lajes de pinheiro.
- Snowy Slopes: bloco de neve, neve fofa e pedra; lajes de pedra.
- Snowy Plains: bloco de neve, gelo compactado e cascalho.
- Frozen Peaks: gelo compactado, bloco de neve e pedra.
- `RoadBlockPlacer` sorteia os materiais com a mesma probabilidade. Nos exemplos com dois materiais de neve/gelo entre três opções, eles representam aproximadamente dois terços das escolhas do piso, antes de considerar lajes e demais regras de colocação.
- As lajes são colocadas conforme a necessidade de transição de altura; não formam necessariamente uma faixa contínua.
- A pavimentação limpa a coluna acima do piso no momento da colocação. A aparência branca não pode ser atribuída integralmente a neve depositada depois.
- Os presets e essa lógica de pavimentação já existem na base original.

**Diagnóstico provisório:** a seleção de materiais explica parte importante da perda de contraste. Não foi determinada a contribuição de cobertura posterior de neve, gelo do terreno ou diferenças entre o relevo final e o perfil planejado nos pontos exatos dos prints.

**Relação com Tectonic 2:** os mesmos presets continuariam disponíveis e produziriam a mesma mistura nos mesmos biomas. O histórico do Tectonic 2.4.3 também contém o ajuste de temperatura por altura e `snow_start_offset` padrão de 128. Trocar a versão não garante maior legibilidade da estrada.

**Direção de melhoria:**

- Revisar os presets de biomas frios para aumentar o contraste com o terreno sem perder sua identidade visual.
- Avaliar uma faixa de piso reconhecível e a continuidade dos detalhes nas encostas.
- Verificar separadamente os materiais escolhidos para a estrada e a cobertura natural adicionada durante ou depois da geração.
- Avaliar a transitabilidade dos presets que incluem neve fofa.

**Critério de aceite proposto:** caminho visualmente identificável e transitável em Grove, Snowy Slopes, Snowy Plains e Frozen Peaks, com transições coerentes entre biomas e sem depender apenas das luminárias para reconhecer o percurso.

**Referências:**

- [SamplePresets](../../common/src/main/java/net/shiroha233/roadweaver/config/SamplePresets.java)
- [SegmentPaver](../../common/src/main/java/net/shiroha233/roadweaver/features/path/pathlogic/core/SegmentPaver.java)
- [RoadBlockPlacer](../../common/src/main/java/net/shiroha233/roadweaver/features/path/decoration/system/RoadBlockPlacer.java)
- [AboveColumnClearer](../../common/src/main/java/net/shiroha233/roadweaver/features/path/decoration/system/AboveColumnClearer.java)

## MEL-003 — Postes desalinhados da estrada em encostas

**Status:** aberto; relato visual registrado, causa ainda não investigada.

**Contexto:** estrada de stone bricks em `regions_unexplored:shrubland` (bioma informado pelo usuário), com trechos elevados e escadarias em encosta.

**Relato e evidências visuais:**

- No primeiro print, um poste está apoiado no terreno abaixo de um trecho elevado da estrada, entre seus pilares. A luminária fica muito abaixo do piso que deveria iluminar.
- No segundo print, o poste fica na lateral da escadaria, com a base projetada para fora da face da encosta, sem uma fundação visualmente coerente com o caminho.
- Nos dois exemplos, a posição vertical e/ou o apoio do poste não acompanham adequadamente a geometria final da estrada.
- Em um terceiro print, na entrada de uma passagem pela montanha, o poste está instalado no terreno acima e ao lado da abertura, muito acima do piso da escadaria. A luminária acompanha a superfície externa da encosta em vez do nível do percurso. O bioma deste ponto não foi confirmado separadamente.

**Impacto:** iluminação afastada do percurso e aparência de decoração desconectada da construção, especialmente em trechos elevados ou com forte inclinação.

**Diagnóstico:** os prints comprovam o problema visual, mas não determinam se a origem está na referência de altura da decoração, no deslocamento lateral, na fundação ou na ordem de geração. Não há comparação suficiente para atribuí-lo ao Tectonic 3 ou ao Regions Unexplored.

**Direção de melhoria:**

- Investigar a referência de altura usada pelos postes e sua relação com o piso final da estrada.
- Validar o deslocamento lateral e o apoio em encostas, escadarias e trechos elevados.
- Incluir entradas de passagens pela montanha, verificando a altura do piso dentro da abertura e a posição da decoração em relação ao teto e à encosta externa.
- Definir quando estender a fundação, reposicionar ou omitir um poste sem apoio adequado.

**Critério de aceite proposto:** postes posicionados ao lado do percurso, em altura coerente com o piso e com apoio contínuo e visualmente plausível, sem ficar abaixo de viadutos ou suspensos na lateral de encostas. Incluir reprodução em `regions_unexplored:shrubland` com estrada de stone bricks.

## MEL-004 — Placa mal posicionada na borda do oceano

**Status:** aberto; relato visual registrado, causa ainda não investigada.

**Contexto:** final ou interrupção aparente de uma estrada de stone bricks em escadaria, na borda de uma costa rochosa junto ao oceano. O bioma exato não foi informado neste relato.

**Relato e evidências visuais:**

- A placa pendurada está na lateral externa do caminho, com o suporte descendo para um patamar da encosta abaixo do piso da estrada.
- O conjunto fica desalinhado da área de circulação no encontro da escadaria com a borda costeira.
- Conforme esclarecido pelo usuário, a face de texto estava voltada para o bloco da encosta, impedindo a leitura pela estrada. A face visível no print é o verso; o relato não indica ausência de texto.

**Impacto:** sinalização com posicionamento inadequado para quem percorre a estrada e integração visual precária com a borda do terreno.

**Diagnóstico:** a imagem e o esclarecimento do usuário registram problemas de posicionamento e orientação da face de leitura. A rotina responsável ainda não foi identificada, e não foi demonstrado que a interrupção aparente da estrada tenha a mesma causa. Não atribuir o problema ao Tectonic ou ao bioma sem investigação adicional.

**Direção de melhoria:**

- Verificar a altura, o deslocamento lateral e o apoio da sinalização em bordas costeiras e escadarias.
- Orientar a face de leitura para a aproximação pela estrada e manter a placa em posição acessível e visível a partir do percurso.
- Verificar colisões e obstruções diante da face de texto, evitando orientá-la para blocos da encosta.

**Critério de aceite proposto:** sinalização alinhada ao piso e à aproximação pela estrada, com apoio coerente na costa e sem exigir que o jogador desça a encosta para consultá-la. Quando houver mensagem prevista, ela deve estar presente e legível na face voltada ao percurso.

## MEL-005 — Vilas próximas sem conexão com a rede de estradas

**Status:** aberto; relato visual registrado, planejamento ainda não investigado.

**Evidência:** vídeo `2026-11-01 19-48-24.mp4`, com aproximadamente 32 segundos, fornecido pelo usuário. A observação de quadros ao longo da gravação mostra uma vila de savana no início e uma vila de deserto ao final, com sobrevoo do terreno entre elas. Os tipos de vila e a proximidade relativa foram informados pelo usuário; não foram medidas coordenadas ou distância em blocos.

**Relato:** nenhuma estrada do RoadWeaver conecta as duas vilas, e também não são vistas estradas externas chegando a qualquer uma delas por outros rumos. Os caminhos internos das vilas não constituem evidência de conexão com a rede do mod.

**Limite da observação:** não há estrada externa visível nas áreas enquadradas. O vídeo não cobre todos os arredores nem mostra o estado do planejador, portanto não comprova ausência de conexões persistidas ou de trajetos fora do campo de visão.

**Impacto:** estruturas próximas permanecem aparentemente isoladas, prejudicando o objetivo de ligar pontos de interesse por estradas.

**Direção de investigação e melhoria:**

- Identificar seed, coordenadas e registros das duas vilas para verificar se ambas foram detectadas e elegíveis para conexão.
- Conferir a inclusão na área de planejamento, os limites de distância e a seleção de conexões da rede; proximidade visual não garante uma ligação direta entre cada par de vilas.
- Distinguir conexão não selecionada, busca de caminho malsucedida, planejamento pendente e caminho planejado sem pavimentação.
- Verificar a ordem de descoberta das estruturas e de geração dos chunks. Chunks explorados antes do planejamento não recebem pavimentação retroativa no comportamento atual.
- Investigar a influência do relevo e das travessias de água no trajeto, sem atribuir a causa a esses fatores apenas pelo vídeo.

**Critério de aceite proposto:** quando detectadas e elegíveis pelas regras configuradas, as vilas devem integrar uma rede acessível, por ligação direta ou por outras conexões. Ausências de conexão devem ter um motivo identificável no diagnóstico. Validar separadamente planejamento e pavimentação em chunks novos, incluindo o cenário savana–deserto apresentado.

## Demandas da comunidade — origem e interpretação

Fonte: relatório fornecido pelo usuário, baseado no [histórico de comentários do RoadWeaver no CurseForge](https://www.curseforge.com/minecraft/mc-mods/roadweaver/comments), incorporado em 01/11/2026. Os comentários originais e as contagens não foram revalidados nesta incorporação. O relatório agrega versões e loaders distintos; seus relatos não comprovam defeitos atuais deste fork.

As prioridades P0/P1/P2 abaixo são sugestões de triagem, não compromissos de implementação. Frequência histórica não equivale a gravidade ou número de bugs distintos. Antes de implementar, verificar se a demanda já é atendida, se precisa de documentação/configuração ou se exige uma correção.

| Categoria no relatório | Autores / menções informados | Registro relacionado |
| --- | --- | --- |
| Compatibilidade com worldgen e estruturas | 20 / 23 | MEL-006 |
| Geração incorreta ou destrutiva | 16 / 21 | MEL-001, MEL-005, MEL-007 |
| Pontes, rios e oceanos | 13 / 14 | MEL-001, MEL-008 |
| Crashes e versões/loaders | 10 / 12 | MEL-009 |
| Estilos e materiais | 4 / 5 | MEL-002, MEL-010 |
| Desempenho | 4 / 5 | MEL-011 |
| Permissões de mapa e teleporte | 4 / 4 | MEL-012 |
| Estruturas nas margens | 3 / 3 | MEL-013 |
| Edição manual | 3 / 3 | MEL-014 |
| Encontros e eventos | 2 / 3 | MEL-015 |

Os relatos de pontes interrompidas e vilas isoladas complementam MEL-001 e MEL-005, mas não demonstram que tenham a mesma causa dos exemplos locais. Os postes e placas de MEL-003/MEL-004 permanecem relatos locais separados.

## MEL-006 — Compatibilidade verificável com worldgen e estruturas

**Status:** demanda histórica; triagem proposta P0.

**Demanda:** investigar combinações com Integrated Villages, Luki's Grand Capitals, Lost Cities, Structurify, Lithosphere, Big Glob, Dynamic Waters e Biomes O' Plenty. O relatório menciona destinos inexistentes, construções destruídas e ausência de geração; não confirma quais combinações ainda falham.

**Direção:** montar uma matriz com versões exatas de Minecraft, loader e mods, sementes reproduzíveis e etapas de detecção, planejamento, pavimentação e reabertura. Verificar se estruturas previstas realmente existem e respeitar alterações de worldgen e estruturas. A lista é de candidatos a investigação, não uma promessa de suporte.

**Tectonic 3:** o pedido histórico já motivou a adaptação deste fork. Manter como cobertura de regressão e investigação dos problemas locais; não registrar o suporte inteiro como ausente nem adotar a explicação histórica de custo de geração como causa confirmada atual.

**Aceite proposto:** cada combinação investigada deve ter resultado e limitações identificáveis; destinos inválidos não devem produzir estradas para estruturas inexistentes.

## MEL-007 — Preservação de estruturas e integridade do trajeto

**Status:** demanda histórica; triagem proposta P0. Complementa MEL-001 e MEL-005.

**Ocorrência local adicional:** print fornecido pelo usuário no bioma `regions_unexplored:rainforest`. A estrada pavimentada em primeiro plano perde continuidade visual em uma área de vegetação densa, terreno irregular e cursos de água; há outro trecho pavimentado e uma luminária ao fundo, sem ligação contínua visível entre eles. A vegetação limita a observação do percurso completo. Não foi confirmado se os trechos pertencem à mesma conexão, se existe pavimentação encoberta ou se houve interrupção efetiva da colocação de blocos.

**Investigação específica desse caso:** identificar o trajeto persistido e verificar a pavimentação entre os trechos visíveis, a limpeza de vegetação, eventuais obstáculos e a ordem de geração de estrada e elementos do bioma. A ocorrência em um bioma do Regions Unexplored não comprova incompatibilidade com esse mod nem regressão do Tectonic 3.

**Demanda:** evitar estradas flutuantes, interrupções, finais sem destino e rotas que cortam casas ou acampamentos.

**Direção:** investigar a proteção de estruturas considerando toda a largura da estrada, suportes, limpeza de terreno e decorações. Validar a continuidade entre segmentos e o encontro com os destinos, distinguindo término intencional de falha.

**Aceite proposto:** cenários reproduzíveis devem preservar as construções protegidas e manter passagem contínua, sem blocos de pavimentação ou limpeza invadindo seus volumes. Definir separadamente os recortes de terreno permitidos pela configuração.

**Cenário adicional de aceite:** em `regions_unexplored:rainforest`, uma conexão planejada deve manter piso e passagem contínuos entre segmentos, inclusive sob vegetação densa e junto aos cursos de água, respeitando as proteções e políticas de travessia configuradas.

## MEL-008 — Controle de travessias de rios e oceanos

**Status:** demanda histórica; triagem proposta P1. Complementa MEL-001.

**Demanda:** controlar comprimento de pontes, permitir apenas pontes retas, evitar travessias de oceanos inteiros e escolher entre cruzar ou contornar rios; avaliar mods que alteram sistemas fluviais.

**Situação conhecida:** `BridgeConfig.maxLengthBlocks` já existe. Auditar seu efeito no planejamento e na construção antes de propor outra opção com a mesma finalidade.

**Direção:** avaliar políticas explícitas de travessia e sua aplicação antes de selecionar o trajeto. Verificar se limitar a construção deixa uma estrada interrompida em vez de selecionar uma alternativa viável.

**Aceite proposto:** respeitar a política configurada, incluindo limites de extensão; quando não houver travessia permitida, buscar alternativa ou registrar motivo de impossibilidade. Testar alinhamento reto quando essa modalidade for disponibilizada.

## MEL-009 — Robustez de inicialização e artefatos por loader

**Status:** demanda histórica; triagem proposta P0 para crashes reproduzidos.

**Demanda:** corrigir crashes e incompatibilidades específicas de versões/loaders. O relatório cita servidor NeoForge 1.21.1 sem `org.lwjgl.opencl` e possível diferença entre arquivos distribuídos em plataformas distintas.

**Situação do fork:** há verificações de empacotamento LWJGL e de amostragem; o build NeoForge passou nesta sessão. Isso não comprova que todos os crashes históricos estejam resolvidos nem que os arquivos publicados por terceiros sejam equivalentes.

**Direção:** validar o JAR de produção em servidor dedicado e client, com e sem OpenCL disponível, preservando fallback CPU quando aplicável. Identificar artefatos por versão e hash ao comparar distribuições.

**Aceite proposto:** inicialização sem classes ausentes nos cenários suportados, com metadados e dependências corretos e diagnóstico útil para falhas externas.

## MEL-010 — Personalização de materiais e tipos de estrada

**Status:** demanda histórica; triagem proposta P1. Complementa MEL-002.

**Demanda:** editar presets naturais, criar aspecto abandonado com vegetação, desativar tipos específicos, usar exclusivamente pavimentação e substituir materiais e postes por blocos de outros mods.

**Direção:** partir do sistema de presets existente e mapear quais necessidades já são atendidas. Avaliar seleção por tipo/bioma, exclusão de estilos e personalização das decorações, incluindo blocos com propriedades e requisitos de suporte próprios.

**Aceite proposto:** escolhas configuradas devem ser respeitadas em estradas novas; estilos desativados não devem ser selecionados. Materiais válidos de mods devem ser preservados na configuração e na reabertura do mundo.

## MEL-011 — Desempenho e tempo de geração

**Status:** demanda histórica; triagem proposta P1, condicionada a medições.

**Demanda:** reduzir tempo de geração e custo do planejamento, sobretudo em modpacks grandes.

**Direção:** medir separadamente descoberta de estruturas, amostragem CPU/OpenCL, busca de caminhos, persistência e pavimentação. Registrar raio, seed, hardware, mods, tempos e uso de memória; avaliar cancelamento e impacto nos ticks do servidor sem comprometer a precisão.

**Aceite proposto:** estabelecer uma linha de base reproduzível e metas após medição. Ganhos devem preservar continuidade, destinos e integridade das estruturas; não prometer um limite de tempo sem dados.

## MEL-012 — Controle de permissões do mapa e teleporte

**Status:** demanda histórica; triagem proposta P1.

**Demanda:** permitir remover ou restringir teleporte pelo mapa em servidores, incluindo a preocupação com fuga de combate. O relatório contabiliza três pedidos diretos de restrição de teleporte dentro da categoria mais ampla de permissões.

**Direção:** auditar as permissões atuais e garantir que a decisão seja aplicada pelo servidor. Avaliar teleporte opcional, níveis de operador e eventual política de combate, sem presumir integração existente com sistemas de combate de terceiros.

**Aceite proposto:** jogador sem permissão não deve teleportar, inclusive por solicitação direta de rede; desativar teleporte não deve impedir o uso autorizado do mapa.

## MEL-013 — Estruturas personalizadas nas margens

**Status:** demanda histórica; triagem proposta P2.

**Demanda:** inserir postos de gasolina, motéis e outras construções próprias ou de mods, preferencialmente por datapacks.

**Direção:** avaliar a extensão do sistema de estruturas de margem existente, com seleção, frequência, biomas, alinhamento à estrada e proteção contra colisões. Documentar apenas os mecanismos efetivamente suportados quando implementados/verificados.

**Aceite proposto:** uma estrutura de exemplo configurável deve gerar alinhada ao percurso, com apoio adequado e sem sobrepor construções protegidas; persistência e reabertura devem preservar o resultado.

## MEL-014 — Gerenciamento manual e cancelamento de geração

**Status:** demanda histórica; triagem proposta P2.

**Demanda:** adicionar/remover ligações, limpar planejamento, cancelar tarefas pendentes e operar apenas em modo manual. Há também pedido isolado de restauração aproximada do terreno ao remover estradas.

**Direção:** auditar a edição manual existente e distinguir planejamento, tarefas pendentes e blocos já construídos. Avaliar controles administrativos e cancelamento consistente. Tratar restauração como recurso separado: remover um registro não reconstrói o terreno original, e qualquer proposta deve definir limites e proteção de alterações do jogador.

**Aceite proposto:** operações autorizadas devem ter escopo claro e persistir após reabertura; tarefas canceladas não devem continuar construindo. Limpar planos não deve apagar construções ou restaurar terreno implicitamente.

## MEL-015 — Encontros e eventos nas estradas

**Status:** sugestão de funcionalidade; triagem proposta P2.

**Demanda:** encontros aleatórios inspirados em RoadArchitect: Encounters. A referência indica uma experiência desejada, não uma dependência ou integração já definida.

**Direção:** avaliar eventos opcionais com frequência, condições de ativação e controle por servidor/modpack, após estabilizar a geração e a preservação de estruturas.

**Aceite proposto:** eventos desativáveis, respeitando regras configuradas e sem duplicação indevida após recarregar chunks ou reabrir o mundo.

## MEL-016 — Integração com pregeneração e chunks existentes

**Status:** demanda histórica e limitação conhecida; triagem proposta P1. Relaciona-se ao diagnóstico do MEL-005.

**Demanda:** melhorar a interação com Chunky e com chunks gerados antes da disponibilidade do plano de estradas.

**Situação conhecida:** a pavimentação atual ocorre durante a geração de chunks novos; não há pavimentação retroativa automática de áreas exploradas.

**Direção:** investigar coordenação entre planejamento e pregeneração. Avaliar separadamente uma eventual aplicação explícita em chunks existentes, com proteção de construções e alterações do jogador; não habilitar retrogeração indiscriminada como efeito colateral.

**Aceite proposto:** um fluxo documentado e reproduzível de planejamento seguido de pregeneração deve produzir estradas previstas. Qualquer recurso futuro de aplicação em chunks existentes deve ter escopo explícito e preservar áreas protegidas.

## MEL-017 — Opção para desativar a tela de carregamento personalizada

**Status:** demanda histórica; triagem proposta P2.

**Direção:** verificar se já existe controle e, se necessário, permitir usar a apresentação padrão sem alterar a execução ou sincronização do planejamento.

**Aceite proposto:** a escolha de apresentação deve ser respeitada no client sem bloquear entrada no mundo, ocultar erros indispensáveis ou interromper a geração.

## MEL-018 — Avaliação de backport para Minecraft 1.19.2

**Status:** pedido histórico isolado; fora do escopo atual de implementação, sem compromisso de suporte.

**Direção:** avaliar demanda, loaders desejados, dependências e custo de manutenção antes de aprovar um projeto de port separado. O alvo atual deste fork permanece Minecraft 1.21.1.

**Critério de decisão proposto:** somente iniciar o port após definição explícita de escopo e viabilidade; não apresentar 1.19.2 como versão suportada com base neste registro.

## MEL-019 — Rest site gerado junto a trecho da estrada dentro da montanha

**Status:** aberto; relato visual registrado em dois ângulos, causa ainda não investigada. Relaciona-se à colocação de estruturas de margem discutida no MEL-013, mas constitui um defeito local de elegibilidade e acesso.

**Contexto:** estrada de stone bricks em escadaria na encosta de uma montanha costeira. O usuário informa que o segmento de referência da estrada está dentro da montanha e que o rest site foi gerado à direita do sentido da estrada. A direita do percurso não corresponde necessariamente à direita da imagem.

**Relato e evidências visuais:**

- O rest site aparece em uma pequena plataforma externa junto à água, separado do trecho de estrada por uma parede rochosa.
- O segundo ângulo mostra a escadaria entrando em uma passagem na montanha, enquanto a área de descanso permanece na face externa da encosta.
- Não há acesso lateral visível entre o segmento de referência informado e a área de descanso. Os prints não determinam a geometria completa do interior da passagem.

**Comportamento esperado pelo usuário:** não gerar o rest site quando o segmento de estrada usado como referência estiver dentro da montanha, mesmo que exista espaço para colocar a estrutura na superfície externa próxima.

**Impacto:** estrutura de margem desconectada do percurso que deveria atender, com acesso impedido pelo relevo.

**Diagnóstico:** o relato sugere falta de validação da elegibilidade do segmento e/ou do acesso lateral após posicionar a estrutura. Essas são hipóteses de investigação; não foi confirmada a rotina responsável nem uma relação específica com Tectonic 3.

**Direção de melhoria:**

- Verificar como o gerador de rest sites distingue segmentos a céu aberto de trechos dentro da montanha ou de túneis.
- Rejeitar a geração vinculada a segmentos internos, conforme a regra solicitada, sem abrir acessos ou escavar a montanha automaticamente para viabilizar o local.
- Validar a ligação transitável entre o piso final da estrada e a entrada da estrutura, considerando paredes, desníveis e a largura necessária ao acesso.
- Incluir cenários de encosta costeira, entrada de túnel e plataforma externa separada por rocha; validar os dois lados do percurso.

**Critério de aceite proposto:** nenhum rest site deve ser gerado a partir de segmento de estrada dentro da montanha. Nos segmentos elegíveis a céu aberto, a estrutura deve ter acesso lateral transitável à estrada, sem parede rochosa separando sua entrada do percurso. Reproduzir e verificar o caso mostrado nos dois prints.

## MEL-020 — Ramal com endpoint sem estrutura no destino

**Status:** aberto; relato local registrado, causa ainda não investigada. Relaciona-se aos destinos inválidos do MEL-006 e à integridade do trajeto do MEL-007.

**Relato:** no primeiro print deste conjunto, o usuário identifica a estrada inferior como correta. O ramal superior sobe a encosta e termina como se atendesse uma estrutura, mas o usuário confirma que não existe estrutura naquele local.

**Evidência visual:** há dois percursos em alturas diferentes junto à encosta e ao lago. O ramal superior apresenta uma terminação sem construção visível associada. A ausência de estrutura no destino é informação do usuário; a identidade do endpoint persistido ainda não foi conferida.

**Impacto:** geração de um ramal sem destino útil, com intervenção desnecessária no terreno e aparência de conexão incompleta.

**Direção de investigação e melhoria:**

- Identificar o endpoint e a conexão persistidos e verificar qual estrutura ou nó justificou o ramal superior.
- Distinguir previsão incorreta de estrutura, registro obsoleto, deslocamento do destino e erro no encontro entre caminhos; nenhuma dessas causas está confirmada.
- Validar a existência e a elegibilidade do destino antes de construir ramais destinados a estruturas, preservando a estrada inferior correta.

**Critério de aceite proposto:** ramais destinados a estruturas devem terminar em destinos existentes e elegíveis; um destino inválido não deve gerar uma terminação artificial na encosta. A correção desse cenário deve preservar o percurso inferior indicado pelo usuário.

## MEL-021 — Bifurcação com lacuna entre os percursos

**Status:** aberto; relato local registrado, causa ainda não investigada. Complementa MEL-007.

**Relato e evidência visual:** o segundo print mostra uma bifurcação quebrada. O caminho que chega pela parte inferior se conecta ao percurso à esquerda, mas o braço à direita termina separado da junção por uma lacuna de terreno sem pavimentação contínua. Há também um bloco isolado próximo ao encontro e diferenças de altura entre as superfícies.

**Impacto:** o braço direito não oferece uma passagem contínua pelo encontro, comprometendo a navegação entre os ramais.

**Direção de investigação e melhoria:**

- Conferir se os ramais compartilham o mesmo nó planejado e comparar suas posições e alturas finais na junção.
- Investigar o ajuste entre caminhos, o recorte das extremidades, a interpolação do piso e a colocação dos segmentos junto à bifurcação.
- Validar encontros de estradas com materiais distintos e em terreno inclinado, incluindo pavimentação, lajes e suportes.

**Critério de aceite proposto:** todos os braços de uma bifurcação planejada devem compartilhar uma área de encontro transitável, sem lacunas no piso, blocos isolados ou degraus incompatíveis com os limites configurados. Não presumir que este caso tenha a mesma causa do endpoint inválido do MEL-020.

## MEL-022 — Descontinuidade na travessia de rio; possível interação com Streams Reflowing

**Status:** aberto; relato visual registrado, causa ainda não investigada. Relaciona-se a MEL-006 (compatibilidade), MEL-007 (continuidade) e MEL-008 (travessias).

**Relato e evidência visual:** o print mostra um trecho pavimentado chegando ao rio em primeiro plano e outro trecho na margem oposta, parcialmente encoberto pela vegetação. Não há piso ou ponte contínua visível ligando os trechos sobre a água. O usuário relata falta de continuidade na travessia.

**Hipótese informada pelo usuário:** possível integração inadequada com [Streams Reflowing](https://www.curseforge.com/minecraft/mc-mods/streams-reflowing). A presença dessa suspeita no registro não confirma incompatibilidade nem que o rio mostrado tenha sido gerado por esse mod. As versões dos mods e a identidade da conexão ainda precisam ser conferidas.

**Impacto:** interrupção do percurso na água, sem uma travessia pavimentada contínua entre as margens.

**Direção de investigação e melhoria:**

- Localizar a conexão persistida e verificar se os dois trechos pertencem ao mesmo trajeto e se foi planejada uma ponte, um vau, um desvio ou uma interrupção intencional.
- Conferir a classificação da água, a profundidade e as alturas usadas pelo planejador em relação ao rio efetivamente gerado.
- Investigar a ordem de geração do rio e da estrada, incluindo a possibilidade de alterações posteriores no leito ou nas margens; nenhuma dessas causas está confirmada pelo print.
- Reproduzir em ambientes isolados com versões exatas, comparando cenários com e sem Streams Reflowing, antes de atribuir a falha à integração.
- Verificar os limites e filtros de geração de pontes para distinguir travessia não reconhecida de ponte rejeitada pelas regras configuradas.

**Critério de aceite proposto:** uma conexão planejada que atravesse o rio deve apresentar passagem contínua conforme a política de travessia configurada, ou um desvio viável. Quando a conexão não puder ser concluída, o diagnóstico deve indicar o motivo. Incluir Streams Reflowing na matriz de reprodução deste caso, sem prometer suporte antes da validação.

## MEL-023 — Materiais inconsistentes entre as cabeceiras da ponte

**Status:** aberto; relato visual registrado, causa ainda não investigada. Relaciona-se a MEL-008 (qualidade das travessias) e MEL-010 (materiais), sem implicar a mesma causa dos desníveis do MEL-001.

**Relato e evidência visual:** o print mostra uma ponte longa com tabuleiro predominantemente claro e detalhes rosados. As extremidades apresentam acabamentos distintos: na esquerda da imagem há elementos claros/cinzentos e troncos, enquanto a cabeceira direita contém uma plataforma de madeira alaranjada com outro padrão de proteção lateral. O usuário aponta a diferença de materiais entre o início e o fim da ponte. Os identificadores exatos dos blocos e os biomas não foram confirmados.

**Impacto:** mudança abrupta de estilo nas extremidades, com aparência de partes de construções diferentes na mesma travessia.

**Diagnóstico:** a imagem documenta a diferença visual, mas não determina se ela resulta da escolha de templates, de materiais por bioma, de um construtor alternativo ou do encontro com a estrada adjacente. Não atribuir a causa à transição de bioma ou ao Tectonic sem verificar o trecho persistido.

**Direção de investigação e melhoria:**

- Identificar os templates e materiais usados no tabuleiro e em cada cabeceira, distinguindo os blocos da ponte dos blocos da estrada adjacente.
- Conferir se a escolha do estilo permanece consistente ao longo da mesma ponte, inclusive entre chunks e biomas.
- Garantir cabeceiras compatíveis com o estilo do tabuleiro ou uma transição de materiais deliberada e visualmente coerente.

**Critério de aceite proposto:** ambas as cabeceiras devem integrar o mesmo estilo de ponte, sem substituição abrupta e incoerente de materiais ou proteções laterais. Eventuais transições para os materiais da estrada devem ser intencionais e coerentes nos dois encontros.
