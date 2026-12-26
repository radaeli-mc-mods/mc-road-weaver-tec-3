# RoadWeaver Tectonic 3 — plano multiloader e multiversão

Data: 2026-12-25. Status: implementado em 2026-12-26. Resultados em [multiloader-validation.md](../validation/multiloader-validation.md).

O texto abaixo é o plano original. A implementação difere dele nestes pontos:

- Todos os targets usam Gradle 9.6.0. O Loom é o 1.17.21 e o ModDevGradle é o 2.0.148.
- O código Minecraft comum fica em `shared/src/main/java`, não em `shared/src/minecraft/java`.
- As camadas são combinadas por prioridade: o arquivo do target mais específico substitui o do pai. `source-renames.txt` cobre as trocas simples de nomes da API. O que só as versões 1.x usam fica em `targets/1.21.1/src`, e `tools/verify-source-layers.mjs` confere isso.
- O fork não foi sincronizado com o RoadWeaver original.

## Resumo

- O resultado são **10 JARs**: 5 versões do Minecraft, 2 loaders em cada.
- Todas as versões pedidas têm Tectonic V3. Nenhuma ficou de fora.
- Não há bloqueio absoluto. Há [oito pontos fora do padrão](#o-que-sai-do-padrão), e dois deles vêm antes de qualquer porte: o trabalho não commitado e a defasagem em relação ao RoadWeaver original.
- O RoadWeaver original (MIT) já tem branches para 1.20.1 e 26.3. Elas servem de referência e reduzem bastante o trabalho.

## Matriz de targets

| Minecraft | Loaders | Tectonic V3 de referência | Java | Gradle |
|---|---|---|---:|---:|
| 1.20.1 | Forge, Fabric | 3.0.17 | 17 | 8.11.1 |
| 1.21.1 | NeoForge, Fabric | 3.0.28 | 21 | 8.11.1 |
| 26.1.2 | NeoForge, Fabric | 3.0.28 | 25 | 9.4.0 |
| 26.2 | NeoForge, Fabric | 3.0.28 | 25 | 9.5.1 |
| 26.3 | NeoForge, Fabric | 3.0.32 | 25 | 9.6.0 |

Suporte conferido no Modrinth em 2026-12-25.

- **26.1:** o target é o 26.1.2, como nos outros mods do workspace. O JAR do Tectonic para 26.1 cobre 26.1, 26.1.1 e 26.1.2. O nosso declara só 26.1.2 até as outras serem testadas.
- **26.3:** usar a 3.0.32 estável. A 3.1.0 está em beta e entra só como teste adicional.
- **Fora da matriz:** Forge 1.21.1 e NeoForge 1.20.1, porque o Tectonic V3 não existe neles. O Quilt só tem Tectonic V2.

### Dependências

| Dependência | 1.20.1 | 1.21.1 | 26.1.2 | 26.2 | 26.3 |
|---|---|---|---|---|---|
| Lithostitched (exigido pelo Tectonic) | 1.4.12 | 1.8.1 | 1.8.1 | 1.8.0 | 2.0.8 |
| Cloth Config | 11.1.165 | 15.0.166 | 26.1.170 | 26.2.171 | 26.3.172 |
| Fabric API | 0.92.13 | 0.116.19 | 0.155.5 | 0.161.2 | 0.170.0 |
| Mod Menu (Fabric, opcional) | 7.2.2 | 11.0.5 | 18.1.0-beta.2 | 20.0.5 | 21.0.3 |
| LWJGL do Minecraft | 3.3.1 | 3.3.3 | 3.4.1 | confirmar | 3.4.3 |
| Dynamic Trees (opcional) | Forge | NeoForge, Fabric | NeoForge (beta) | não há | não há |
| Touhou Little Maid (opcional) | Forge | NeoForge | não há | não há | não há |
| Oh The Trees You'll Grow (opcional) | sim | sim | sim | sim | sim |

São as versões mais recentes publicadas na data da consulta. Os pins finais são definidos em cada fase.

## O que sai do padrão

### 1. Todo o suporte ao Tectonic está sem commit

O último commit local, `acf6683`, é do RoadWeaver original. O trabalho do fork (versões 2.4.0 e 2.4.1) existe só no diretório: 29 arquivos modificados, mais classes, testes, docs e scripts não rastreados. Reorganizar pastas nesse estado pode causar perda. **Resolver na fase 0.**

### 2. O fork está atrás do original, que reorganizou os pacotes

O branch 1.21.1 do original está 9 commits à frente. De 360 classes comuns, só 60 continuam iguais e no mesmo caminho. A branch 26.3 do original nasceu dessa organização nova.

**Decisão recomendada:** sincronizar antes de criar a estrutura compartilhada. Sem isso, o código de 26.3 do original deixa de ser aproveitável de forma direta, e a sincronização futura teria de ser refeita em cinco versões.

### 3. O mod usa Architectury, e o padrão do workspace não

Os outros mods usam builds independentes com ModDevGradle e Fabric Loom. O Road Weaver usa Architectury Loom e embute a Architectury API.

O uso real é pequeno: 7 pontes `@ExpectPlatform` e 8 classes que chamam `Platform`. **Decisão:** substituir por uma interface própria de plataforma e remover a dependência.

### 4. O volume de código não permite copiar por versão

O add-on do Sophisticated mantém cerca de 190 a 200 classes em cada target. O Road Weaver tem 360 classes comuns e 46 mil linhas. Copiar isso cinco vezes tornaria cada correção inviável.

**Decisão:** seguir a estrutura do Sophisticated e acrescentar uma camada de código Minecraft compartilhado, com o reaproveitamento entre targets que o `hotbar-locker` já faz na família 26.x.

As branches do original mostram que isso é viável:

- 1.21.1 → 26.3, com OpenCL e mapa portados: 286 de 438 classes idênticas (65%).
- 1.21.1 → 1.20.1: 276 de 349 classes idênticas à base de onde o porte saiu (79%).

### 5. A integração atual com o Tectonic falha na 1.20.1

- `TectonicIdentity` lê o campo `Tectonic.CONFIG`. O Tectonic 3.0.17 não tem esse campo: usa `ConfigHandler.getState()`. O código atual lançaria `IllegalStateException` ao calcular a identidade do mundo.
- `ConfigNoise` tem 6 componentes na 3.0.17 e 7 nas versões novas, por causa de `smootherScaling`.
- A assinatura de `DataResult.getOrThrow` também muda no DataFixerUpper da 1.20.1.

### 6. O terreno da 26.2 e da 26.3 exige adaptação própria

- **26.2:** as funções de densidade do Tectonic passaram a transformar os filhos com `visitor.apply`, sem o `mapAll` antigo. O tratamento de `ConfigClamp` no nosso compilador depende dele.
- **26.3:** o original precisou de um compilador OpenCL novo, com outros tipos de nó. É a parte de maior risco do plano.
- **Tectonic 26.3 sem código-fonte público:** o repositório para na 3.0.25, de junho. A 3.0.32 precisa ser auditada pelo JAR.

### 7. O original já trata o Tectonic na 26.3

Os commits `df068c9` e `fadc5c3` do original incluem compatibilidade com o Tectonic. Antes de portar nossa integração para a 26.3, medir o que ainda falta neles. Se o original já passar nos nossos testes, usar a solução dele.

### 8. CI e publicação

- O plano do `mc-ci` tinha deixado o RoadWeaver de fora por ser fork de terceiro e ter a versão fixa no `build.gradle`. Decidido em 2026-12-26: o fork entra no `mc-ci` antes do porte, com `mod_version` em `gradle.properties`.
- O repositório do fork passa a ser `radaeli-mc-mods/mc-road-weaver-tec-3`, dentro da organização que guarda os segredos do CI.
- O projeto do fork no CurseForge é o [1779058](https://www.curseforge.com/minecraft/mc-mods/roadweaver-tec3). Nunca publicar no ID do original (1358489).
- Hoje o projeto publica só NeoForge 1.21.1. O CI compila e verifica o Fabric, mas ele só entra na publicação depois de validado em jogo.

## Arquitetura

```text
gradle.properties                     identidade e mod_version únicas
build.gradle                          coordenador: build-<id>, ci-<id>, buildAll, verifyAll
gradle/target-conventions.gradle      convenções comuns dos targets
common/                               regras em Java 17, sem Minecraft, com testes JUnit
shared/src/main/resources/            idiomas, ícones, kernels OpenCL
shared/src/minecraft/java/            código Minecraft que compila igual nas 5 versões
targets/<minecraft>/                  build independente, com wrapper próprio
targets/<minecraft>/src/              código específico da versão
targets/<minecraft>/<loader>/         entrada, rede, persistência, tela de config, mixins
.github/mod-pipeline.json             fonte única da matriz
tools/verify-jar.mjs                  inspeção dos JARs de produção
```

| Parte | Origem |
|---|---|
| `common`, `shared/resources`, `targets/<mc>/<loader>`, `verify-jar.mjs` | Add-on do Sophisticated |
| Fabric, 26.2, `target-conventions.gradle`, matriz em `mod-pipeline.json` | `hotbar-locker` |
| `shared/src/minecraft/java` | Novo, justificado no ponto 4 |

### Regras

- Cada classe tem **uma única origem** por compilação. Uma tarefa Gradle falha se o mesmo caminho aparecer em duas camadas.
- `common` não importa Minecraft, Mojang nem loaders. Hoje cerca de 100 classes (6,6 mil linhas) já atendem a isso.
- `shared/src/minecraft` compila com `release = 17`. A busca não encontrou uso de APIs do Java 21 no código comum.
- `targets/26.1.2/src` é a base da família 26.x. A 26.2 e a 26.3 reutilizam essa pasta e excluem só o que substituem.
- `targets/1.21.1/src` cumpre o mesmo papel para a 1.20.1.
- Uma classe só sobe para `shared` depois de compilar e passar nos testes em todas as versões.

### Ferramentas por target

| Target | Plugin |
|---|---|
| Forge 1.20.1 | ModDevGradle `legacyforge` 2.0.144, como no Sophisticated |
| NeoForge 1.21.1 | ModDevGradle 2.0.144 |
| NeoForge 26.x | ModDevGradle 2.0.148 |
| Fabric 1.20.1 | Fabric Loom 1.9.2 |
| Fabric 1.21.1 | O mesmo do target equivalente no `hotbar-locker` |
| Fabric 26.1.2 | Fabric Loom 1.15.5 |
| Fabric 26.2 e 26.3 | Fabric Loom 1.17.7, sem remapeamento |

### Contratos entre camadas

| Contrato | Função |
|---|---|
| `PlatformServices` | Mods carregados, pasta de config, cliente ou servidor, rede, permissões, persistência. Carregado por `ServiceLoader`. |
| `TectonicConfigAccess` | Lê a configuração efetiva do Tectonic. Escolhe pela forma da API presente, não pelo número da versão. |
| `TerrainSamplingBackend` | Amostragem CPU e OpenCL, com implementação própria onde o motor de densidade muda. |

Se o Tectonic instalado tiver uma API desconhecida, o mod registra o motivo e não reutiliza caches. Ele não deve derrubar o mundo.

### O que não pode mudar

- `modId` `roadweaver`, namespaces, IDs de rede e de recursos.
- Nomes e formatos dos dados salvos e dos arquivos de config na 1.21.1.
- Tectonic opcional, com fallback de OpenCL para CPU.
- Créditos e licença MIT do original, inclusive no `NOTICE`.

Abrir um mundo de uma versão do Minecraft em outra não faz parte deste plano.

### Nome dos artefatos

`roadweaver-tec3-<mod_version>+<minecraft>-<loader>.jar`

Hoje a versão inclui o Minecraft (`2.4.1-1.21.1`). Ela passa a ser só `2.4.1`, em `gradle.properties`.

## Fases

Cada fase fecha com os targets anteriores ainda passando. Depois da fase 3, as fases 4 e 5 são independentes entre si.

### Fase 0 — Proteger o trabalho atual

1. Revisar e commitar o trabalho pendente em um branch próprio, em commits separados: integração, testes, docs e scripts.
2. Conferir a pasta `New folder` antes de decidir o que fazer com ela.
3. Gerar os dois JARs atuais e guardar hashes, lista de conteúdo e resultado dos testes como baseline.
4. Rodar os sete cenários de `scripts/validate-tectonic.ps1`.

**Aceite:** diretório limpo, trabalho enviado ao remoto e baseline registrado.

### Fase 1 — Sincronizar com o RoadWeaver original

**Adiada em 2026-12-26**, por decisão do Lucca: a última versão do original é beta. Reavaliar antes da fase 2.

1. Adicionar o original como remote e integrar `1.21.1-Architectury` até `2162847`.
2. Reaplicar a integração com o Tectonic nos pacotes novos.
3. Comparar com o baseline. Diferenças de comportamento vindas do original entram no changelog.

**Aceite:** testes e os sete cenários passam. Um mundo criado com a 2.4.1 abre com as estradas preservadas.

### Fase 2 — Preparar a 1.21.1, ainda no build atual

1. Mover a identidade para `gradle.properties`, onde a versão já fica.
2. Criar `PlatformServices` e substituir `@ExpectPlatform` e `Platform`.
3. Remover a Architectury API dos JARs.
4. Separar as regras puras em `common`.
5. Isolar o acesso ao Tectonic em `TectonicConfigAccess`.
6. Unificar as classes quase iguais dos dois loaders, como a tela de config de 712 linhas em cada um.

**Aceite:** mesmo comportamento da fase 1, sem nenhuma referência a `dev.architectury` no código ou nos JARs.

### Fase 3 — Estrutura compartilhada e migração da 1.21.1

1. Criar coordenador, convenções, `shared`, `targets/1.21.1` e `mod-pipeline.json`.
2. Migrar NeoForge e Fabric 1.21.1 para ModDevGradle e Fabric Loom.
3. Refazer o empacotamento do OpenCL. No NeoForge, a biblioteca fica em pacote realocado. No Fabric, vai embutida com os nativos.
4. Portar as verificações atuais (`verifySamplingPackaging`, `verifyLwjglPackaging`) para `verify-jar.mjs`.
5. Adaptar o validador de terreno para receber o target como parâmetro.
6. Remover o build Architectury só depois de os JARs novos passarem.

**Aceite:** os dois JARs novos equivalem aos da fase 2 em conteúdo e comportamento. Cliente e servidor dedicado iniciam nos dois loaders.

### Fase 4 — 1.20.1: Forge e Fabric

Referência: branch `1.20.1-new` do original (2.3.2).

1. Criar `targets/1.20.1` reutilizando a base da 1.21.1.
2. Adaptar rede, persistência, criação de `ResourceLocation`, codecs e registros.
3. Usar as pastas de dados no plural (`structures`, `loot_tables`, `advancements`, `tags/items`). Conferir se os templates NBT são de versão compatível com a 1.20.1.
4. Implementar `TectonicConfigAccess` para `ConfigHandler.getState()` e aceitar o `ConfigNoise` de 6 componentes.
5. Fixar o LWJGL OpenCL em 3.3.1.
6. No Forge, validar refmap, reobfuscação e os nomes SRG usados por reflexão.
7. No Fabric, validar a reflexão com os nomes intermediários no JAR de produção.

**Aceite:** quatro targets passando, com os cenários de Tectonic 3.0.17 nos dois loaders.

### Fase 5 — 26.1.2: NeoForge e Fabric

Não há branch do original para 26.1. Usar a da 26.3 como guia e conferir cada API na 26.1.2.

1. Criar `targets/26.1.2/src` como base da família.
2. Adaptar `ResourceLocation` → `Identifier`, telas, entrada de mouse e teclado, texturas do mapa, permissões e dados salvos.
3. Revisar todos os mixins. Os principais alvos são `Beardifier`, `MinecraftServer`, `CreateWorldScreen` e `LevelLoadingScreen`.
4. Conferir as chaves de paleta dos templates de estrutura, apontadas como diferentes na [issue 100 do original](https://github.com/shiroha-233/RoadWeaver/issues/100).
5. Manter mixins de compatibilidade só para mods que existem na versão.

**Aceite:** seis targets passando, com mapa, editor de presets e geração validados no cliente.

### Fase 6 — 26.2: NeoForge e Fabric

1. Criar `targets/26.2` sobre a base 26.1.2.
2. Adaptar o leitor de funções de densidade ao novo modelo de transformação.
3. Confirmar a versão do LWJGL.
4. Remover a compatibilidade com Dynamic Trees deste target.

**Aceite:** oito targets passando, com alturas CPU e OpenCL iguais.

### Fase 7 — 26.3: NeoForge e Fabric

Referência: branch `26.3-Architectury` do original (2.3.4 beta).

1. Auditar o JAR do Tectonic 3.0.32 e registrar as diferenças para a 3.0.28.
2. Rodar nossos cenários no original 2.3.4 e listar o que ainda falha.
3. Portar a amostragem CPU primeiro. O target pode ser aceito só com CPU.
4. Portar o OpenCL depois, a partir do compilador do original.
5. Testar com Lithostitched 2.x e, como extra, com Tectonic 3.1.0 beta.

O mapa 3D e o preditor de terreno do original são funções novas e ficam fora: a meta é ter as mesmas funções em todas as versões. Se o preditor for necessário para a amostragem, incluir também a licença MIT do DHTurbo.

**Aceite:** dez targets passando. Se o OpenCL não atingir paridade, ele fica desativado na 26.3, com o motivo visível no diagnóstico.

### Fase 8 — CI, documentação e release

1. Completar a matriz de `.github/mod-pipeline.json` com os dez targets.
2. Atualizar README, guias e `mod-docs` com a skill `mod-docs-sync`, incluindo a tabela de versões.
3. Preparar changelog voltado ao jogador e versão com a skill `release-versioning`. Começar por um beta.

**Aceite:** dez JARs gerados pelo CI, verificados e com metadados corretos.

## Validação

| Verificação | Onde roda |
|---|---|
| JUnit de `common` e origem única de cada classe | Uma vez |
| Build e inspeção do JAR | 10 targets |
| Servidor dedicado inicia e gera uma estrada | 10 targets |
| Sem Tectonic instalado | 10 targets |
| Cenários de Tectonic: padrão, config alterada, altura, `minY`, ultrasmooth | 10 targets |
| Cenário `smootherScaling` | Todos, menos 1.20.1 |
| Paridade CPU e OpenCL | Todos com OpenCL, em máquina com GPU FP64 |
| Mundo existente reabre sem perder estradas | 1.21.1 com mundo da 2.4.1; demais com mundo do próprio target |
| Mapa, configurações e presets no cliente | Manual, 10 targets |

O CI não tem GPU. A paridade do OpenCL depende de execução local.

O `verify-jar.mjs` confere nome, metadados, versão do bytecode, mixins, refmap onde houver, licenças, empacotamento do LWJGL e ausência de classes de teste, do Tectonic e de outro loader.

## Riscos

| Risco | Tratamento |
|---|---|
| Conflitos grandes na sincronização | Fase 1 isolada e comparada com o baseline |
| Motor de densidade da 26.3 | CPU primeiro, OpenCL opcional |
| Tectonic 26.3 sem fonte público | Auditoria do JAR e testes com o JAR real |
| Conflito de versão do LWJGL embutido | Versão por target, verificada no JAR e no cliente |
| Tectonic 1.20.1 parado na 3.0.17 | Fixar e documentar essa versão |
| Correção feita em um target e esquecida em outro | Código em `shared` por padrão e `verifyAll` antes de release |

## Decisões pendentes

| Decisão | Recomendação |
|---|---|
| Quando sincronizar com o original | Adiado; antes da estrutura compartilhada |
| Remover a Architectury | Sim, para seguir o padrão do workspace |
| Levar o mapa 3D da 26.3 | Não neste plano |

## Fontes

- [Tectonic no Modrinth](https://modrinth.com/mod/tectonic/versions) e [código-fonte](https://github.com/Apollounknowndev/tectonic)
- [RoadWeaver original](https://github.com/shiroha-233/RoadWeaver), branches `1.21.1-Architectury`, `1.20.1-new` e `26.3-Architectury`
- `sophisticated-backpack-is-addon/docs/MULTILOADER.md`
- `hotbar-locker/docs/plano-multiloader-multiversao.md` e `hotbar-locker/docs/development.md`
- [Compatibilidade atual com o Tectonic 3](tectonic-v3-compatibility.md)
