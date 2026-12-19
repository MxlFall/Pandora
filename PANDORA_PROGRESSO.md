# Pandora · progresso consolidado

## Grupo desempenho/seleção (Vibe) — branch `vibe/desempenh-selecao-3f2f4d`

Base: `reconstrucao/pandora-biblioteca` (0.39, versionCode 85), a atualização mais avançada encontrada. Nenhum merge na `main` e nenhuma versão/APK publicado.

### Commit `4cf2ac1`

Escopo: desempenho do explorador de arquivos, miniaturas e sistema de seleção.

Implementado (código revisado por diff; **nenhuma compilação ou teste executado** — ver limitações):

- **Desempenho:** listagem, metadados (tamanho/tipo/data) e ordenação do explorador agora rodam em `Dispatchers.IO`; a composição não faz mais leitura de disco por item (`file.length()`, `lastModified()`, `isDirectory`). Renomear/criar pasta/criar arquivo movidos para `Dispatchers.IO`. `FileObserver` com debounce de 350 ms para evitar recarregamentos em série. Scroll é preservado porque os keys das listas (`absolutePath`) são estáveis.
- **Miniaturas (`FilePreview.kt`):** cache persistente em disco (`cacheDir/pandora-thumbs`, MD5 da chave path+data, limite de 240 itens, removal dos mais antigos) além do cache em memória; cooldown de 15 s para falhas de decode (`PandoraThumbnailCooldown`); miniaturas de **APK, XAPK, PSD/PSB e documentos (PDF/CBZ/CBR/CB7/CBT)** reutilizando `PandoraXapkPreview`, `PandoraPsdPreview` e `PandoraBookCover`. Carregamento continua sob demanda na thread de I/O e cancelado ao sair da composição.
- **Seleção:** toque longo inicia a seleção (como antes); **arrastar após toque longo** seleciona/desseleciona os itens sob o dedo; **modo intervalo** no menu de seleção (primeiro toque define âncora, segundo seleciona o intervalo); **inverter seleção** e **limpar seleção** no menu; selecionar todos e as ações existentes (copiar, cortar, apagar, renomear, compartilhar, propriedades) preservados. Lógica pura em `ExplorerSelection.kt` com testes em `ExplorerSelectionTest.kt`.

### Commits `14bd42c` e `be82ac8` (segunda rodada, conforme diretrizes)

- **Análise das 22 commits divergentes da `main`:** 7 são de CI; dos demais, as
  features de visualizador 0.14.0 têm equivalentes evoluídos na linha 0.39
  (fila de vídeo `a2a7bc2`, PiP `e601e35`, export PNG `5d125f1`, etc.). Nenhum
  porte direto de código; apenas o workflow de CI foi पोर्टado.
- **PR #2 (ZIP 0.15.0):** supersedida pela linha 0.39 — `tryLocalMove` em
  `LocalFileOperations`, `PandoraArchiveBrowser` com paginação de 100, previews
  limitados, cache de índice limitado e os mesmos testes já existem e são mais
  avançados. Sem conflito com a PR #3. Recomendação: encerrar a PR #2 (a decisão
  é do mantenedor).
- **CI:** `cleanup-old-apks.yml` da main portado sem alterações (preserva 5 APKs
  assinados, só remove após SHA-256; ativação plena após merge na branch
  padrão). `android-debug.yml` da linha 0.39 já permite build de validação por
  `workflow_dispatch` em qualquer branch, separando dev de release.
- **PR #3 revisada:** drag-select centralizado no contêiner com auto-scroll e
  consumo de eventos somente após toque longo; intervalo cumulativo
  (`rangeUnion`) com ancora invalidada e testes de sobreposição; cache de
  miniaturas LRU por bytes (32 MiB), chave completa, escrita atômica e
  decodificações limitadas a 2 simultâneas com generate único por chave.
- **Revisão da galeria (`PandoraMediaActivity`/`PandoraNativeBridge`/`PandoraWebActivity`):**
  sem reescrita — a linha 0.39 já possui índice MediaStore em dois estágios com
  cache em disco, URLs diretas via WebViewAssetLoader (sem Base64 para mídia
  regular), cache de miniaturas com cooldown e `onDestroy` completo (executors,
  WebView, players). Debug do WebView limitado a builds de debug por `FLAG_DEBUGGABLE`. Oportunidades
  futuras: paginação de pastas enormes no renderizador JS e perfilagem em aparelho.
- **SVG:** rasterização segura no Compose continua pendente — o Android base não
  renderiza SVG; exigir dependency (androidsvg) ou renderizador dedicado, a decidir
  com validação de CI.
- **Versão/assinatura:** não alteradas. Próxima pública possivelmente 0.40 /
  versionCode 86+, a confirmar contra o maior versionCode distribuído e o APK
  instalado. Application ID e chave de assinatura preservados; nenhum APK publicado.

### Rodada CI (run 50522870609 — falha de compilação e correções)

- Build manual do Actions falhou em `:app:compileDebugKotlin` com 17 erros.
  Correções no commit `45d3522`: gesture reescrito sem `viewConfiguration`,
  timeout e `scrollBy` (ativação por flag de `onLongClick`, coordenadas em
  root); `decodeBytes` com nulidade explícita; `trimDiskCache` com
  `minByOrNull`; SVG/SVGZ rasterizado com androidsvg (dependency já existente),
  seguro e limitado à dimensão pedida. Auto-scroll removido desta rodada e
  remanejado para depois da compilação verde.
- **Descoberta estrutural:** a base `reconstrucao/pandora-biblioteca` está 93
  commits atrás do topo de `reconstrucao/pandora-0.39` (trabalho de estabilidade,
  índice e workflows `android-checks.yml`/`android-selection-smoke.yml` ausentes).
  Os arquivos Gradle são idênticos entre as bases, e a 0.39 compila Kotlin no CI
  (`Pandora Reconstruction Checks` em sucesso). Rebase da branch de trabalho
  sobre o topo da 0.39 aguarda decisão do mantenedor; as 2 commits exclusivo da
  biblioteca (ordenação natural ZIP/CBZ e docs) serão preservados.
- Próximo passo: nova execução manual do workflow Android Debug APK na branch
  (o agente não tem permissão de `workflow_dispatch` — HTTP 403).

Limitações e pendências deste grupo:

1. **Compilação pendente:** sem JDK/Android SDK no ambiente. A branch não está na lista de push do `android-release.yml`; validar com `workflow_dispatch` (Android Debug APK) e rodar os testes unitários antes de integrar.
2. **Arraste de seleção não consome eventos de toque** para não quebrar a rolagem; em listas longas o conteúdo pode rolar junto com a seleção. Comportamento a validar no Moto E7.
3. **SVG/SVGZ** não ganhou miniatura raster no explorador Compose (o decoder nativo não renderiza SVG); continuam com ícone genérico. No player WebView o SVG continua funcional.
4. **Galeria (`PandoraMediaActivity.kt`) não revisada neste grupo**; ela já usa o cache em disco do `PandoraNativeBridge`. Seleção e miniaturas da galeria ficam para grupo seguinte.
5. **Divergência de versões por resolver:** `main` está em 0.14.0 (versionCode 17) com correções de CI ausentes na linha 0.39; a PR #2 (0.15.0, ZIP) continua aberta sobre a `main`. Décisão necessária sobre qual linha seguir e como reconciliar os commits de CI.

---

# Pandora · reconstrução Biblioteca (grupo 3)

Branch `reconstrucao/pandora-biblioteca`, criada em `c58d3a6` a partir de `reconstrucao/pandora-0.39`. O histórico completo continua em [PANDORA_PROGRESSO.md da branch base](https://github.com/MxlFall/Pandora/blob/reconstrucao/pandora-0.39/PANDORA_PROGRESSO.md), que não é copiado para cá.

Responsável por este escopo: grupo 3 completo (Biblioteca, documentos e leitores de quadrinhos). O ChatGPT trabalha em `reconstrucao/pandora-0.39`. Esta branch não recebe merge, versão nova ou APK até decisão explícita.

## Commits

- `c58d3a6`: criação da branch a partir de `reconstrucao/pandora-0.39`. Já inclui os commits de explorador, galeria e miniaturas feitos na base até esse ponto.
- `1c0018c`: `PandoraArchiveBrowser.kt`. A listagem de ZIP e CBZ passa a usar ordem natural (`pagina2` antes de `pagina10`), reutilizando `naturalCompare` de `BatchRename.kt`. Antes, usava ordem alfabética. Pastas continuam primeiro.

## Implementado e testado

- Somente `1c0018c`. Nenhum teste foi executado: não há Android SDK neste ambiente e a branch não dispara compilação (ver riscos).

## Pendente no grupo 3, por prioridade

1. **Leitor de páginas:** confirmar que CBZ, CBR, CB7 e CBT usam a mesma ordem natural no leitor, e não apenas na listagem. Arquivos: `PandoraDocumentActivity.kt` (60,8 KB), `PandoraBookReader.kt`, `PandoraArchiveFormats.kt` (21 KB, formatos especiais).
2. **CB7 e CBT:** aplicar a ordem natural em `PandoraArchiveFormats.allItems` e `directory`.
3. **Modos de leitura:** direção ocidental e oriental, página única e dupla, zoom e ajuste, seleção direta de página, marcadores.
4. **PDF:** exportação de páginas e ferramentas. Ao cortar, pedir escolha explícita entre cópia e alteração do original, sem sobrescrever por padrão.
5. **EPUB, DOCX e FB2:** visualização como texto, sem tratá-los como imagens. Reutilizar os motores existentes.
6. **Biblioteca:** capas, coleções, histórico e progresso (interface em `app/src/main/assets/pandora/app.js`, 184 KB).
7. **Integração com o gerenciador:** o mesmo leitor e o mesmo progresso ao abrir um arquivo pelo Arquivos ou pela Biblioteca.
8. **Desempenho:** carregamento sob demanda, cache limitado e teste de arquivos grandes no Moto E7.

## Riscos e decisões

- **Compilação:** `android-release.yml` dispara em push apenas para `main`, `feat/native-media-v014` e `reconstrucao/pandora-0.39`. Esta branch não está na lista, então não compila automaticamente. Para validar, é preciso adicioná-la à lista de push ou usar `workflow_dispatch`. A checagem de identidade do workflow também só cobre `reconstrucao/pandora-0.39`.
- **Edição de arquivos grandes:** o conector exige reenviar o arquivo inteiro. Cada alteração deve ser conferida por diff antes do commit.
- **Versão e assinatura:** não alteradas. `versionCode 86` e `versionName 0.40` ficam para o último commit de código, sob decisão de quem for compilar.
