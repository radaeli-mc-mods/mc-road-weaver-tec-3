# Compatibilidade RoadWeaver × Tectonic v3

Plano aprovado em 2026-11-01. Alvo: NeoForge 1.21.1, Tectonic 3.0.28,
amostragem CPU e OpenCL, preservando mundos e estradas existentes.

## Referências e diagnóstico

- Fork: branch `1.21.1-Architectury`, base `acf6683`, versão 2.4.0-1.21.1.
- Comparação: RoadWeaver 2.3.1-1.21.1 e Tectonic 3.0.28 enviados pelo usuário.
- O checkout do Tectonic é anterior ao JAR; bytecode e recursos do 3.0.28
  decidem divergências de implementação.
- O compilador OpenCL não reconhece `tectonic:invert`, embora o kernel já
  implemente a operação. A densidade final do Tectonic alcança esse nó.
- `ConfigNoise` com smoother scaling continua customizado após `mapAll`:
  `(coordenada + deslocamento) * escala` precisa preservar a ordem das operações.
- CPU e GPU fixam lava em -54, mas o Tectonic usa `minY + 10`.
- Fingerprints não incluem toda a configuração efetiva do Tectonic; tiles
  grosseiros e de terreno do mapa também precisam de identidade de geração.
- Alturas grosseiras são aproximações: medir erro e custo em terreno complexo.
- O aviso por presença do mod é impreciso. Não é um bloqueio de geração.
- O NoiseChunk vanilla soma Beardifier à densidade final: esse caminho das
  estradas continua presente com Tectonic. Chunks explorados são uma limitação
  independente, sem geração retroativa nesta entrega.

## Etapa 1 — Reprodução e referência

Fixar versões/hashes dos JARs e dependências (Apollib 1.1.6+). Comparar JAR
2.3.1 e fork com a mesma seed e configuração em ambientes isolados. Registrar
tempos de amostragem grosseira/precisa, planejamento, persistência e aplicação,
backend e motivo do fallback. Comparar previsões com chunks no estágio NOISE,
antes de estradas, superfície, estruturas e vegetação.

## Etapa 2 — CPU e contexto de geração

Capturar por mundo/dimensão os settings efetivos, limites verticais, RandomState
e o globalFluidPicker real do gerador por Mixin accessor. Usar esse seletor no
NoiseChunkHeightSampler. NoiseChunk permanece local a cada tarefa. Validar
limites verticais personalizados sem constantes adicionais de altura.

## Etapa 3 — OpenCL

Reconhecer nós pelo ID completo, incluindo namespace. Traduzir Tectonic Invert
para INVERT e ConfigNoise para ambas as ordens de escala/deslocamento, com
multiplicador e offset. Preservar a normalização vanilla de ConfigConstant e
ConfigClamp feita por mapAll. Derivar parâmetros de fluidos do contexto efetivo;
seletores não representáveis usam CPU com motivo explícito. Validar contra CPU,
desabilitar somente o programa divergente e retornar resultados CPU.

## Etapa 4 — Caches e mundos existentes

Fingerprint inclui versão do adaptador/Tectonic, configuração canonicalizada e
limites verticais. Usar a identidade em alturas precisas, tiles grosseiros,
terreno do mapa e caminhos pendentes. Novo namespace/schema não reutiliza dados
antigos. Preservar chunks, estradas consolidadas e conexões concluídas; recalcular
somente dados derivados e trabalhos pendentes. Limpar estado no unload/shutdown.

## Etapa 5 — Integração e documentação

Substituir o aviso genérico por diagnóstico da condição real. Documentar apenas
versões e comportamento validados. Seguir mod-docs-sync para documentação de uso;
planos não são publicados no portal. Manter namespaces existentes; novas classes
próprias em com.radaeli.roadweaver. Tectonic é opcional. Fabric continua compilando;
validação funcional inicial é NeoForge. Sem release, commit ou publicação implícita.

## Validação e aceitação

- Regressão sem Tectonic: módulos afetados, testes, cliente e servidor dedicado.
- Funções: Invert, ConfigNoise nas duas fórmulas, constantes/clamps normalizados.
- CPU/GPU: igualdade das três heightmaps; fallback identifica divergência.
- CPU/NOISE real: coordenadas negativas e bordas, sem contribuição de estradas.
- Tectonic: padrão, altura superior aumentada, minY personalizado,
  smootherScaling e ultrasmooth.
- Gameplay: planícies, montanhas, costas, rios; pavimentação, cortes, aterros,
  pontes e túneis em chunks novos.
- Persistência: reinício e configuração alterada em cópias de mundos; caches
  invalidam e estradas existentes permanecem.
- Desempenho: tempos por etapa, GPU realmente utilizada, compilação rejeitada
  não repetida continuamente e cancelamento funcional.

Compatibilidade pronta exige paridade, aplicação física e reabertura sem perda.
Build isolado não prova gameplay. Terralith/C2ME e outros modificadores ficam
para matriz adicional. Não reconstruir retroativamente chunks explorados.
