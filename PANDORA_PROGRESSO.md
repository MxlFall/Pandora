# Pandora · reconstrução 0.39

## Planejamento da atualização (lista principal — reconstruída pelo ChatGPT, adotada em 19/12/2026)

Versão alvo da atualização: **0.40 (build 86)**, partindo da 0.39 (build 85).
Legenda: 🟢 implementado no código · 🟡 iniciado/parcial ou aguardando validação · ⚪ pendente.
A lista abaixo é a referência principal de acompanhamento, independentemente de
quem estiver programando. Observações de verificação do Vibe estão no final da seção.
A [vistoria final de 19/12/2026](docs/VISTORIA_FINAL_0.40.md) detalha os bloqueios
antes do APK Signed; os itens 🟢 significam implementação no código, não validação em aparelho.

### Grupo 1 — Gerenciador de arquivos e desempenho
| Trabalho | Estado |
|---|---|
| Otimização da abertura de pastas | 🟢 |
| Listagem e ordenação em segundo plano | 🟢 |
| Renomeação em segundo plano | 🟢 |
| Criação de arquivos em segundo plano | 🟢 |
| Preservação da posição de rolagem | 🟢 |
| Otimização da atualização das pastas | 🟢 |
| Seleção por toque longo | 🟢 |
| Seleção arrastando o dedo | 🟢 |
| Rolagem automática durante seleção | 🟢 |
| Seleção em lote por intervalo | 🟢 |
| Inverter e limpar seleção | 🟢 |
| Cache persistente de miniaturas | 🟢 |
| Miniaturas APK e XAPK | 🟢 |
| Miniaturas PSD e PSB | 🟢 |
| Miniaturas SVG e SVGZ | 🟢 |
| Otimização do consumo de memória | 🟡 |
| Desempenho da renomeação em lote | 🟢 |
| Revisão das operações de copiar e mover | 🟢 |
| Central de operações em segundo plano | 🟢 |
| Até três operações simultâneas | 🟢 |
| Progresso e cancelamento de operações | 🟡 |
| Revisão da compactação e extração | 🟢 |
| Revisão da lixeira e exclusão | 🟢 |
| Validação de desempenho no Moto E7 | ⚪ |

### Grupo 2 — Galeria e visualizadores
| Trabalho | Estado |
|---|---|
| Estrutura da galeria | 🟡 |
| Pastas com capas e contagem | 🟡 |
| Otimização do carregamento de mídias | 🟡 |
| Carregamento progressivo de miniaturas | 🟡 |
| Integração com o cache do explorador | 🟡 |
| Filtros por tipo de mídia | 🟡 |
| Modos de visualização e colunas | 🟡 |
| Proporção original e quadrada | 🟡 |
| Seleção avançada na galeria | 🟢 |
| Integração entre galeria e gerenciador | 🟡 |
| Visualizador unificado de mídias | 🟡 |
| Zoom, rotação e gestos | 🟡 |
| Visualização em tela cheia | 🟡 |
| Navegação entre imagens | 🟡 |
| Editor de imagens | 🟡 |
| Visualizador PSD/PSB/IPV com painel de camadas e exportação PNG | 🟢 |
| Revisão dos controles de vídeo | 🟡 |
| Gestos de brilho e volume | 🟡 |
| Miniplayer de vídeo | 🟡 |
| Padronização dos menus | 🟡 |
| Fidelidade funcional à Galeria de referência | 🟡 |

### Grupo 3 — Biblioteca e leitores
| Trabalho | Estado |
|---|---|
| Estrutura da biblioteca | 🟡 |
| Ordenação natural das páginas ZIP/CBZ | 🟢 |
| Leitores CBR e CBZ | 🟡 |
| Suporte CB7 e CBT | 🟢 |
| Leitor PDF | 🟡 |
| Leitor EPUB | 🟡 |
| Leitor DOCX | 🟡 |
| Suporte FB2 | 🟢 |
| Modos de leitura | 🟡 |
| Zoom e navegação entre páginas | 🟡 |
| Menu inferior com navegação entre páginas e arquivos | 🟢 |
| Exportação de páginas | 🟡 |
| Marcadores de leitura | 🟢 |
| Progresso de leitura | 🟡 |
| Capas dos livros e quadrinhos | 🟡 |
| Organização por coleções | 🟢 |
| Otimização de arquivos grandes | 🟡 |
| Revisão completa dos leitores | 🟡 |

### Grupo 4 — Música e áudio
| Trabalho | Estado |
|---|---|
| Estrutura do módulo de música | 🟡 |
| Organização por artistas e álbuns | 🟡 |
| Capas de álbuns | 🟡 |
| Reprodução de áudio | 🟡 |
| Reprodução em segundo plano | 🟡 |
| Miniplayer | 🟡 |
| Listas de reprodução | 🟡 |
| Fila de reprodução | 🟡 |
| Revisão dos formatos de áudio | ⚪ |
| Editor de metadados baseado no iTag | 🟡 |
| Edição de capas e informações | 🟡 |
| Padronização do reprodutor | ⚪ |
| Otimização do consumo de recursos | ⚪ |
| Validação completa do módulo | ⚪ |

### Grupo 5 — Integração e acabamento geral
| Trabalho | Estado |
|---|---|
| Identidade visual do Pandora | 🟢 |
| Logos e ícones principais | 🟢 |
| Organização da tela inicial | 🟢 |
| Padronização dos menus | 🟡 |
| Padronização das barras de ferramentas | 🟡 |
| Padronização dos modos de seleção | 🟡 |
| Integração entre os módulos | 🟡 |
| Revisão dos favoritos | 🟡 |
| Revisão do módulo de aplicativos | 🟡 |
| Revisão do conversor | 🟡 |
| Revisão dos arquivos compactados | ⚪ |
| Revisão do armazenamento interno e SD | 🟡 |
| Eliminação de funções redundantes | 🟡 |
| Correção de funções sem funcionamento | 🟡 |
| Otimização geral da interface | 🟡 |
| Revisão de permissões | 🟡 |

### Grupo 6 — Validação e lançamento
| Trabalho | Estado |
|---|---|
| Recuperação da base 0.39 | 🟢 |
| Automação das verificações do GitHub | 🟢 |
| Compilação Kotlin | 🟢 |
| Testes JVM executados pelo CI | 🟢 |
| Preservação da identidade e configuração de assinatura | 🟡 |
| Correção e validação no Android 10 | 🟡 |
| Validação no Android 15 | ⚪ |
| Testes de regressão | 🟡 |
| Testes de desempenho no Moto E7 | ⚪ |
| Testes com grandes quantidades de arquivos | ⚪ |
| Verificação de consumo de memória | ⚪ |
| Consolidação das branches | ⚪ |
| Atualização para versão 0.40 | ⚪ |
| Geração do APK assinado | ⚪ |
| Publicação da atualização | ⚪ |

**Verificações do Vibe sobre itens desta lista (19/12/2026):**
- **Grupo 1 concluído no código (19/12/2026):** operações de copiar/mover com
  verificação SHA-256 e publicação atômica, central de operações com pool de 3
  workers e notificação de progresso/cancelamento, compactação/extração segura e
  lixeira recuperável integrados. Removido o `FileTransferEngine.kt`, código morto
  sem uso. **Único item do grupo 1 pendente: validação de desempenho no Moto E7,
  no fim da atualização, após a geração do APK.**


- **Grupo 5 — favoritos e acabamento (19/12/2026):** a lógica de favoritos foi
  unificada entre explorador, Galeria e módulos. Nos módulos, a ação agora alterna
  entre adicionar e remover, inclusive em seleção múltipla; seleções mistas preservam
  os favoritos já existentes e não duplicam entradas. Os rótulos da barra e do menu
  acompanham o estado atual. Nenhum arquivo é apagado por essa ação.
  `docs/HATCHABLE_ANDROID_INTEGRACAO.md` foi marcado como histórico, pois o
  `web-preview/hatchable` não existe mais na arquitetura atual.
  Verificações: sintaxe de todos os scripts JS e
  `node app/src/test/js/visual-regression.cjs` aprovados localmente, incluindo os
  novos casos de favoritos. No GitHub, [checks e testes JVM](https://github.com/MxlFall/Pandora/actions/runs/50559397001)
  e [build do APK de depuração](https://github.com/MxlFall/Pandora/actions/runs/50559397020)
  passaram no commit `a6d2e3e`. Playwright não está instalado no ambiente local;
  teste de interface no WebView e validação em aparelho continuam pendentes. Sem
  alteração de versão, assinatura, release ou merge na `main`.
- **Grupo 5 — Aplicativos (19/12/2026):** a listagem de aplicativos instalados
  passou a usar uma consulta em lote de `PackageInfo`, em vez de consultar a versão
  individualmente para cada pacote. O cache de ícones não é mais despejado a cada
  atualização, reduzindo trabalho e recarregamento em aparelhos modestos. Os runs
  [50559794120](https://github.com/MxlFall/Pandora/actions/runs/50559794120) (checks,
  compilação Kotlin e testes JVM) e
  [50559794126](https://github.com/MxlFall/Pandora/actions/runs/50559794126)
  (APK de depuração) passaram no commit `7af1d4e`. A listagem e o backup continuam
  precisando de validação visual e funcional em aparelho real.
- Grupo 2, "Seleção avançada na galeria" (⚪ na lista): já existe no código
  (toque longo, arraste e intervalo) e passou nos testes de instrumentação do CI
  (`selection-runtime`). Na prática está 🟢 no código; falta validação no Moto E7.
- Grupo 3, "Suporte FB2", "Suporte CB7 e CBT" e "Marcadores de leitura" (⚪ na
  lista): já existem no código (`PandoraBookReader`, `PandoraArchiveFormats` e
  prefs de marcadores do leitor). Provavelmente mais avançados que a marcação.
- Grupo 1, "Rolagem automática durante seleção": implementada (código compila);
  validação em aparelho pendente.
- Nenhum item foi considerado concluído só por compilar: itens 🟢 de código ainda
  dependem da validação em aparelho para fechar o grupo.

## Continuidade 21/12/2026 — etiquetas locais do gerenciador

- Implementadas no código etiquetas pessoais persistidas em `localStorage`
  (`pandora.file-tags.v1`), sem alterar nomes, bytes ou metadados dos arquivos.
  A edição está disponível na seleção do explorador, na pasta atual, na Galeria,
  nos favoritos e nos módulos; as propriedades exibem as etiquetas comuns e as
  linhas têm um indicador compacto. Limites: 20 etiquetas por item, 40 caracteres
  por etiqueta e 5.000 itens etiquetados. A Lixeira e entradas internas de compactados não
  recebem a ação.
- As etiquetas acompanham os fluxos nativos de renomeação e movimento que já
  retornam novos caminhos; favoritos, listas, regras e visualizador também foram
  mantidos alinhados nesse remapeamento. Renomeações externas ao Pandora e a
  exclusão definitiva ainda podem deixar metadados órfãos; isso fica explícito
  como limitação, não como sucesso simulado.
- Arquivos alterados: `app/src/main/assets/pandora/app.js`,
  `android-adapter.js`, `style.css` e `app/src/test/js/visual-regression.cjs`.
- Validação local executada em 21/12/2026: `node --check` nos scripts alterados,
  `node app/src/test/js/visual-regression.cjs` e `git diff --check`, todos
  aprovados, incluindo persistência, limites, remoção, união de etiquetas em
  colisão de caminhos e remapeamento.
- Na varredura de fallbacks, "Analisador de espaço" e "Janelas" foram ocultados
  quando não existe bridge Android, eliminando botões sem ação no preview; os
  recursos nativos continuam visíveis e ativos. Testes de renderização com e sem
  `PandoraAndroid` foram acrescentados à regressão JS. A persistência de etiquetas
  também passou a ser atômica: falha de `localStorage` não altera o estado em
  memória, com teste de quota adicionado.
- A compilação Android, os testes JVM, os smokes nas APIs 29/35 e a validação no
  Moto E7 continuam pendentes na CI/dispositivo. Nenhum APK signed intermediário,
  release, merge na `main`, alteração de versão ou assinatura foi feito.

## Sessão Vibe — branch `vibe/pandora-039-3f2f4d` (19/12/2026)

Base: topo de `reconstrucao/pandora-0.39` (autorizado pelo mantenedor). Branches
anteriores preservadas como segurança; nenhum merge na `main`, nenhuma versão ou
APK publicado, assinatura intacta.

Incorporado seletivamente desta sessão:

- **Explorador Compose (`LocalExplorerActivity`)**: listagem, metadados e
  ordenação em `Dispatchers.IO`; renomear/criar em I/O; `FileObserver` com
  debounce de 350 ms; seleção com toque longo, arraste centralizado no contêiner
  (ativação por `onLongClick`, consumo de eventos só após ativação, auto-scroll
  nas extremidades) e modo intervalo cumulativo (`ExplorerSelection.rangeUnion`)
  com inverter/limpar. Testes JVM em `ExplorerSelectionTest`.
- **Miniaturas (`FilePreview`)**: cache em disco LRU por bytes (32 MiB), chave
  com path+tamanho+mtime+dimensão+versão do gerador, escrita atômica,
  geração única por chave e máx. 2 decodes simultâneos; APK, XAPK, PSD/PSB,
  documentos e **SVG/SVGZ rasterizado com androidsvg** (dependency existente),
  sobre bytes validados por `PandoraSvgPreview`.
- **Biblioteca**: a ordenação natural de ZIP/CBZ exclusiva da branch biblioteca
  já existe na 0.39 em forma mais avançada (`PandoraDocumentFormats.comparePages`);
  nada foi sobrescrito.
- **CI**: `cleanup-old-apks.yml` portado da `main`; `android-checks.yml` ajustado
  para executar automaticamente em pushes na branch de desenvolvimento
  (`compileDebugKotlin` + testes unitários), eliminando a dependência de
  `workflow_dispatch` manual.
- PR #3 (base biblioteca) permanece como registro da sessão anterior; o
  trabalho corrente continua nesta branch.

Validação: **compilação Kotlin e 189 testes unitários em sucesso** no
`Pandora Reconstruction Checks` automático a cada push (run 50525359233).
Validações feitas pela CI: `compileDebugKotlin`, `compileDebugUnitTestKotlin` e
`testDebugUnitTest`. Validação em aparelho (Moto E7) pendente.

### Referências externas analisadas (19/12/2026)

APKs recebidos via links do Google Drive (download estático no ambiente; sem
execução/emulador). Análise por parsing do AndroidManifest binário (AXML) e
listagem de conteúdo — sem decompilação de código.

- **RS File Manager 2.3.2.tv** (`com.edili.filemanager`, XAPK): módulos de
  seleção, ZIP, player de áudio, visualizador de imagem, FTP, USB/OTG, análise
  de armazenamento, ocultar arquivos, multi-janela, temas, histórico, detalhes,
  transferência, web share e editor Ace embutido nos assets. Usa ads,
  Firebase e Dropbox — padrões que o Pandora não adota (offline/privacidade).
- **EX File Manager 1.6.2** (`com.ace.ex.file.manager`, XAPK): mesma linhagem
  arquitetural do RS (prefixo Ace), com módulos equivalentes e lixeira de
  limpeza (`AceTrashCleanActivity`).
- **Galeria 6.28.1** (`com.simplemobiletools.gallery.pro`, Simple Gallery Pro —
  **open source GPL**): `ViewPagerActivity` (navegação paginada entre mídias),
  `NewPhotoFetcher` (carga progressiva por serviço), `SearchActivity`,
  `IncludedFoldersActivity`/`ExcludedFoldersActivity`/`HiddenFoldersActivity`
  (filtros de pastas), `PanoramaPhotoActivity`/`PanoramaVideoActivity` (360°),
  `NewPhotoEditActivity`/`NewVideoEditActivity`/`EditActivity` (edições) e
  `PhotoVideoActivity`/`VideoPlayerActivity`. Como é open source, padrões de
  código podem ser consultados no repositório do projeto original, respeitando
  a licença; nenhum código foi copiado para o Pandora.

Essas referências orientam os grupos de galeria/visualizador sem copiar código
proprietário e preservando a identidade visual do Pandora.

- Correção de build relacionada: adicionado o repositório JitPack em
  `settings.gradle.kts` para resolver `com.github.junrar:junrar`, cuja ausência
  causava falha intermitente em `checkDebugAarMetadata` quando o cache do CI
  estava incompleto.

### Grupo Galeria — filtro de pastas excluídas (19/12/2026)

Implementado inspirando-se no Simple Gallery (`ExcludedFoldersActivity`):

- Nova opção **“Pastas da galeria”** no menu da galeria, com diálogo para
  excluir a pasta atual (e subpastas) da visualização e remover exclusões.
- Preferência persistida em `localStorage` (`pandora.gallery.excludedFolders`),
  com `galleryExcludedRevision` incluída na chave do cache de `galleryMedia`.
- Filtro de prefixo de caminho aplicado em `galleryMedia` (adaptador Android) e
  na árvore de demonstração (`walk`), sem alterar o índice nativo.
- Sintaxe compatível com o WebView 74 (sem `?.`/`??`); validação de lógica do
  filtro executada em Node e `node --check` nos dois arquivos alterados.

Demais prioridades do grupo (desempenho, miniaturas, cache, seleção avançada,
visualizadores, edição e padronização) já estavam implementadas e validadas na
base 0.39 — ver seção de revisão abaixo. Pendência real: validação em aparelho.

### Revisão da Galeria e visualizadores (grupo amplo, 19/12/2026)

Referências APKs externas (RS File Manager, EX File Manager, Galeria) não foram
anexadas acessívelmente nesta sessão; Usei como referências internas
(`docs/REFERENCIA_EX_*.md` e histórico deste documento).

Achados da revisão estrutural na base 0.39:

1. **Desempenho/carregamento progressiva:** `PandoraMediaIndex` já implementa
   índice MediaStore em dois estágios com cache em disco, fallback de sistema de
   arquivos limitado e publicação incremental com cancelamento por interrupted;
   `PandoraModuleIndex` segue o mesmo padrão para módulos. Nenhum reescrita feita.
2. **Miniaturas:** adaptador JS usa IntersectionObserver com fila, cancelamento
   por epoch e reutilização de URLs; bridge nativo tem cache em memória+disco,
   cooldown e limitador de decodes. Mantido.
3. **Seleção na galeria:** toque longo, arraste e intervalo já implementados no
   JS (`startLongPress`/`moveLongPress`, `selectRangeTap`) e cobertos por testes
   de instrumentação real (`selection-runtime.cjs`, incluindo galeria e ZIP).
4. **Visualizador nativo (`PandoraMediaActivity`):** cache de imagens preparadas
   limitado com recycling, tokens de geração para cancelamento, executors com
   interrupted e salvamento de posição com throttle. Mantido.
5. **Dados:** `meta()` do Android retorna metadados reais (ou zero em falha); os
   valores fictícios por hash existem apenas no preview web, fora do APK.
6. **Funções decorativas:** removidos os dois itens de menu "Compactar (em
   desenvolvimento)" do `LocalExplorerActivity` (menus de opções e de seleção).
   Demais mensagens "indisponível" são tratamento de erro legítimo.

Pendências deste grupo: validação em aparelho e Novos gargalos só
devem ser atacados com perfilagem no Moto E7, não por reescrita preventiva.

Notas técnicas da rodada de CI:

- `boundsInRoot`/`positionInRoot` são extensões de `androidx.compose.ui.layout`
  e exigem import explícito; `scrollBy` não existe no Foundation resolvido pelo
  Compose BOM 2024.12.01 — o auto-scroll usa `layoutInfo` + `scrollToItem`
  (avanço item a item a cada 70 ms) e `scope.launch` com receiver explícito.
- Um teste de `ExplorerSelection` foi corrigido: com alvo desconhecido, a função
  retorna o próprio alvo (comportamento documentado).

## Continuidade 17/12/2026 — ChatGPT, Grupo 1 (parcial)

- Base: `95d7fdd3` na branch `reconstrucao/pandora-0.39`. Preservados commits do Claude e interface atual.
- Renomeação local: recuperação em duas fases para evitar sobrescrever arquivos em trocas de nomes; checagem de colisões, caminhos, links simbólicos e tamanho em UTF-8; preservação de arquivos temporários com indicação de recuperação parcial quando o sistema impede a restauração.
- Explorador nativo legado: ordenação natural com pastas primeiro; metadados de tamanho/data consultados uma vez por item em vez de repetidamente no comparador.
- Interface Android/WebView: evita ordenar a seleção duas vezes, corrige o título do diálogo, bloqueia nomes repetidos e operações sem alterações antes de chamar o Android; remapeamento de caminhos por mapa.
- Adicionados testes de regressão JVM para rollback, colisão externa, operação sem alterações e ordenação; verificação de título no teste JS. Ainda não executados no CI Android. Nenhuma alteração de versão, assinatura ou workflow; nenhum APK gerado.
- Listagem principal: uma consulta de atributos por item quando suportada, reaproveitada na classificação e no registro de miniaturas; propriedades reutilizam modelo de formato; pesquisa evita recompilar regex e consultar tamanho de itens não correspondentes. Novo teste JVM para metadados de arquivos, pastas e ausentes.
- Cópia local: reutiliza buffer entre gravação e verificação; mantém SHA-256 e todas as barreiras de integridade. Não há medição de ganho em aparelho.
- Validação isolada: 9 cenários passaram em Kotlin/JVM 1.9 (ordenação/numeração, troca de nomes, rollback, colisão externa, operação sem alterações, alvos duplicados, metadados de arquivo/pasta/ausente e ordenação do explorador). Os quatro arquivos Kotlin utilizados foram conferidos por SHA de blob com o GitHub; apenas a classe de preferências Android recebeu um stub local não incluído no projeto. A sintaxe dos dois JS alterados e do teste JS também passou no parser; não houve execução de UI ou Android CI. Commits de implementação: `b49d36bb` e `eb2d6a0a`.
- Continuidade: criação de texto local por arquivo temporário, publicação somente após gravação, validação anterior a qualquer criação; cache de pastas invalidado apenas nos caminhos afetados por cópia/movimentação; tentativa de colar em mesma pasta preserva seleção; recuperação da área de transferência usa lista de itens ainda pendentes e não restaura uma operação antiga sobre seleção mais recente. Falhas de pré-verificação devolvem os nomes para nova tentativa. Seis verificações isoladas do helper JS passaram; sintaxe JS verificada. Novos testes JVM adicionados para criação de itens, texto excessivo, colisões e nomes inválidos. Validação isolada em Kotlin/JVM: cinco cenários aprovados, inclusive colisão com link simbólico quebrado, utilizando os três arquivos Kotlin conferidos por SHA de blob. Compilação Android e testes SAF/em aparelho ainda pendentes.
- Grupo 1 (continuação): seleção por intervalo no explorador de arquivos, com dois toques e preservação das marcações anteriores; desativação pelo menu. Renomeação em lote com opção Somente números, zeros à esquerda e extensão opcional; numeração decimal sem BigInt. Reativada reprodução de seleção de áudio pelo player compartilhado (até 500 faixas), sem duplicar o motor. Verificados parser JS e 46 assertions isoladas do teste de regressão JS, executadas com os fontes atuais em memória; não equivale a testes de interação WebView/Android. Nenhum APK ou alteração de versão.
- Miniaturas (continuação do Grupo 1): intervalo de 15 s após falha de decodificação, limitado a 512 registros em memória, sem bloquear recursos RPG que possam receber chave; interrupções e falta de memória não são memorizadas como falhas. Evita repetir varredura do cache em disco sem nova gravação. Explorador utiliza capas/miniaturas nativas já disponíveis para CBR/CB7/CBT e MP3/M4A/FLAC/OGG/OPUS com ícone de fallback. Testes JVM adicionados para expiração, capacidade e invalidação. Sintaxe do JS conferida; Android e ganho em dispositivo ainda não validados.
- Grupo 1 (menus e propriedades): seleção manual, intervalo e extensão agrupados no submenu Selecionar; diálogo Renomear em lote com fechamento consistente. Propriedades de arquivos e Lixeira calculadas em worker próprio, com estado de carregamento, dados reais de permissão e contagem parcial sinalizada. Confirmação de exclusão contabiliza pastas selecionadas diretamente a partir do Android. 51 verificações isoladas JS aprovadas, sem execução de Android. Confirmação de exclusão do explorador clássico já estava compacta; preservada.
- Grupo 2 (Galeria): fechamento da imagem somente com gesto para cima e sem zoom; retorno do dedo para baixo cancela o fechamento. Favoritar/desfavoritar seleção diretamente da Galeria, compartilhando os favoritos do gerenciador; propriedades de múltiplas mídias sem lista de nomes; GIF animado disponível também nos modos lista/compacto. 56 verificações JS isoladas aprovadas; testes JVM do gesto adicionados, ainda não executados. Grupo 3 será trabalhado em branch separada para posterior integração, sem alterar assinatura/versão.
- Galeria: eliminadas chamadas remanescentes a funções de agrupamento removidas que poderiam interromper a renderização das mídias. Álbuns hierárquicos agregados por pasta distinta, com capa padrão e data da mídia mais recente; ordenação secundária por nome. Evitada publicação parcial duplicada no último lote. Índice nativo reaproveita atributos e caminhos canônicos das raízes, preservando verificações de acesso. 65 verificações JS isoladas aprovadas; ganho real, renderização WebView e compilação Android ainda pendentes. Biblioteca em branch separada do Claude.
- Grupo 3 (assumido pelo ChatGPT): CBR passa a usar o leitor por arquivo temporário já utilizado em CB7/CBT, sem manter duas cópias da página em arrays na memória. Ordem natural compartilhada entre páginas, capas e compactados, inclusive números longos; incorporada a intenção da correção do Claude `1c0018c`, sem substituir este histórico. CBR utiliza as mesmas validações e limites do backend RAR compartilhado (não acrescenta suporte RAR5, senha ou volumes). Testes de ordem e roteamento adicionados, não executados; compilação e leitura de amostras reais pendentes.
- Biblioteca: leitura de texto UTF-16 LE/BE preserva pares substitutos (por exemplo emojis) que cruzam a fronteira de páginas de 32 KiB, sem duplicação do segundo caractere; testes de regressão adicionados para ambas as ordens de bytes. Ainda não executados no CI Android.
- Revisão do relatório Claude de 17/12: item 5, miniaturas ZIP sem senha agora usam duas leituras limitadas da entrada (dimensões e decodificação amostrada), sem arrays com a imagem compactada inteira; mesmos limites de expansão, dimensões, lote e formato de saída. Backends protegidos e outros compactados preservados. Itens 1/2: o fluxo principal LocalFileOperations/PandoraSafStorage já move pastas e publica cópias temporárias; FileTransferEngine é outro fluxo, a revisar antes de mudar. Item 4: rejeição de entradas duplicadas mantida por segurança até existir política inequívoca para leitura e operações de escrita. Compilação e teste de miniaturas no dispositivo pendentes. Rede e autenticação de pastas são escopos distintos; não incluídos automaticamente.
- Validação antecipada (relatório Claude, itens 15/17): workflow independente android-checks.yml para sintaxe JS, regressões, compilação Kotlin e testes JVM da reconstrução, sem assemble de APK nem segredos de assinatura. Diagnóstico de falha no teste de upgrade coleta screenshot, XML, logcat, WebView e atividade no emulador descartável, preservando o status original de erro. A execução do novo CI depende do GitHub; ainda sem resultado. Não alterada a versão ou assinatura.
- CI de reconstrução confirmado verde no run 50123452615 (commit 8f8db917): compilação Kotlin, regressões JS e testes JVM aprovados. Não equivale a teste de aparelho ou upgrade.
- Correção solicitada pelo Max: removido gesto de brilho e respectiva opção das imagens; deslizar para cima em qualquer área livre da imagem sem zoom fecha o visualizador, sem faixa lateral reservada para brilho. Mantidos os gestos de brilho/volume dos vídeos, pinça e zoom por toque duplo. Nova execução CI e teste de interação pendentes.
- CI verde no run 50124123542, commit 8ad75e97 (correção do gesto de brilho). Grupo 4: editor MP3 acrescenta disco, compositor, copyright, comentários e letras incorporadas USLT, leitura direta dos quadros ID3 simples, prévia de capa mesmo sem arte original, limites por campo e rejeição de alteração de quadros especiais. Mantém cópia verificada e áudio original, sem recodificação. Alterar comentário/letra substitui quadros do mesmo tipo, indicado no diálogo. Testes JVM de ida e volta, remoção de letra e limites adicionados; sintaxe JS conferida. Não inclui LRC sincronizado, lote ou novos contêineres nesta etapa. CI novo pendente.
- CI verde no run 50125430071 (editor ID3 ampliado, f1920bd3). Grupo 4: leitura local de LRC em UTF-8/UTF-16, múltiplos timestamps, offset, sincronização por posição e busca binária; letras MP3 incorporadas como fallback, modo texto sem sincronização. Painel Letras/Capa integrado ao player, controles permanecem disponíveis, atualização no seek e troca de faixa; leitura assíncrona e limites de arquivo/expansão. Testes JVM de parser e fallback adicionados. Não inclui busca online, edição ou exportação LRC; CI e teste visual pendentes. Nenhum APK.
- CI verde no run 50127005827 (letras LRC, 3ca8c831). Grupo 4: edição em lote de até 100 MP3, a partir da categoria/pasta/pesquisa atual, com campos compartilhados selecionáveis, remoção de tags, numeração sequencial conforme a ordem da lista e capa comum ou remoção de capas. Reusa cópia verificada e operação cancelável; valida tamanho/data de cada origem e mantém cópias concluídas em falha parcial. Testes JVM de preservação e numeração adicionados; sintaxe JS conferida. CI e interação real pendentes. Não inclui outros formatos nem edição no original. Nenhum APK.
- CI verde no run 50129054192 (tags em lote, b27121cc). Grupo 4: fila musical editável no player, com reprodução imediata, próxima faixa (ordem normal), mover acima/abaixo, remover faixas não atuais e limpar mantendo a faixa em reprodução. A timeline do Media3 é a fonte atual da posição, arquivo e contagem; serviço de segundo plano já recupera a fila efetiva. Nenhum arquivo de áudio é removido. Testes de posições adicionados; CI e interação real pendentes. Nenhum APK.
- CI verde no run 50129795047 (fila editável, 231f6917). Grupo 4: importação/exportação LRC via seletor Android; cópia privada validada e publicada atomicamente, associada ao caminho canônico da faixa; prioridade sobre LRC externo e fallback de letra incorporada. Remover importação restaura leitura normal sem apagar áudio ou LRC externo. Exportação UTF-8 preserva marcações, metadados e offset do LRC local. O player não encerra durante o seletor. Testes JVM de importação, exportação, restauração e limite adicionados; CI e teste SAF/visual pendentes. Associação privada não acompanha renomeação/movimentação ainda; não há edição de tempos nem busca online. Nenhum APK.
- CI verde no run 50132112705 (importação/exportação de letras, f22631e1). Grupo 4: renomeação individual por tags (título, artista/título ou faixa/título), prévia editável com extensão preservada, sanitização e limite UTF-8; preenchimento manual de tags a partir do nome no editor MP3. Renomeação usa motor existente, checa data/tamanho, remapeia favoritos/playlists e regras. Letras importadas acompanham renomeação individual sem sobrescrever vínculo existente; arquivos LRC externos e transferências/lote continuam pendentes, aviso no diálogo. Testes JS e JVM adicionados; parser JS conferido. CI novo e interação em dispositivo pendentes. Nenhum APK.
- CI verde no run 50133131668 (renomeação por tags, 5f9b8eae). Grupo 4: layout compacto do player, cabeçalho sem nome de arquivo duplicado, posição na fila, tempos separados e prévia de seek, ícone Letras/Capa com descrição acessível, controles agrupados abaixo da capa em retrato e ao lado em viewport largo (>=560 dp e mais largo que alto). Reutiliza o mesmo player e controles na mudança de tamanho; não altera o motor de áudio nem outros leitores. CI e revisão visual em aparelho ainda pendentes; não é validação de fidelidade ao APK de referência. Nenhum APK.
- Grupo 3: recorte opcional de margens brancas nos quatro formatos de quadrinhos, aplicado durante decodificação e prefetch, sem alteração do arquivo original. Critério conservador: pixels quase brancos opacos, faixa externa inferior a 1/8 de cada dimensão e reserva de dois pixels; áreas extensas ambíguas não são cortadas. Alternância persiste preferência e invalida cache; exportação da imagem exibida acompanha o recorte. Testes JVM de limites, margens e cores adicionados; CI e teste visual pendentes. Página dupla e ajustes de largura/altura ainda pendentes. Nenhum APK.
- CI verde nos runs 50133904324 (player compacto) e 50134355887 (margens). Grupo 3: páginas duplas opcionais para quadrinhos, capa isolada, pares físicos, última página isolada, direção RTL, contador por intervalo, salto alinhado ao par e progresso compartilhado com modo único. Decodificação com orçamento reduzido por página e composição limitada; prefetch desativado no modo duplo para limitar memória. Exporta a imagem exibida; CBZ usa charset compartilhado. Testes JVM de navegação adicionados; CI e teste visual/desempenho pendentes. Sem ajuste largura/altura nesta etapa. Nenhum APK.
- CI verde no run 50135036777 (páginas duplas, 814bfb05). Conjunto Biblioteca: modos página inteira/largura/altura (PDF e quadrinhos), panning sem disputar o gesto de página; seletor visual em grupos de nove páginas, miniaturas assíncronas com orçamento de 60 mil pixels e seleção numérica disponível; capas EPUB declaradas e miniaturas DOCX existentes no pacote, CBZ com charset compartilhado e decodificação de capas ZIP sem array integral; organizar e renomear coleções em lote, preservando itens fora da lista e arquivos. Testes JVM/JS de geometria, paginação e coleções adicionados; sintaxe JS conferida. Quatro commits publicados juntos, CI e validação visual/formatos reais pendentes. Nenhum APK.
- CI verde no run 50136742836 (conjunto Biblioteca, 4bf64169). Conjunto Galeria: unifica colunas 1–8 e migra configuração antiga, expõe nomes e proporção no menu, GIFs estritamente opt-in; miniaturas nativas solicitadas/carregadas perto do viewport por IntersectionObserver com fallback, reutilizam URLs já indexadas e ícones em falha; CSS com proporção quadrada em WebViews sem aspect-ratio/:has; índice progressivo deixa de serializar e reprocessar o catálogo integral apenas para contar resultados; capas EPUB/DOCX também no explorador. Três commits publicados juntos; 88 verificações JS isoladas e sintaxe aprovadas. CI Android e testes visuais/desempenho em dispositivo pendentes. Nenhum APK.
- CI verde no run 50137869045 (conjunto Galeria, 8b03eeb2). Conjunto editor de imagens: motor compartilhado para prévia reduzida e exportação, recortes centrais 1:1/16:9/9:16/4:3, ajustes de brilho/contraste/saturação, rotação/espelhamento, escala de cinza e redimensionamento; tela única com seleção de ferramenta, formato PNG/JPEG e qualidade JPEG configurável. Uma ferramenta por cópia, original intacto, metadados não copiados, sem desenho/texto nem recorte livre ainda. Menu agrupa metadados/exportação e corrige rótulo WebP no Android 10. Três commits publicados juntos; testes JVM de limites/recortes acrescentados, compilação e interação em aparelho pendentes. Nenhum APK.
- Pendências: completar Grupo 1 (transferências, miniaturas, menus e testes em aparelho), grupos 2–5, diagnóstico da API 29 e validação final 0.40. Consultar `docs/ORDEM_DE_TRABALHO_0.40.md`.


## Continuidade 17/12/2026 — estado verificado nesta sessão

- Base: `reconstrucao/pandora-0.39`. HEAD antes desta sessão: `4019272`.
- Escrita pelo conector GitHub PAT com Workflows e Contents em leitura e escrita. Commits desta sessão:
  - `34daa674`: `.github/scripts/test-upgrade.sh`. A verificação pós-instalação passa a esperar `version 86`.
  - `c0b4bb2`: este arquivo, com o estado verificado de 17/12.
  - `ae68b2de`: `.github/workflows/android-release.yml`. A checagem de identidade passa a exigir `versionCode='86' versionName='0.40'`, somente para a branch de reconstrução.
  - `da19019`: `BatchRename.kt` e novo `BatchRenameTest.kt`. A numeração em lote segue ordenação natural (IMG_2 antes de IMG_10). Antes, era lexicográfica.
  - `ef9f702`: atualização deste arquivo.
  - `33930ce`, `f203cdb`, `31504a5`, `8f51cc1`, `f57b5da`, `9ba5813`, `f8c2bbf`, `089535b`: remoção do protótipo `web-preview/hatchable/` (grupo 5). A API do GitHub apaga um arquivo por commit, por isso são oito commits.
  - Este commit: atualização deste arquivo com o grupo 5.
- Protótipo Hatchable removido: `web-preview/hatchable/` (README, app.js, formats.js, image-viewer.js, index.html, manifest.webmanifest, style.css e tests/visual-regression.cjs). Verificado antes da remoção: nenhum workflow (`android-release.yml`, `android-debug.yml`, `android-upgrade.yml`), nenhum script de teste (`app/src/test/js/visual-regression.cjs`) e nenhum `build.gradle.kts` apontava para esse diretório. A fonte da interface é `app/src/main/assets/pandora` (app.js 183.816 bytes, style.css 127.061 bytes), que é mais recente que o protótipo (178 KB e 117 KB).
- Referências ao Hatchable ainda não tratadas: `docs/HATCHABLE_ANDROID_INTEGRACAO.md` (guia de um fluxo obsoleto) e menções históricas em documentos de release, que serão mantidas como histórico. `app/src/test/js/android-ui.cjs` não foi lido quanto a caminhos do protótipo; ele não é executado pelo CI atual.
- Versão alvo: 0.40, versionCode 86 (confirmado pelo usuário). A alteração de `app/build.gradle.kts` (`versionCode = 86`, `versionName = "0.40"`) fica por último, pois dispara o workflow de release assinado nesta branch.
- Grupos ainda não implementados nesta sessão, com os arquivos que cada um exige:
  - Grupo 1 (gerenciador e desempenho): `LocalExplorerActivity.kt` (60,9 KB), `LocalFileOperations.kt`, `FileTransferEngine.kt`. Pendências conhecidas: mover pastas é recusado; a verificação SHA-256 relê o destino inteiro e dobra o I/O da cópia, mantida por integridade até medição no Moto E7; confirmação de exclusão do explorador legado lista nomes.
  - Grupo 2 (galeria e visualizadores): `PandoraMediaActivity.kt` (147 KB), `PandoraImageEdit.kt`, `PandoraVideoGestures.kt`, `PandoraPanoramaView.kt`.
  - Grupo 3 (biblioteca e leitores): `PandoraDocumentActivity.kt` (60,8 KB), `PandoraBookReader.kt`, `PandoraArchiveBrowser.kt`, `PandoraArchiveCache.kt`.
  - Grupo 4 (música e tags): `PandoraPlaybackService.kt`, `PandoraMusicTags.kt`, `PandoraArchiveEditor.kt`.
  - Grupo 5 (menus, avisos, configurações e integração): parcial, somente a remoção do Hatchable. `PandoraNativeBridge.kt` (118 KB) e `app.js` concentram menus e avisos.
  - Grupo 6 (validação e APK): depende dos grupos anteriores e da versão 0.40.
- Bloqueio de Android 10 (API 29), ainda sem logcat nem captura de tela da execução `49707157074`.
- Referências conferidas nos arquivos reais em 17/12: EX File Manager 1.6.2 (`com.ace.ex.file.manager`); Comic Reader 1.0.122 (`ru.androidtools.comic_book_magazine_reader_cbr_cbz`, o TXT cita 1.0.121); Galeria 6.28.1 (`com.simplemobiletools.gallery.pro`); iTag 3.2.1 (`mobi.infolife.itag`, o TXT cita 3.1.1); Música 4.6.0 (APK, o TXT cita 4.5.1; o nome do pacote não foi lido sem `aapt`).
- SDKs de publicidade nas referências, fora do escopo: Comic (AdMob); EX (AppLovin, Mintegral e billing); iTag (AdMob); Música (AppLovin, AdMob, Audience Network, InMobi, IronSource, Mintegral e Vungle). Não foi encontrado SDK de anúncios na Galeria.
- Ambiente: sem Android SDK, Gradle, `aapt` ou `apksigner`, e sem rede no shell. Compilação e assinatura só pelo GitHub Actions.
- Gatilhos de CI: `android-release.yml` roda em push que altera `app/build.gradle.kts` na branch de reconstrução. Pushes que não alteram esse arquivo não compilam. Depois do release, `android-upgrade.yml` instala a 0.38 (84) e atualiza para a versão assinada, verificando `version 86`.

## Vistoria final antes do APK Signed — 20/12/2026

- A auditoria dos seis grupos está registrada em `docs/VISTORIA_FINAL_0.40.md`.
  A lista do ChatGPT foi comparada com o código e os registros disponíveis; itens
  implementados não foram tratados como validados em aparelho.
- O smoke de seleção inicialmente falhou porque o Android exibiu a introdução do
  sistema “Viewing full screen” sobre o visualizador. Capturas e logs confirmaram
  que a janela do sistema consumia os eventos de Voltar. O commit `e00f198` ajustou
  somente o roteiro de teste para dispensar esse aviso identificado, sem relaxar as
  asserções do Pandora.
- [Seleção nas APIs 29/35](https://github.com/MxlFall/Pandora/actions/runs/50561547493):
  aprovado no commit `e00f198`. [Abertura externa nas APIs 29/35](https://github.com/MxlFall/Pandora/actions/runs/50560547833):
  aprovado no commit `196f7d2`. `node --check` e `visual-regression.cjs` também passaram
  localmente. Estes resultados não substituem a validação em aparelho físico.
- Continuam bloqueios antes do APK Signed: decisão sobre a nubem (hoje apenas reservada
  na interface), testes físicos inclusive Moto E7, validação de atualização 84→86,
  confirmação da assinatura no release autorizado e alteração definitiva para 0.40/86.
  Nenhum APK Signed, merge na `main`, mudança de versão ou assinatura foi feito.
- Continuidade da vistoria (20/12/2026, 01:18 UTC):
  - Ocultei da interface as opções reservadas de Nuvem, editor de vídeo e editor de
    texto, sem apagar as rotas ou a estrutura futura. A Galeria e o editor de imagens
    permanecem visíveis.
  - No módulo Compactados, o toque continua abrindo o arquivo; “Extrair ZIP” agora
    está acessível nas opções do item e abre o diálogo de confirmação nativo. A ação
    anterior estava inacessível porque o toque sempre abria o compactado.
  - `node --check` em todos os scripts, `visual-regression.cjs` e `git diff --check`
    passaram localmente, incluindo os novos testes de visibilidade e extração. A
    compilação Android, os testes JVM e a validação em aparelho continuam pela CI e
    pelo APK final; versão, assinatura e merge na `main` não foram alterados.

---

## Histórico anterior (mantido)

**Entrega assinada para avaliação** · [APK no artefato do GitHub](https://github.com/MxlFall/Pandora/actions/runs/49707157074/artifacts/16958008290) · [Verificação e testes](#registro-de-validação-da-039) · Código 5e0d8e6. Baixar o ZIP, extrair app-release.apk e instalar sobre a 0.38. Os registros iniciais descrevem a evolução do trabalho.

Branch `reconstrucao/pandora-0.39`, criada a partir de `feat/native-media-v014` em 2535c20477f8555aafb71d89ea44688a63830013. A main c2f2b57 contém 0.14.0 (17). PRs 1 e 2 e tags de retenção conferidos. O corpo da [release anterior](https://github.com/MxlFall/Pandora/releases/tag/apk-retention-run-48094207685-1) identifica a origem do APK 0.38 (84), mesmo com a tag apontando para main. SHA-256 do APK conferido. apksigner validou o certificado dd8b245f3840c7ad6ad9b1c11048c35ec5703ac6275940822854f7e9364a569d. aapt confirmou com.mxlfall.pandora, mínimo 29, alvo 35. A 0.39 usa o mesmo certificado e o código 85.

## Vistoria e referências

- Aplicativo híbrido Android com Kotlin, WebView local, Compose, Media3, leitores e serviços nativos. A tarefa syncPandoraVisual sobrescreve arquivos Android com cópias externas durante a compilação. A interface efetivamente distribuída está no APK acima. Preservar o catálogo lido pelo Kotlin, a política de conteúdo local e a ponte.
- EX File Manager. Consultados os três documentos REFERENCIA_EX em docs, inclusive seleção, transferência, lixeira e navegação. Binário ainda indisponível.
- Home. Captura recebida com dois cartões, analisador, seis atalhos e seções expansíveis. As marcas foram exibidas na conversa. Conferir disponibilidade dos PNGs originais com transparência.
- Inspeção estática dos manifestos e recursos dos XAPKs, sem executá-los. Leitor 1.0.121 (ru.androidtools.comic_book_magazine_reader_cbr_cbz) inclui controles de coleções, marcadores, capas, seleção de páginas e direção oriental. iTag 3.1.1 (mobi.infolife.itag) tem campos de faixa, artista, álbum, edição em lote e opções de capa. Presença nos recursos não comprova comportamento.
- Conferidos ROADMAP-POS-V027 e requisitos do TXT. O leitor reconhece CBR e CBZ, faltam CB7 e CBT no roteamento. Música já tem serviço, fila e playlists. Editor de tags e equalização exigem verificação separada. Imagens têm edição e panorama. SAF, ZIP, RAR, 7Z, favoritos e restauração possuem código, ainda sem validação em aparelho. Rede não tem motor confirmado.
- Falhas reproduzíveis por inspeção do código da base. A confirmação lista nomes e bloqueia exclusão direta, Esconder rejeita seleção vazia, o painel não guarda minimização por tarefa e o menu da Galeria duplica colunas.
- Varredura inicial de nomes de arquivos e padrões de tokens e chaves no histórico sem correspondências. Releases listadas contêm APKs e ZIPs de builds. Isso não é garantia de ausência de segredos.
- Gradle 8.9 resolveu o grafo debugCompileClasspath. Sem /dev/kvm. Pendentes testes de compilação, de regressão e de aparelho. Próximo grupo inclui desacoplamento, identidade, navegação e operações compartilhadas.

## Integração em andamento após 7cb064c

- Base visual recuperada dos assets do APK assinado 84 e comparada com os fontes. O Gradle gera somente o catálogo a partir de formats.js no módulo Android. O diretório histórico web-preview deixou de alimentar a compilação local. A WebView permanece para preservar as funções existentes e as preferências.
- Home baseada na captura, armazenamento real ou indisponível, seções e atalhos. Tema escuro atualizado também nos visualizadores. Baú vetorial anterior recolorido enquanto faltam os PNGs originais. Rede conserva a área Nuvem, sem implementação nova de protocolos.
- Galeria com colunas únicas e GIF opcional, arquivos ocultos com remoção das regras exatas, preservando herança da pasta superior. Minimização por tarefa. Preferências dos módulos acessíveis também em Configurações. Validar a persistência no Android.
- Exclusão pela ponte nativa, gerenciador, módulos e visualizador com opção restaurável inicialmente marcada. A escolha permanente exige ação explícita. Confirmar SAF, seleção mista, arquivos indisponíveis, cancelamento e restauração em aparelho. O explorador Compose legado ainda possui diálogo próprio.
- Leitor com direção oriental, marcadores e CB7/CBT pelo motor de arquivos. Imagem fecha nas duas direções sem zoom. Player sem segundo rodapé, notificação MediaStyle com X e cor do tema. Ajuste de qualidade JPEG e compressão padrão.
- Gradle 8.9, SDK 35, Java 21 local com alvo 17. Após corrigir erro de compilação na extração e conflito de nomes no adaptador, passaram 84 testes JVM, inclusive leitura de contêineres CB7 e CBT descartáveis, e os scripts de app/src/test/js. O teste Playwright usa Chromium 360 × 760 e ponte simulada para abrir Imagens e Documentos, contar colunas, cancelar e confirmar os dois modos de exclusão e verificar duas operações. Não é instalação Android.
- Pendências de paridade e validação incluem edição de tags/capas, coleções, revisão de rotas de áudio, demais referências, CI da branch, assinatura e instalação sobre build 84. Não distribuir este commit como atualização. Ver histórico da branch para os hashes dos conjuntos.

## Integração para o build 85

A branch continua em `reconstrucao/pandora-0.39`. A vistoria está em 7cb064c, a primeira integração em 2b83747 e a proteção da assinatura em dc4a926. O próximo conjunto incrementa a 0.38 (84) para 0.39 (85). Não foi feito merge nem publicação estável. Os estados acima são históricos.

| Referência | O que foi possível conferir | Estado de paridade |
| --- | --- | --- |
| [EX](https://play.google.com/store/apps/details?id=com.ace.ex.file.manager) | Ficha e 15 imagens, além da documentação local | Parcial. Home, menu, abas, lista, seleção e ações do explorador. A seção Rede mantém a integração de arquivos com provedores do Android. Sem novo cliente de protocolos de rede. |
| [Galeria](https://play.google.com/store/apps/details?id=com.simplemobiletools.gallery.pro) | Ficha e 9 imagens | Parcial. Grade, pastas, seleção, personalização compacta e visualizador/editor nativo comum. Gestos, edição e PIP exigem validação real. |
| Leitor de Quadrinhos 1.0.121 | Manifesto e recursos do XAPK | Parcial. Capas, continuar, coleções, filtros de leitura, marcadores, tela cheia, orientação e direção por formato. Quadrinhos usam o motor de arquivos existente. Livros mantêm a representação textual do Pandora. |
| iTag 3.1.1 | Manifesto e recursos do XAPK | Parcial. Edição individual de título, artista, álbum, artista do álbum, faixa, ano, gênero e capas de MP3. Salva uma cópia em Documents/Pandora/Músicas Editadas com verificação de integridade. Suporta MP3 sem ID3 e ID3v2.3/2.4 simples. Sem gravação em lote ou em outros contêineres. |
| [Música](https://play.google.com/store/apps/details?id=musicplayer.musicapps.music.mp3player) | Ficha e 8 imagens | Parcial. Organização por abas, capa, fila, reprodução normal e aleatória, transporte em uma linha, minirreprodutor e notificação. Saída preferencial via Media3 e equalizador de sessão conforme suporte do Android. |

As fichas da loja não comprovam as versões exatas dos três binários indisponíveis. Nenhum aplicativo de terceiro foi instalado ou distribuído. A captura da home e as marcas foram vistas na conversa. Não havia arquivos PNG acessíveis para extrair os canais originais, portanto o ícone usa o vetor do projeto com a nova paleta e a palavra PANDORA é tipográfica. As correções do PDF foram baseadas na transcrição do TXT, sem PDF separado.

### Integração e correções do PDF

- Um applicationId, um catálogo, um serviço de tarefas, um serviço de mídia. A interface local e os componentes Kotlin compartilham tema e preferências. As configurações de Arquivos, Galeria, Biblioteca, Música, Vídeo, Conversor e Compactação têm caminhos pelo menu local e pelas preferências gerais. As bandas do equalizador dependem de uma sessão de reprodução. O padrão de música passa a manter segundo plano para quem não definiu a opção.
- Exclusão implementada também no explorador legado. A decisão é por operação, com totais e lixeira marcada. Falha ao mover não autoriza apagar diretamente. Mantidos registros da lixeira para restaurar. Caminhos remapeados para listas e favoritos, progresso e marcadores em renomeação e movimentação de arquivos individuais. Verificar também árvores inteiras, SD e mudanças externas.
- Visualização com 1 a 8 colunas sem distinção de orientação, GIF desativado por padrão. Preservada navegação por pastas. Fechar imagem sem zoom e zoom com um dedo nos visualizadores. Marcadores e retomada para documentos paginados. Tela cheia sai por Voltar. Controles de mídia e X da notificação sujeitos à versão do sistema.
- Painéis minimizados por operação e remoção de ocultação sem seleção. A ocultação herdada deve ser removida na pasta de origem. Revisão textual sem avisos de beta nas telas em uso. Mantidos avisos de acesso, incompatibilidade e segurança.
- Teste local com Gradle 8.9 e SDK 35 passou em 90 casos JVM, incluindo falha parcial, cancelamento, restauração e preservação de bytes do MP3. Dados descartáveis. Scripts de sintaxe, regressão visual e Playwright com ponte simulada aprovados. Corrigidos o tamanho do campo de capa, a quebra de texto do menu e o encaminhamento do modo aleatório. Testes de emulador e verificação do certificado configurados no workflow de assinatura. Aguardar resultados reais da execução.

## Correção de compatibilidade antes da entrega

O commit cba4033 compilou e assinou o build 85. Na execução inicial, o emulador não encontrou o AVD criado pela ferramenta do SDK. Em febb41d foi corrigido o caminho e [retestado o mesmo APK](https://github.com/MxlFall/Pandora/actions/runs/49705877176). A atualização sobre a 0.38 foi aceita pelos dois Androids. O Android 15 abriu Início, Música e retornou. No Android 10 com WebView 74, a estrutura ficou sem conteúdo. Descartar a saída da execução 49704491866 como candidata à instalação.

A sintaxe de encadeamento opcional e coalescência nula dos scripts era incompatível com o WebView original da API 29. Convertidas as expressões nos fontes, incluída alternativa para replaceChildren e adicionados estilos compatíveis para altura, posicionamento e tamanhos. A compilação verifica os dois operadores antes de empacotar. Sintaxe ES2019 conferida com Acorn e capturas em Chromium idênticas antes e depois. Os testes locais passaram inclusive para limpar a ocultação, respeitar a regra da pasta superior e abrir o mesmo CB7 pelas duas rotas. Próximo passo é repetir compilação, assinatura e teste de atualização com a correção, ainda na mesma versão.

Em f937a71 os scripts passaram na validação ES2019. A ampliação do roteiro para paisagem 760 × 360 revelou que o indicador de operação minimizada interceptava o toque em Excluir definitivamente. A camada do indicador agora fica abaixo da confirmação. Repetido o roteiro completo a 360 × 760, 320 × 600 e 760 × 360, com sucesso nos três tamanhos. O build com essa correção substitui a execução anterior de CI pelo controle de concorrência da branch.

## Registro de validação da 0.39

Código Android em [5e0d8e6](https://github.com/MxlFall/Pandora/commit/5e0d8e639ec286578abf187001359e9e609ab94d). Executado [Pandora Signed Release](https://github.com/MxlFall/Pandora/actions/runs/49707157074). Testes e compilação de distribuição passaram no job [assemble-release](https://github.com/MxlFall/Pandora/actions/runs/49707157074/job/153118618216). Saída de avaliação da branch, sem alteração de main, da base 0.38 ou das releases existentes.

- [Artefato Pandora-signed-release](https://github.com/MxlFall/Pandora/actions/runs/49707157074/artifacts/16958008290). O GitHub requer login e informa expiração em 31/12/2026 às 03h10 UTC. Dentro do ZIP, `app-release.apk` tem 63.881.767 bytes.
- SHA-256 do APK `e13ebe78a51ab869f95b991ad798cf280ba14edf705e1b9fcd81267887951d3d`. SHA-256 do ZIP `06a54e7912d408c0586ce3cdc0ae07c0a01b5552af15d5a640138d8bc0ece019`.
- Validação independente do download com apksigner, aapt, zipalign e leitura do ZIP. Um signatário APK v2 com o mesmo certificado SHA-256 da 0.38, `dd8b245f3840c7ad6ad9b1c11048c35ec5703ac6275940822854f7e9364a569d`. Pacote `com.mxlfall.pandora`, versão 0.39 (85), mínimo 29, alvo 35. Conferidos 7 arquivos locais idênticos aos da branch e catálogo com 20 grupos no APK. Arquiteturas arm64-v8a, armeabi-v7a, x86 e x86_64.

### Evidências de teste

| Fluxo | Resultado e limite do teste |
| --- | --- |
| JVM | 90 testes em 32 classes, sem falhas, erros ou testes ignorados. Incluem caminhos SAF, conflito de acesso simultâneo, operações em diretórios temporários, limites de memória, regras de conversão, seleção de páginas PDF e sincronização de legendas. |
| Exclusão | Casos de arquivos e pastas, restauração, cancelamento, recusa de provedor simulada, falha parcial e impossibilidade de mover para a lixeira. No Chromium, a confirmação omite nomes, restaura o padrão e exige confirmação específica ao desmarcar. |
| Configurações, navegação e operações | Verificadas pela interface em Chromium com ponte de teste. Mesma preferência de direção pela Biblioteca e configurações gerais, retorno a Documentos, 8 colunas em uma linha, remoção de seleção de ocultação com e sem regra ancestral, duas tarefas com uma minimizada. |
| Biblioteca | Abertura do mesmo CB7 pelas duas rotas envia os mesmos dados ao visualizador. Testados contêineres CB7/CBT, ordenação e limites. Na JVM com android-all 10, entradas DOCX e EPUB de duas páginas e FB2 de uma página foram lidas, incluindo a ordem de capítulos do EPUB. O kXML isolado do Maven não implementa uma opção de parser do Android e foi substituído no teste pela biblioteca correspondente à API 29. |
| Música | Ações normal, aleatória e faixa individual testadas com a mesma fila. Criados dois MP3 com FFmpeg e tags v2.3 e v2.4. Após incluir capa PNG e alterar título e artista com o código Kotlin, ffprobe leu os novos campos e o álbum preservado. O SHA-256 do áudio decodificado não mudou em ambos os arquivos. |
| Compactação | Ida e volta dos formatos do gravador, ZIP com senha, leitura e preparação 7Z, TAR e GZIP, colisões, extração verificada e limite de cache. Persistem os limites de escrita e leitura do motor, inclusive variações RAR. |

As capturas abaixo são do teste automatizado em Chromium, com ponte simulada a 360 × 760. Os dados de armazenamento e mídia são fictícios. As telas nativas de reprodução e leitura precisam de teste separado.

| [Início](docs/evidencias/0.39/home.png) | [Navegação](docs/evidencias/0.39/drawer.png) | [Biblioteca](docs/evidencias/0.39/library.png) |
| --- | --- | --- |
| ![Início](docs/evidencias/0.39/home.png) | ![Menu](docs/evidencias/0.39/drawer.png) | ![Livros](docs/evidencias/0.39/library.png) |
| [Música](docs/evidencias/0.39/music.png) | [Editor](docs/evidencias/0.39/tags.png) | [Exclusão](docs/evidencias/0.39/delete.png) |
| ![Música](docs/evidencias/0.39/music.png) | ![Tags](docs/evidencias/0.39/tags.png) | ![Lixeira](docs/evidencias/0.39/delete.png) |

[Visualização com oito opções de colunas](docs/evidencias/0.39/columns.png)

Validação complementar dos contêineres na JVM com heap de 80 MiB. Gerado CBR RAR4 sem compressão e extraídas as três páginas via junrar 8.1.2. Gerado CBZ de 42.768.808 bytes com 1.000 entradas em ordem inversa. Verificada a ordenação natural do Pandora e conferidos os bytes da primeira página, de uma intermediária e da última. Foram reutilizados PNGs de teste. Isso não mede decodificação de imagens nem fluidez da troca de páginas no aparelho.

### Atualização e navegação em emulador

A primeira execução do [Android 10](https://github.com/MxlFall/Pandora/actions/runs/49707157074/job/153120410962) instalou a 0.38 (84) e aceitou a atualização para a 0.39 (85) sem desinstalar. A Activity abriu, mas o UI Automator retornou rótulos vazios no WebView 74. O teste falhou ao procurar o analisador e a galeria. No [Android 15](https://github.com/MxlFall/Pandora/actions/runs/49707157074/job/153120410804) passaram instalação, atualização, abertura do painel, entrada em Música e Voltar.

A [repetição na API 29](https://github.com/MxlFall/Pandora/actions/runs/49707157074/job/153232699816) reproduziu a ausência de rótulos após a instalação e inicialização bem-sucedidas. A execução geral fica com falha nesse teste. O arquivo assinado foi gerado e validado, mas a navegação no Android 10 permanece sem aprovação. Capturar a tela do emulador e confrontar com a árvore de acessibilidade em WebView 74 e atualizado para distinguir problema de renderização e leitura incompleta pelo UI Automator.

### Continuidade em aparelho

- Verificar a tela inicial com o WebView do aparelho e testar permissões, escrita via SAF no cartão SD, restauração, movimentação de pastas, nomes em conflito e cancelamento com dados descartáveis. O teste de atualização em emulador não comprova migração de todas as preferências de uma instalação antiga.
- Testar música com tela bloqueada, minirreprodutor, botão de fechar, equalização e mudança de saída por Bluetooth, além de vídeo em PIP, legendas, edição, gestos e rotação. Conferir a mesma mídia por Arquivos e pelo módulo correspondente.
- Confirmar a fluidez e a memória no Moto E7 com PDFs, arquivos de quadrinhos grandes, RAR de diferentes versões, SD e operações simultâneas. Verificar os conversores com arquivos reais, os resultados de edição e a atualização do catálogo entre os módulos. Não houve validação física de todos os fluxos.
- A paridade visual e funcional continua parcial. Conferir eventuais referências adicionais e substituir a marca vetorial adaptada quando os PNGs originais estiverem disponíveis. A publicação estável continua fora desta entrega.

- CI verde no run 50138780583 (editor de imagens, a61d35ac). Escopo adicional solicitado registrado na ordem 0.40: ícones XAPK, exploração APK/XAPK, abertura externa Android, reprodução manual por padrão e nuvens nativas multicontas. Implementação e testes ainda pendentes; sem APK.

- Solicitação adicional registrada na ordem 0.40: visualizador de camadas PSD/PSB/IPV somente leitura, alternância de visibilidade e exportação PNG da composição escolhida, sem modificar original. Vistoria confirma leitores atuais achatados, sem parser de camadas; implementação e amostras reais pendentes. Nenhum APK.

- Grupo camadas: Bellatrix PSD real examinado localmente (36 camadas RGB 8-bit RLE; normal, linear burn, hard light e soft light; comparação independente de 60 pixels confirma ordem gravada, erro médio 0,052 por canal). Criado leitor/compositor raster PSD/PSB RAW/RLE, limites de registros/canais/pixels e rejeição de recursos não interpretados; comparação com composição incorporada para escolha da ordem. Painel nativo Camadas no visualizador, alternância, isolar, todas/nenhuma/restaurar, prévia assíncrona e exportação PNG verificada sem sobrescrever; resolução reduzida explicitamente indicada quando necessário. Testes sintéticos PSD/PSB e mesclagem adicionados; CI e validação Android pendentes. Grupos/máscaras/miniaturas individuais e IPV ainda não implementados; amostras pessoais não publicadas. Nenhum APK.

- CI verde run 50155740927 para motor/painel PSD/PSB (22cf208e). Novo conjunto: miniaturas individuais de até 64 px, incluindo camadas originalmente ocultas, decodificadas por linhas amostradas; painel em blocos de 12, seleção preservada ao navegar, worker separado cancelável, descarte de bitmaps e fundo quadriculado. Pressionar nome mostra opacidade e modo. Testes sintéticos de miniatura em PSD/PSB RAW/RLE adicionados. Vistoria local Bellatrix: 36 registros, 10 ocultos, somente bloco adicional luni e ranges padrão. Abigail IPV informa ibisPaint X ver.14.1.1 e dimensões no cabeçalho 3000 × 3700; quatro assinaturas PNG não provam estrutura de camadas. IPV e grupos/máscaras pendentes. Dois commits publicados em conjunto, CI e teste real em Android pendentes. Nenhum APK.

- CI verde run 50156353814 para miniaturas/painel de camadas (5cb9ba88). Em atendimento ao pedido de manter qualidade: exportação PSD/PSB em faixas de até 524288 pixels (~2 MiB de canvas por faixa), PNG RGBA lossless com scanlines e chunks IDAT incrementais, filtro Sub e CRC, sem alocar bitmap completo. Original selecionado por padrão; reduzida somente mediante escolha explícita. Progresso percentual, saída temporária sincronizada/validada e publicação sem sobrescrever. Limites de documento existentes 30000 por lado e 300 MP; não é garantia de velocidade em arquivos extremos. Testes de faixas, reconstrução RGBA/CRC e rejeição de sequência incompleta adicionados; compilação e validação de exportação real pendentes. IPV segue separado e sem compositor. Nenhum APK.

- CI verde run 50157585326 para exportação PNG em resolução original (c3cf9c8f). Conjunto PSD/PSB: grupos pass-through sem opacidade própria, hierarquia recolhível e visibilidade por grupo (inclui ancestrais ao isolar); máscaras raster absolutas simples, incluindo desativadas e valor fora dos limites; sete modos adicionais; miniaturas individuais mostram pixels brutos da camada; cache LRU de índices de linhas de até 8 MiB por exportação; progresso e cancelamento de PNG com limpeza do temporário. Testes sintéticos de grupos, máscaras e equivalência de faixas com canvas e offsets. Não suportados ainda grupos isolados, máscaras vetoriais/paramétricas, clipping, ZIP de canais e outros recursos Photoshop avançados; IPV pendente. CI e testes reais no Android ainda pendentes. Sem APK.

- CI verde run 50164394021 para grupos/máscaras raster, modos adicionais e exportação cancelável (8485cf15). Investigação local IPV Abigail: duas cópias idênticas; 276 registros com cabeçalho tipo/tamanho e rodapé negativo; registro inicial 3000×3700; PNG candidato à composição salva em tipo 01000500, identificador -1, flags 0, codificação 0, dimensões reais 2800×3700. Outros PNGs aparecem em histórico e registros RPNG; não representam necessariamente camadas completas. Novo leitor valida limites, rodapés, PNG e CRC, seleciona o registro salvo em vez do maior PNG arbitrário; exportação copia PNG original incorporado por fluxo, sem recodificar ou redimensionar, e informa explicitamente que não exporta camadas. Compatibilidade de outros IPV não confirmada; reconstrução de camadas e histórico continua pendente. Teste sintético de seleção, cópia e rejeição de truncamento; CI pendente. Nenhum desenho pessoal enviado, nenhum APK.

- CI verde run 50165760235 para a extração PNG do IPV (bb1c18d0). Retomada: decifrada geometria RPNG de duas fontes raster do Abigail. Cabeçalho contém canvas salvo 2800×3700, limites da região, origem a partir da base, dimensões PNG empacotado, padding, cor de preenchimento RGBA e comprimentos alternados uint16 big-endian. As somas dos runs coincidem com as áreas e os pixels empacotados descontado padding. Ambos percorrem linhas de baixo para cima; os 7.242.887 pixels armazenados da camada maior coincidem exatamente com o PNG do histórico, e a máscara coincide integralmente. Composição experimental das duas fontes sobre branco, opacidade 35% na maior e 100% na menor: erro absoluto médio 0,192 por canal contra PNG salvo, 99,99968% dos pixels dentro de 1 unidade por canal. Motor Kotlin independente de Android para validar geometria, localizar PNG e expandir linhas com buffers reutilizados; testes sintéticos de fronteiras, histórico e truncamento. Não é ainda uma árvore de camadas nem está ligado à UI: interpretar metadados finais, ordem, opacidade, modos e recursos especiais, validar CRC/decodificação PNG e integrar com renderização/exportação limitada em memória. Amostra privada não enviada. CI novo pendente. Sem alteração da versão ou APK.

- CI verde run 50167794766 no conjunto anterior RPNG (13ce0e2b). Novo conjunto IPV: leitura do rodapé final da variante observada (0x582), IDs, ordem de composição, visibilidade e opacidade quantizada em 8 bits; descritores simples reconhecidos, inventário de rasters conferido com o rodapé, rejeição de perfis/recursos desconhecidos. Leitor PNG RGBA8 não entrelaçado por scanline com CRC, filtros 0–4 e expansão limitada. Cache privado temporário de pixels por camada, teto 256 MiB em disco, 8 MiB de buffers de linhas simultâneos, canvas até 100 MP para este motor; limpeza após fechar ou exportar. O motor exige reprodução da composição salva dentro de uma unidade por canal antes de liberar edição de visibilidade. Comparação independente local do Abigail: 2800×3700, 10.360.000 pixels, ordem gravada 1→0, opacidades 89/255 e 255/255, fundo branco; erro absoluto médio RGB 0,0027859, máximo 1. Análise da amostra não equivale a teste do Kotlin em Android. Painel unificado PSD/PSB/IPV com miniaturas, isolar, todas/nenhuma/restaurar, nomes genéricos numerados para IPV, fundo identificado e exportação PNG em resolução original por linhas; original preservado. Testes sintéticos de reconstrução, seleção, CRC, exportação, falha segura e descarte de cache. Não suportados: variantes IPV diferentes, camadas vazias sem raster, grupos, clipping, outros modos/efeitos, nomes reais e reconstrução do histórico; nesses casos permanece a prévia achatada. CI verde no run 50183164243 (b85bf9a1): sintaxe/regressões JS, compilação Kotlin e testes JVM aprovados, incluindo os novos testes IPV; validação UI e desempenho em Android e teste do Kotlin com a amostra real permanecem pendentes. Nenhum APK, nenhuma alteração de versão ou assinatura, nenhuma amostra privada publicada.

- Conjunto APK/XAPK (miniaturas): conferidas quatro amostras reais (EX, Galeria, iTag e Leitor de Quadrinhos), todas com manifest.json declarando icon.png, tamanhos de ícone 84×84 ou 189×189, APK principal identificado por package_name e splits separados. O motor existente agora lê diretamente o ícone declarado (entrada exata, exclusiva, caminho seguro, até 2 MiB, CRC, dimensões até 1024 e normalização PNG até 288 px), evitando extração desnecessária do APK base. Se ausente/inválido, mantém fallback de APK base inequívoco com CRC, limite 128 MiB, detecção de modificação, limpeza de temporário e recusa de split isolado/nomes inseguros. O ícone declarado é fornecido pelo pacote, não autentica a identidade do aplicativo. CI verde no run 50187562204 (6298bcbc): compilação Kotlin, regressões JS e testes JVM, incluindo caminho, duplicatas, limite e CRC aprovados; teste real no Android pendente. Sem APK ou mudança de assinatura/versão. Exploração somente leitura e intenção externa ainda são pendências separadas.

- Conjunto APK/XAPK · exploração e checagem (17/12/2026): Max informou que a versão instalada já exibe parte das miniaturas. Mantido o leitor existente e seu novo fallback; somente a chave de cache dos XAPKs recebeu revisão para não reaproveitar ícones anteriores ao aprimoramento. Nova conferência local independente: os quatro XAPKs de referência e seus APKs internos passaram por CRC, sem nomes duplicados ou caminhos inseguros nas amostras; o APK interno principal do EX tem 3.766 entradas. Recursos do EX File Manager foram consultados para orientar a separação de abrir/extrair/instalar (não foi executado nem copiado seu código ou desenho). O APK separado de ibisPaint da amostra apresentou anomalia de integridade/estrutura em zipfile/unzip; isso não demonstra a causa das miniaturas ausentes no aparelho. Aplicação: APK/XAPK e APKS (já reconhecido como instalável) abrem menu Explorar conteúdo / Instalar; reutilização da janela de compactados, pastas, pesquisa, propriedades, seleção, cópia e extração; APKs internos também navegáveis, máximo três níveis, cache de materialização existente. Leitura ZIP com limites, nomes seguros, recusa de duplicatas/conflitos no índice e verificação de tamanho e CRC por entrada; sem interpretar DEX/manifesto binário nem autenticar assinatura. Edição/corte de conteúdo bloqueados no backend e UI, instalação explícita separada; XAPK/APKS internos podem ser explorados, instalação de pacote completo pelo arquivo externo. Testes sintéticos de pacote aninhado, extração e preservação de bytes, caminhos, duplicata, conflito e CRC; regressão JS das escolhas de abrir/instalar. Diff local revisado e commit atômico e198a41b, CI verde [50189257290](https://github.com/MxlFall/Pandora/actions/runs/50189257290): sintaxe/regressões JS, compilação Kotlin e testes JVM. A validação da interface, desempenho, extração e miniaturas no Android real continua pendente; arquivos específicos que não mostram ícone ainda não fornecidos. Sem APK intermediário, mudança de versão ou assinatura.

- Integração Android ACTION_VIEW (18/12/2026): receptor dedicado apenas para URIs content com autorização de leitura concedida pelo Android; não usa coluna _data, não aceita file://, não pede acesso geral ao abrir um arquivo. Filtros MIME para mídias, PDF/EPUB/DOCX/FB2/quadrinhos, compactados e pacotes, extensão reconhecida prioritária e fallback MIME específico; tipo genérico exige formato reconhecido. Cópia privada por fluxo de 128 KiB, máximo 512 MiB por arquivo, 1 GiB reservado no total, validação do tamanho informado, cancelamento, nomes seguros, sincronização/publicação e limpeza na falha/fechamento; resíduo de processo morto removido na próxima abertura. Leases ativos protegidos; extração de compactado em andamento mantém origem temporária até as tarefas de arquivo terminarem. Reutiliza visualizadores nativos de mídia/documento e janela de arquivos compactados; pacote externo abre para exploração, sem instalar automaticamente. Arquivos temporários não podem alterar o original; PDF permite extrair/cortar para cópia, mas não modificar original; sem histórico persistente de arquivo temporário direto, sem segundo plano para cópia temporária. Extração/exportação para armazenamento comum continua sujeita às permissões existentes. Back na raiz do arquivo externo fecha a janela e retorna à origem quando o Android mantém a pilha de atividades. CI de compilação, JS e JVM verde [50274445797](https://github.com/MxlFall/Pandora/actions/runs/50274445797), commit aaded9a5. Testes de classificação, nomes, cópia, limite, cancelamento, truncamento, limpeza, leases e rota JS. Novo smoke de integração com provedor não exportado e concessão por arquivo, usando apenas APK debug interno de teste (sem publicar): commit 0c0742e7, execução [50275047405](https://github.com/MxlFall/Pandora/actions/runs/50275047405) nas APIs 29/35 em andamento; não afirmar validação em runtime antes do resultado. Nenhuma alteração de versionCode, versionName, assinatura ou APK de distribuição.

- Smoke externo 50275047405: ambas as APIs 29 e 35 compilaram o debug e receberam a imagem PNG do provedor; as capturas de tela mostram a imagem azul e a miniatura no visualizador nativo. As árvores de acessibilidade registram somente a introdução imersiva do próprio sistema Android (`android:id/immersive_cling_title` e `android:id/ok`), bloqueando a asserção do nome do arquivo; o smoke completo ficou vermelho por esse bloqueio de UI do teste, não por uma falha de decodificação observada. Diagnósticos preservados no run. Ajuste exclusivo do roteiro de teste (7896b429): detectar e fechar apenas essa introdução do sistema, mantendo a asserção original; imprimir a árvore na falha. Reexecução [50276106806](https://github.com/MxlFall/Pandora/actions/runs/50276106806) iniciada. Resultado completo de PDF, ZIP/XAPK, retorno, integridade e limpeza ainda pendente; conferir o run antes do próximo grupo. CI JVM/JS continua verde no commit de produção, nenhuma mudança de versão ou assinatura.


## Continuidade 18/12/2026 — Seleção e fluidez (Grupos 1 e 2)

- Prioridade solicitada pelo Max: corrigir toque prolongado, implementar toque prolongado + arraste (marcação/desmarcação sem repetição, rolagem nas bordas), disponibilizar intervalo inclusivo antes da primeira marcação e preservar seleções anteriores.
- Explorador (armazenamento interno/SD), Lixeira, entradas de compactados, mídias da Galeria e arquivos reais dos módulos (Música, Vídeo, Biblioteca, Aplicativos/instaladores, Compactados, Conversor): estado visual atualizado no DOM sem recriar a grade; teclas de marcação por caminho completo nos módulos. Seleção de álbuns/grupos virtuais, favoritos e aplicativos instalados como entidades ainda não faz parte desta etapa. Para operações de arquivo dos módulos, Localizar marca os arquivos da mesma pasta no explorador. Propriedades, Favoritar e Apagar usam as ações reais existentes.
- Toque prolongado via eventos touch Android (420 ms), mouse separado; deslocamento anterior à ativação cancela a seleção e preserva a rolagem normal. Depois da ativação, arraste usa amostragem do trajeto e rolagem nas bordas; toque normal não abre acidentalmente o item após marcar.
- O modelo ordenado é mantido durante a interação. Renomear usa o snapshot da lista ordenada; a validação nativa e integridade dos arquivos permanecem intactas.
- Miniaturas do explorador, módulos e Galeria: resolução próxima ao viewport com fila de até quatro URLs por frame, inclusive em WebView sem lazy-loading nativo; ícone de tipo permanece até a decodificação, com fallback em falha. Os quatro XAPKs de referência enviados possuem icon.png válido (EX 84x84; Galeria, iTag e Leitor 189x189). Isso não prova que todos os XAPKs do dispositivo tenham ícones ou que sejam decodificáveis.
- Testes locais: parser JS, guard de sintaxe WebView antiga, regressão visual/transferência/numeração, controlador de toque prolongado/arraste/intervalo e DOM de seleção com identidade do preview preservada. Sem teste real de interação no WebView/Moto E7 nesta etapa: binário local Chromium indisponível. Medir latência e verificar gestos no aparelho antes de liberar.
- Smoke externo da etapa anterior: GitHub Actions run 50276106806 concluído com sucesso em API 29 e API 35. Não confundir com validação dos gestos desta etapa.
- Nenhuma mudança de versão, assinatura ou configuração de release. Próxima etapa: validar interação no Android e continuar otimizações planejadas; versão 0.40 permanece reservada ao encerramento.

- Revisão de integração: encerramento após operações que modificam arquivos/favoritos/visibilidade continua executando renderização real; somente cancelamento simples evita a atualização completa. Isso preserva a atualização dos dados após mutações.

## Continuidade 18/12/2026 — Verificação de interação Android

- CI dos commits de seleção: [50280607114](https://github.com/MxlFall/Pandora/actions/runs/50280607114) verde completo (sintaxe/regressão JS, compilação Kotlin e testes JVM). Commit `1e3239f9`.
- Adicionado smoke de interação em emuladores descartáveis API 29 e 35, usando APK debug interno e eventos touch CDP no WebView real: pasta e arquivo, arraste, não seleção durante rolagem, intervalo de 141 itens cruzando o carregamento em lotes, identidade da miniatura, fila de miniaturas fora da tela e renomeação com SHA-256 preservado; ZIP, Galeria e Biblioteca com nomes iguais em caminhos distintos. Tempos do emulador são diagnósticos, não medidas do Moto E7. Nenhuma modificação de produção, release ou assinatura nesta etapa. Aguardar execução real do smoke antes de afirmar aprovação.

- Primeira execução de interação [50348349177](https://github.com/MxlFall/Pandora/actions/runs/50348349177): ambas compilaram o debug; na API 35 o toque prolongado, arraste (marcar e desmarcar), rolagem sem seleção, preservação do elemento de miniatura e intervalo de 141 imagens passaram, mas o roteiro falhou ao tentar tocar imediatamente o item de desativar intervalo. Captura mostra o menu aberto e 141/183 marcados; aguardar posição tocável no roteiro. Na API 29 (WebView 74.0.3729.185), o gesto CDP não ativou seleção; captura confirma a listagem e miniaturas reais, nenhum erro JS. Não declarar corrigido no Android 10. Novo roteiro usa eventos de entrada nativos via adb (incluindo draganddrop e swipe), coordenadas conferidas com limites acessíveis do WebView e registro de eventos DOM em falha. Aguardando resultado.
- Seleção estendida aos Favoritos e às pastas/álbuns físicos da Galeria: toque prolongado, arraste e intervalo por caminho completo; seleção de álbuns separada da seleção de mídias, favoritos não apagam arquivos ao remover o atalho, Localizar encaminha ao explorador quando os itens têm a mesma pasta pai. Leitura do tipo dos favoritos reutiliza os metadados por pasta durante a renderização. Aplicativos instalados/grupos virtuais continuam tratados como entidades, não arquivos. Teste JS das regras de seleção e remoção/identidade de caminhos aprovado localmente. Smoke nativo inclui também dois álbuns, favoritos e preservação dos arquivos reais. Sem mudança de assinatura ou versão.

- CI [50350116120](https://github.com/MxlFall/Pandora/actions/runs/50350116120) verde completo para `396ff1b3`. Smoke nativo [50350116046](https://github.com/MxlFall/Pandora/actions/runs/50350116046): API 35 aprovou Explorador (toque prolongado, arraste e desmarcação, rolagem, preservação do preview, miniaturas sob demanda, intervalo de 141 itens, renomeação real com SHA-256 preservado) e ZIP. Na Galeria, selecionou o primeiro item, mas o segundo do arraste não foi marcado; o trace registrou pointerup sem touchend, sem exceção JavaScript. Os demais testes não chegaram a executar. Na API 29 ocorreu perda do processo/conexão WebView antes de inicializar os scripts, com launcher na captura e avisos do emulador sobre o serviço activity; não foi possível validar gestos. Aumentada a memória do emulador de teste, aguardada estabilidade do system_server e captura integral de logs. A correção preserva a lista da Galeria durante o gesto nas publicações assíncronas de indexação, usa ponteiro touch correspondente como apoio na movimentação/soltura (sem substituir o controle de rolagem touch), e amostra o ponto final. Compatibilidade TouchList por índices. Teste local JS do fallback com ponteiro errado/correto e atualização adiada aprovado; regressões JS e sintaxe aprovadas. Aguardando reexecução; não afirmar aprovação no Android 10 nem ganhos reais no Moto E7. Sem mudança de versão/release/assinatura.

- Conjunto Galeria/cache e menus de seleção (19/12/2026): o explorador
  (`FilePreview`) passou a reutilizar as miniaturas em disco geradas pela Galeria
  (`pandora-thumbs-v3`, chave UUID de path+mtime+tamanho, sufixo XAPK inclusivo),
  quando a solicitação tem até 192 px — evita regenerar miniaturas já existentes
  sem degradar qualidade em pedidos maiores. A réutilização no sentido inverso
  permanece limitada porque a chave do explorador inclui a dimensão solicitada.
  Menus de seleção do explorador e da Galeria padronizados com "Selecionar tudo",
  "Inverter seleção" e "Desmarcar tudo" (ações `selectall`, `selectinvert`,
  `selectclear`); o botão de pesquisa em modo de seleção mantém o comportamento
  de alternar tudo (`selecttoggle`). Sintaxe JS validada local com `node --check`;
  compilação Kotlin e testes pelo CI automático a cada push. Validação em aparelho
  pendente. Sem mudança de versão, assinatura ou APK.

- Conjunto Galeria — pastas incluídas e testes das ações de seleção (19/12/2026):
  a galeria ganhou o filtro de **pastas incluídas** (referência: Simple Gallery),
  além das pastas excluídas. Com ao menos uma pasta incluída, a galeria exibe
  somente elas e subpastas; a pasta incluída aparece na raiz mesmo sem mídias
  diretas; pastas excluídas têm precedência. Preferência persistida em
  `pandora.gallery.includedFolders` (máx. 200), diálogo "Pastas da galeria"
  com seção própria para incluir/remover. Testes locais em Node, extraindo
  as funções reais do `app.js`: 11 verificações do filtro de pastas incluídas e
  9 das ações `selectall`/`selectinvert`/`selectclear` aprovados; `node --check`
  sem erros. CI automático valida compilação e regressões a cada push; validação
  visual no Android pendente. Sem mudança de versão, assinatura ou APK.

- Vistoria geral gerenciador + Galeria (19/12/2026):
  - **Explorador clássico acessível**: `LocalExplorerActivity` (Compose) e a ação
    `classic` do bridge existiam, mas nenhum script abria a tela. Novo item
    "Explorador clássico" no drawer de navegação (somente Android), com escolha da
    raiz da aba atual ou fallback para o primeiro armazenamento e tratamento de
    erros via toast. Bridge reforçado: raiz ausente gera erro legível em vez de
    `!!` (NullPointerException).
  - **Corrigido filtro de pastas incluídas no Android**: o adaptador sobrescreve
    `galleryMedia` com o índice nativo e ignorava `galleryIncludedFolders`; o
    filtro foi aplicado também nesse caminho, com invalidação de cache por
    `galleryIncludedRevision` e inclusão de pastas incluídas sem mídias diretas
    na raiz, com contagem agregada das subpastas. Pastas excluídas mantêm
    precedência.
  - Auditoria estática de botões: 58 ações de menu dos 4 scripts da interface,
    todas com handler; atalhos `data-shortcut`/`data-nav-item` verificados.
    Nenhuma função decorativa encontrada nesse escopo.
  - Verificado e mantido: motor de cópia/mover com SHA-256 e publicação atômica,
    central de operações com 3 workers e serviço em primeiro plano, módulo de
    Vídeo com modos próprios (diferente do atalho de Imagens, que abre a Galeria
    filtrada — comportamento intencional).
  - `TrashActivity` (Compose) também está sem ponto de entrada na UI; a lixeira
    no WebView já é completa. Ficou como pendência de decisão (ligar ou remover),
    sem exclusão unilateral.
  - Testes locais em Node extraindo as funções reais: 6 do explorador clássico,
    9 do filtro incluído no adaptador nativo, 11 no fluxo demo e 9 das ações de
    seleção — 35 aprovações; `node --check` sem erros nos scripts. Compilação
    Kotlin e regressões pelo CI automático; validação em aparelho pendente.
    Sem mudança de versão, assinatura ou APK.

- Lixeira — miniaturas e informações dos itens (19/12/2026):
  - Corrigido o fallback de miniaturas do grid do explorador: itens da Lixeira
    eram ignorados quando o `thumbUrl` não vinha da listagem; agora o alias da
    Lixeira é convertido para o caminho nativo (`trashNativePath`) e a miniatura
    é gerada sob demanda pelo bridge, com cache. Pastas normais inalteradas.
  - Itens da Lixeira exibem o **caminho original** do arquivo abaixo do nome no
    modo grade (oculto em lista/compacto para manter as linhas compactas) e, no
    modo lista grande, priorizam a **data de exclusão** em vez da modified do
    arquivo. Metadados da listagem native incluem o campo `original`.
  - Verificado no código nativo: abertura de imagens/vídeos (`mediaViewer`),
    documentos (`documentViewer`), "Abrir com", navegação em subpastas da
    Lixeira e miniaturas de APK/PDF/EPUB/áudio usam `readFile`, que já aceita
    caminhos da Lixeira; `mediaAllowed` também cobre a pasta da lixeira.
  - Testes locais em Node extraindo as funções reais: 9 verificações da Lixeira
    (fallback de miniatura, origem no grid, data de exclusão) aprovadas, mais as
    35 verificações anteriores sem regressões; `node --check` sem erros. CI
    automático valida compilação e regressões; validação visual em aparelho
    pendente para o próximo APK. Sem mudança de versão, assinatura ou APK.
  - Primeiro CI da Lixeira detectou dependência de `isTrash` nas funções
    extraídas isoladamente por `visual-regression.cjs`; substituído por
    verificação segura de `t.path`, e a suíte de regressão JS do CI passou
    também localement antes do reenvio. CI final verde.

- Cache único, lixeira órfã e "Esconder do módulo" (19/12/2026):
  - **Cache de miniaturas unificado**: explorador Compose (`FilePreview`), Galeria,
    módulos e WebView passam a usar o mesmo cache — diretório `pandora-thumbs-v3`,
    chave canônica `pandoraThumbnailKey` (compartilhada em
    `PandoraThumbnailKey.kt`) e LRU com a mesma regra/limite do cache nativo.
    Pedidos até 192 px usam a chave base (gerados a 192 px, formato compatível
    com o MIME do WebView); pedidos maiores usam variante `.pxN` no mesmo cache,
    agora incluído no LRU nativo. SVG/SVGZ ficam em variante própria porque o
    WebView rasteriza separadamente. O cache antigo `pandora-thumbs` é removido
    uma vez por processo. Capas EPUB/DOCX também no explorador.
  - **TrashActivity órfã removida**: a tela Compose da lixeira não tinha ponto de
    entrada e a lixeira principal (WebView) já é completa (visualizar, miniaturas,
    restaurar, apagar). Remoção de código morto, sem perder funcionalidade.
  - **Esconder do módulo organizado**: a ação agora funciona também na seleção da
    Galeria (mídias e álbuns/pastas) e na seleção dos módulos (somente caminhos
    nativos; apps de pacote são ignorados). O gerenciador "Gerenciar escondidos"
    mostra contagem, caminho de cada regra, reexibição individual e "Reexibir
    todos"; o menu da Galeria exibe o número de itens ocultos.
  - Testes: 4 testes JVM novos da chave de cache; 9 verificações JS novas do
    esconder por módulo; suítes JS anteriores e `visual-regression.cjs` sem
    regressões. Status da lista principal corrigidos: CB7/CBT, FB2, marcadores,
    coleções e conversor já existiam no código. Compilação Kotlin e testes pelo
    CI; validação em aparelho pendente. Sem versão, assinatura ou APK.

- Visualizador PSD/PSB/IPV — auditoria do fluxo de camadas (19/12/2026):
  - Confirmado no código atual: visualização completa com rasterização
    (PSD/PSB até 3000 px; IPV pela prévia salva ou camadas RPNG), painel
    "Camadas" somente leitura com marcar/desmarcar, isolar, todas/nenhuma/
    restaurar, miniaturas por camada e **exportação PNG apenas das camadas
    visíveis**, em resolução original ou reduzida, com progresso, cancelamento,
    validação do PNG e original preservado. Atende ao pedido de salvar o
    desenho em imagem sem as camadas ocultas, sem edição do desenho.
  - Correções de usabilidade: exportações do visualizador (camadas, "Salvar
    como…" e quadros GIF) agora vão para `Documents/Pandora/Exportações`,
    pasta própria — antes usavam `Cópia de Conversão`, pasta do módulo
    conversor. Botão do painel renomeado para "Salvar imagem PNG" e removido
    o `conversionFolder` que ficou sem uso (o conversor usa o próprio helper).
  - Limitações mantidas e documentadas: edição de desenho não existe (somente
    leitura/exportação); estruturas avançadas não suportadas caem para a prévia
    achatada; validação com arquivos reais do usuário no aparelho pendente para
    o próximo APK. Item adicionado à lista do Grupo 2 como 🟢 no código.

- Grupo 3 — Leitura de livros grandes e testes do parser (19/12/2026):
  - **EPUB com memória limitada em livros grandes**: o leitor agora pagina os
    capítulos para um armazenamento que começa em memória e **derrama para um
    arquivo temporário em disco** após 1M caracteres, lendo somente a página
    pedida (`DiskBackedPages`). Livros EPUB até 32M caracteres passam a ser
    aceitos com memória bounded; cada capítulo individual mantém limite de 4M
    caracteres para conter o pico de parsing. O arquivo temporário é removido
    no fechamento da activity. DOCX/FB2 mantêm o limite atual de 4M caracteres.
  - **Parser testável em JVM**: `PandoraBookReader` usa
    `XmlPullParserFactory` em vez de `android.util.Xml`, com dependência de teste
    kxml2. Nova suíte `PandoraBookReaderTest`: EPUB pequeno em memória,
    compatibilidade sem diretório temporário, derrame para disco com leitura
    idêntica página a página e limpeza do arquivo, rejeição de EPUB
    criptografado e de capítulo externo, leitura DOCX e FB2, e preservação de
    pares substitutos na fronteira de páginas.
  - Status do Grupo 3 atualizado: "Otimização de arquivos grandes" e "Revisão
    completa dos leitores" passam a 🟡 (EPUB grande resolvido no código; DOCX/FB2
    grandes e validação em aparelho permanecem). Compilação e testes pelo CI.
    Sem versão, assinatura ou APK.

- Grupo 3 — Barra de navegação completa do visualizador (19/12/2026):
  - **Menu inferior redesenhado** com 5 botões: « arquivo anterior, ‹ página
    anterior, Menu, › próxima página, » próximo arquivo; o contador de página
    passa para uma linha própria acima dos botões.
  - Botão **Menu** abre a navegação completa: miniaturas de páginas, ir para
    número de página e escolher arquivo da fila (quando há mais de um).
  - **Navegação entre arquivos**: o `documentViewer` nativo agora abre quadrinhos
    (CBZ/CBR/CB7/CBT), PDF, EPUB, DOCX e FB2 com a fila dos arquivos do mesmo
    tipo na pasta (ordem natural, até 500), via
    `PandoraDocumentFormats.documentQueue`. Os botões «/» e a escolha de arquivo
    trocam de arquivo preservando a posição de leitura de cada um; o estado por
    arquivo (páginas do livro, miniaturas em cache, bitmap) é reiniciado com
    limpeza do arquivo temporário de páginas em disco.
  - Nova suíte `PandoraDocumentQueueTest` (4 testes JVM: ordenação natural e
    misto CBZ/CBR, posição do atual, fallback sem pasta/tipo e limite).
  - Pendência registrada: lista de capítulos de EPUB no menu (as páginas de
    texto não expõem capítulos ainda). Compilação e testes pelo CI; validação em
    aparelho pendente. Sem versão, assinatura ou APK.

- Grupo 3 — DOCX/FB2 em disco e capítulos de EPUB no menu (19/12/2026):
  - **DOCX e FB2 com o mesmo tratamento de disco do EPUB**: páginas vão para o
    PageStore (memória até 1M caracteres e derrame para arquivo temporário),
    lidas sob demanda e removidas no fechamento. Com diretório temporário,
    DOCX/FB2 aceitam até 8M caracteres (antes 4M em memória); sem ele, o
    comportamento original é preservado. Limites de XML sobem para 64 MiB nesse
    modo; EPUB mantém capítulo individual de 4M e total de 32M.
  - **Capítulos de EPUB no menu**: o reader expõe `chapterSink` com o título
    (`<title>`/`<h1>` ou rótulo "Capítulo N") e a página inicial de cada
    capítulo. O botão Menu do visualizador ganha a opção "Capítulos (N)" para
    saltar entre capítulos de livros EPUB.
  - Testes: 4 novos em `PandoraBookReaderTest` (capítulos com título, rótulo
    numerado, DOCX em disco e FB2 em disco, todos comparando página a página com
    a leitura em memória e conferindo limpeza do arquivo). Compilação e testes
    pelo CI; validação em aparelho pendente. Sem versão, assinatura ou APK.

- Grupo 4 — Letras importadas acompanham renomeação em lote e movimentação (19/12/2026):
  - **Correção de órfãos de letras LRC importadas**: a associação privada (SHA-256
    do caminho canônico em `filesDir/music-lyrics`) era realocada apenas na
    renomeação individual. Agora o comando `rename` percorre todo o plano de
    renomeação e o comando `transfer` (mover) realoca as letras conforme
    `report.destinations`, no mesmo padrão de `PandoraReading.relocate`.
  - Caminhos canônicos são capturados **antes** da operação; na renomeação, a
    realocação só ocorre quando a origem deixa de existir e o destino existe
    (lote com falha parcial não desvincula letra de arquivo que permanece no
    lugar). Cópias (`move=false`) não movem a letra. Conflito de destino nunca
    sobrescreve: a letra original permanece vinculada e um aviso é somado à
    mensagem de sucesso com a contagem de pendências.
  - Testes JVM adicionados em `PandoraLyricsTest`: renomeação em lote + move para
    outra pasta e conflito de destino preservando ambos os vínculos. Compilação
    e testes pelo CI; validação em aparelho pendente. Sem edição de tempos LRC,
    busca online ou novos contêineres de tags nesta etapa. Sem versão, assinatura
    ou APK.
  - CI verde no run 50542407908 (commit 27ec47e), incluindo os novos
    testes JVM de realocacao de letras. Nenhum APK publicado.

- Grupo 2 — Editor de imagens composto e interface completa (19/12/2026):
  - **Nova tela de edição** com Transformar, Recorte, Filtros, Desenho e
    Redimensionar. Rotação, espelhamento, recorte livre, proporções fixas e
    personalizadas, filtros com prévias, desenho com cor, espessura, desfazer e
    limpar, além de largura/altura com opção de manter proporção.
  - **Motor composto compartilhado entre prévia e exportação**: as etapas são
    aplicadas na mesma ordem e com as mesmas coordenadas normalizadas. O
    recorte acompanha rotações e espelhamentos; o original permanece intacto e
    a cópia é salva em `Documents/Pandora/Imagens Editadas` em PNG ou JPEG com
    qualidade configurável. Metadados comuns são preservados quando o Android
    permite; a cópia salva pode ser compartilhada pelo editor.
  - **Limites de estabilidade**: imagens animadas continuam recusadas, com até
    200 traços e 20 mil pontos por edição, orçamento de memória por aparelho e
    validação de origem, destino, tamanho e data antes de publicar a cópia.
  - Testes JVM de rotação, recorte, proporções, redimensionamento, orçamento
    de pixels e configurações inválidas adicionados em
    `PandoraImageEditorEngineTest`. CI verde no run 50546456420 (commit
    46de5dd), com compilação Kotlin e testes JVM. O dispatch manual do workflow
    `android-debug.yml` foi recusado pelo GitHub com `HTTP 403: Resource not
    accessible by integration`; o build de depuração não foi executado. Validação
    visual, gestos e desempenho em aparelho real continuam pendentes. Sem versão,
    assinatura, merge na main ou publicação de APK.

- CI — build de depuração automático por push (19/12/2026):
  - `android-debug.yml` ganhou acionamento por push somente na branch
    `vibe/pandora-039-3f2f4d`, com filtros para `app/**`, arquivos Gradle e o
    próprio workflow. Commits exclusivamente de documentação não disparam build.
  - O acionamento manual `workflow_dispatch` foi preservado e nenhum workflow de
    publicação foi alterado. A limitação de dispatch foi resolvida sem tokens
    adicionais, usando o mesmo padrão de push do `android-checks.yml`.
  - Run 50550607258 verde no commit 9931af3: sintaxe JS, testes JVM,
    `assembleDebug` e upload do artefato de depuração concluídos. Nenhum release,
    versão, assinatura ou merge na main foi alterado; validação em aparelho real
    continua pendente.

- Grupo 2 — Editor de imagens: acabamento e validação em emulador (19/12/2026):
  - “Restaurar transformação” agora preserva a região de recorte; o recorte com
    proporção fixa também pode ser redimensionado pelos cantos, e a área de
    toque dos cantos foi limitada para não interferir no movimento em telas de
    alta densidade.
  - Novos testes de instrumentação cobrem rotação com cores, desenho normalizado,
    exportação legível, movimentação de recorte, canto com proporção fixa e gesto de
    desenho. Resultado no emulador API 29: **6 testes aprovados** no run
    50555287212. CI e build de depuração também verdes nos runs 50555287210 e
    50555287274. Dependências AndroidX foram adicionadas somente a `androidTest`.
  - Um build intermediário falhou por HTTP 429 do Maven; após espera e exclusão
    de `app/src/androidTest/**` dos gatilhos dos builds normais, os runs finais
    passaram. Validação visual e de desempenho em aparelho físico/Moto E7 ainda
    permanece pendente. Sem release, versão, assinatura ou merge na main.

- Preparo do APK 0.40 para disparo manual (20/12/2026):
  - A versão foi alterada para **0.40 (versionCode 86)** porque o maior release
    público localizado é 0.38/build 84. `applicationId` e a assinatura original foram
    preservados; nenhum merge na `main` foi feito.
  - A revisão final ocultou as opções reservadas de Nuvem/editores e tornou
    “Extrair ZIP” acessível nas opções do módulo Compactados. Os runs
    [50564161135](https://github.com/MxlFall/Pandora/actions/runs/50564161135),
    [50564161134](https://github.com/MxlFall/Pandora/actions/runs/50564161134) e
    [50564161181](https://github.com/MxlFall/Pandora/actions/runs/50564161181)
    passaram no commit `a5e3965`.
  - A sessão recebeu HTTP 403 ao tentar disparar workflows. O mantenedor fará o
    disparo manual de
    [Pandora Signed Release](https://github.com/MxlFall/Pandora/actions/workflows/android-release.yml)
    na branch `vibe/pandora-039-3f2f4d`. APK, certificado e upgrade 84→86 ainda
    precisam ser conferidos após essa execução; testes em aparelho físico ficam
    com o mantenedor.
- Release manual `50566337934` (20/12/2026):
  - `assemble-release` passou: testes JVM, APK 0.40/build 86 assinado, certificado
    SHA-256 esperado, package e artefato `Pandora-signed-release` foram confirmados.
  - O upgrade 84→86 passou na API 35. Na API 29, a instalação também passou, mas o
    roteiro leu a home antes da renderização do WebView e falhou na asserção inicial.
    O diagnóstico posterior continha Início, Analisador, Galeria e Música; não houve
    crash do Pandora nem falha de assinatura.
  - `.github/scripts/test-upgrade.sh` foi corregido em `dc43735` para aguardar os
    elementos da home, de Música e do retorno, sem relaxar as asserções. `bash -n`,
    compilação do Python e `git diff --check` passaram localmente. É necessário um novo
    disparo manual para validar a API 29 com esse commit; o artefato do run anterior
    não é tratado como entrega final validada.
- Release manual `50567852964` (20/12/2026):
  - `assemble-release` e o upgrade da API 29 passaram. Na API 35, a instalação 84→86
    também passou, mas a leitura do `uiautomator` foi morta com código 137; o
    diagnóstico posterior mostrou a home completa. Não há evidência de falha no APK.
  - O script recebeu timeout e até três tentativas apenas para falhas de transporte/
    XML transitórias em `8ed7aab`, preservando todas as asserções. `bash -n`,
    compilação do Python e `git diff --check` passaram localmente. Um novo disparo
    manual é necessário para obter uma execução completa verde.
- Entrega do APK 0.40 assinado (20/12/2026):
  - O run [50568761322](https://github.com/MxlFall/Pandora/actions/runs/50568761322)
    passou no build assinado, nos testes JVM e nos upgrades das APIs 29 e 35,
    incluindo Início, Música e Voltar. O APK foi gerado a partir do commit `bbcb339`.
  - [Baixar o artefato Pandora-signed-release](https://github.com/MxlFall/Pandora/actions/runs/50568761322/artifacts/17342721632).
    O `app-release.apk` tem SHA-256
    `da1b9ad115312782acc12e85e75cdc659410f86bb699f887142b3dd469f53beb` e passou no
    teste de integridade do ZIP local. O certificado original e o package/versão foram
    confirmados pelo workflow; o artefato tem retenção de 15 dias.
  - Permanecem testes em aparelho físico/Moto E7 e validação de amostras reais de
    formatos avançados. PR #4 continua em rascunho; nenhum merge na `main` ou
    publicação de release foi feito.
- Reforma da interface e dos visualizadores (21/12/2026):
  - Baseline registrado: branch `vibe/pandora-039-3f2f4d`, commit `b2e972d`,
    versão 0.40/build 86 e release assinado válido no run 50568761322. O PDF de
    direção foi lido e comparado com o código atual; não houve rebuild indiscriminado.
  - Editor: `PandoraImageEditorDialog` virou uma superfície nativa em tela cheia,
    com histórico limitado, desfazer/refazer, comparar original/editada, zoom visual,
    ferramentas com ícone/texto, aplicar/cancelar e confirmação de alterações.
    A sessão e o bridge existentes foram preservados; não foi criada outra rota.
  - O redimensionamento passa a usar as dimensões reais/EXIF, e o estado salvo não
    gera mais aviso indevido de alterações não salvas. Testes de instrumentação
    cobrem comparação e zoom sem modificar a especificação.
  - Camadas: o painel compartilhado ganhou zoom, fundo quadriculado opcional,
    nome do arquivo e indicação de validação contra a prévia. IPV não inventa nomes
    ou modos ausentes. Decodificadores e limites de memória não foram alterados.
  - CI do editor `3e6111c`: checks 50865341381 e image editor 50865341309 verdes;
    debug 50865341285 falhou por HTTP 429 do Maven, não por código. CI das camadas
    `52ab7f3`: checks 50867137732, debug 50867137749, seleção 50867137774 e
    abertura externa 50867137745 verdes.
  - A migração visual completa de todos os módulos, medições de desempenho em
    aparelho e testes físicos/amostras reais continuam pendentes. Nenhum APK,
    versão, assinatura ou merge na `main` foi alterado neste bloco.
- Validação final da reforma (21/12/2026, commit `197842e`):
  - [Checks/JVM 50868678827](https://github.com/MxlFall/Pandora/actions/runs/50868678827),
    [debug 50868678730](https://github.com/MxlFall/Pandora/actions/runs/50868678730),
    [editor API 29 50868678826](https://github.com/MxlFall/Pandora/actions/runs/50868678826),
    [seleção 50868678829](https://github.com/MxlFall/Pandora/actions/runs/50868678829) e
    [abertura externa 50868678823](https://github.com/MxlFall/Pandora/actions/runs/50868678823)
    terminaram com sucesso.
  - `node --check` em todos os scripts, `visual-regression.cjs` e `git diff --check`
    também passaram localmente. A PR #4 continua em rascunho; nenhum APK intermediário
    ou merge na `main` foi feito.
- Backlog dos PDFs e tema Vibe (21/12/2026):
  - Criado `docs/PENDENCIAS_PDF.md` para consolidar todas as pendências dos PDFs e das
    referências de interface. A release signed fica bloqueada até a conclusão e
    validação desses itens; não será gerado APK intermediário.
  - Adicionado o tema opcional `vibe` com a paleta `#121212`, `#24221D`, `#494233`,
    `#C6A45E` e `#E8E0D0`, compartilhada entre WebView e Activities nativas. Os temas
    anteriores foram preservados.
  - `node --check`, `visual-regression.cjs` e `git diff --check` passaram localmente,
    incluindo a consistência das cores entre JS, CSS, paletas Kotlin e estilo nativo.
  - Nenhum APK, versão, assinatura, secret ou merge na `main` foi alterado nesta etapa.
- Compactados — rota CBZ (21/12/2026):
  - Corrigido `PandoraArchiveFormats`: `.cbz` agora é aceito pelo backend genérico e
    mapeado para o leitor ZIP, em vez de cair em um formato indisponível.
  - Adicionado `PandoraArchiveFormatsTest.cbzUsesTheZipBackend` para listagem, leitura
    e verificação de entradas. O teste JVM está pendente no CI porque o ambiente local
    não possui Java/Android SDK; nenhum resultado de aparelho foi inventado.
- Conversor documental (21/12/2026):
  - Adicionado `PandoraConversionDocuments` para imagens→PDF, imagens→CBZ,
    PDF→CBZ e CBZ/CBR→PDF, com lote de até 100 imagens, limites de memória,
    cancelamento cooperativo, nomes sem sobrescrita e validação antes da publicação.
    O primeiro quadro de GIF é convertido para PNG no CBZ para permanecer legível pelo leitor.
  - O catálogo foi atualizado no adaptador e no bridge; PDF→CBZ e quadrinho→PDF
    aceitam um arquivo por operação. RAR de escrita e conversões de áudio/vídeo não
    foram anunciadas sem codec ou biblioteca real.
  - Testes de catálogo JS e asserções de extensão foram adicionados. Compilação
    Kotlin, testes JVM e validação com imagens/PDF/CBZ/CBR reais ficam pendentes
    no CI e em aparelho; nenhum APK foi gerado.
  - O run 50877150806 falhou na compilação por declarações `val` múltiplas não
    aceitas pelo Kotlin; foram separadas e o run será repetido pelo push. O ajuste
    também converte o primeiro quadro de GIF para PNG no CBZ.
- Continuidade da vistoria e dos compactados (21/12/2026):
  - Commit `139f12c`: substituído o uso de `use` em `PdfDocument`, que não implementa
    `Closeable` no Kotlin do projeto, por fechamento explícito em `finally`. Os
    runs 50877954278 e 50877954314 identificaram essa falha de compilação; a correção
    foi validada pelos checks posteriores.
  - Commit `ab66c5a`: CBZ, CBR, CB7 e CBT agora abrem pelo navegador de compactados
    no explorador e no módulo Compactados. CBZ/CBR também são classificados como
    documentos no Conversor; CB7/CBT entraram no catálogo de compactados suportados.
    Testes JS exercitam os dois roteamentos e o teste JVM de classify foi atualizado
    para a nova capacidade deliberada.
  - Validação local: `node --check`, `node app/src/test/js/visual-regression.cjs` e
    `git diff --check` aprovados. [Checks/JVM 50878512310](https://github.com/MxlFall/Pandora/actions/runs/50878512310)
    e [APK de depuração 50878512017](https://github.com/MxlFall/Pandora/actions/runs/50878512017)
    passaram no commit `ab66c5a`. O [smoke de seleção 50878512134](https://github.com/MxlFall/Pandora/actions/runs/50878512134)
    também passou nas APIs 29 e 35. Resultado de aparelho físico e amostras reais
    continuam pendentes. Nenhum APK intermediário/signed, versão, assinatura ou merge
    foi alterado.
- Editor — reorganização visual segundo os PDFs (21/12/2026, commits `7c43834`, `b09b876`, `aa501af`):
  - Removido o cabeçalho superior e a faixa de prévia duplicada. A imagem agora ocupa
    a área central; Original, zoom, desfazer e refazer ficam em controles flutuantes.
  - Barra inferior no modelo `X / EDITOR / Salvar`; ao abrir uma ferramenta, o título
    muda para o nome da ferramenta e a ação para `Confirmar`. `X` cancela somente a
    ferramenta ativa. A exportação PNG/JPEG e qualidade passou a um diálogo próprio.
  - `Modificar` reúne rotação, espelhamento, presets de recorte em rolagem horizontal,
    centralizar/redefinir recorte e grade 3×3. `Ajustar` reúne brilho, contraste,
    saturação, dimensões e redefinição; `Filtro` permanece separado.
  - `b09b876` unifica o Voltar superior e o do sistema no visualizador: primeiro
    desbloqueia ou mostra os controles e só então fecha. `aa501af` limita o efeito Foco
    aos pixels existentes com `SRC_ATOP`, preservando transparência; teste de alfa zero
    foi adicionado à instrumentação do editor.
  - Validação local: `node --check`, `visual-regression.cjs` e `git diff --check`
    aprovados. CI final de `aa501af`: [checks 50886571577](https://github.com/MxlFall/Pandora/actions/runs/50886571577),
    [debug 50886571640](https://github.com/MxlFall/Pandora/actions/runs/50886571640) e
    [editor 50886571693](https://github.com/MxlFall/Pandora/actions/runs/50886571693)
    verdes. Em `b09b876`, [seleção 50885491277](https://github.com/MxlFall/Pandora/actions/runs/50885491277)
    e [abertura externa 50885491175](https://github.com/MxlFall/Pandora/actions/runs/50885491175)
    também passaram nas APIs 29/35.
  - O run inicial 50885079686 detectou um literal de cor `Long` na grade; foi corrigido
    em `b09b876`. O smoke externo antigo 50883272005 teve API 29 bloqueada por HTTP 429
    do Maven, não por código; a execução posterior ficou verde. Validação visual em
    aparelho, rotação/recriação, amostras reais e Moto E7 continuam pendentes. Ajuste
    fino de rotação e decodificação avançada PSD/IPV não foram declarados concluídos.
    Nenhum APK intermediário/signed, versão, assinatura ou merge na `main` foi alterado.

## Continuidade 21/12/2026 — snapshot de salvamento do editor

- Corrigida a race condition em `PandoraImageEditorDialog`: `buildRequest` recebe
  explicitamente o `PandoraImageEditSpec` capturado no início do salvamento e o
  callback usa esse mesmo spec como referência de cópia salva. Se a prévia mudar
  durante a operação assíncrona, as alterações novas continuam marcadas como não
  salvas; uma falha de salvamento não altera a referência anterior.
- Adicionada verificação de contrato estático no `visual-regression.cjs` para
  impedir o retorno ao uso do spec atual no callback. Isso não substitui um teste
  de interação assíncrona no Android.
- O smoke de seleção do commit `2b69a81` identificou `ReferenceError: t is not defined`
  em `selectionActions`, causado pela ação de etiquetas. A função agora recebe o
  contexto atual explicitamente; testes executam a ação em pasta, Galeria e Lixeira.
- Validação local aprovada: `node --check` nos scripts, `node app/src/test/js/visual-regression.cjs`
  e `git diff --check`. O ambiente local não possui Java, Gradle ou Android SDK;
  compilação Kotlin, testes JVM e instrumentação do editor ficam na CI.
- Os runs do commit `2b69a81` ainda estavam em acompanhamento quando esta correção
  foi preparada. O smoke de seleção falhou pela referência indefinida corrigida acima;
  os runs do commit `b628361` terminaram verdes: [checks/JVM 50890527146](https://github.com/MxlFall/Pandora/actions/runs/50890527146),
  [debug 50890527124](https://github.com/MxlFall/Pandora/actions/runs/50890527124),
  [seleção APIs 29/35 50890527235](https://github.com/MxlFall/Pandora/actions/runs/50890527235)
  e [editor API 29 50890527143](https://github.com/MxlFall/Pandora/actions/runs/50890527143).
- No visualizador de imagens nativo, “Imprimir” e “Definir como” foram retirados do
  menu quando não há operação Android correspondente. Renomear, compartilhar, abrir
  com outro aplicativo, inspecionar, girar e alterar orientação foram preservados;
  o navegador mantém seu comportamento original. Um teste executa a filtragem do menu.
- CI do commit `f3510b0`: [checks/JVM 50892086040](https://github.com/MxlFall/Pandora/actions/runs/50892086040),
  [debug 50892086082](https://github.com/MxlFall/Pandora/actions/runs/50892086082) e
  [seleção APIs 29/35 50892086225](https://github.com/MxlFall/Pandora/actions/runs/50892086225)
  terminaram com sucesso.
- Nenhum APK signed intermediário, release, merge na `main`, alteração de versão ou
  assinatura foi feito.

## Continuidade — planejamento em PDF

- Criados `docs/PLANEJAMENTO_ATUALIZACOES_FUTURAS.pdf` (4 páginas) e o Markdown-fonte
  `docs/PLANEJAMENTO_ATUALIZACOES_FUTURAS.md` para facilitar futuras revisões.
- O documento organiza correções rápidas, validação dos módulos locais, aparência e
  desempenho, além dos projetos de nuvem, rede, vídeo e formatos avançados que devem
  permanecer separados.
- Validação local aprovada: estrutura PDF e quatro páginas confirmadas por `file`,
  leitura OCR do texto em português e `git diff --check`. Nenhum APK intermediário ou
  signed, release, merge na `main`, alteração de versão ou assinatura foi feito.
