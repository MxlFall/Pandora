# Pandora — handoff para Codex: Etapa 1 (Galeria)

Atualizado em 2026-12-27. **Este documento é um plano de execução, não uma certificação de testes.**

## Contexto obrigatório
- Repositório: `MxlFall/Pandora`; branch de trabalho: `pandora/ui-consistency-pass`.
- Objetivo: **concluir integralmente a Etapa 1 — Galeria** antes de passar às etapas de visualizador/editor de imagens e vídeos, camadas PSD/IPV, temas e APK assinado.
- Tema padrão: **preto e dourado**. Temas opcionais legítimos: Sirena, Claro, Grafite, Oceano e Floresta. **Não** criar um tema adicional “Vibe Preto e Dourado”.
- Preservar todas as funções existentes; evitar reescrita integral, duplicação de controles ou regressões.
- Referências enviadas pelo usuário: `Galeria_6.28.1.xapk` (Galeria Pro) e `RS File Manager_2.3.2(1).xapk` (RS File Manager). Inspecionar comportamento, fluxo, organização, carregamento e miniaturas **sem copiar código proprietário**. Os pacotes podem precisar ser disponibilizados novamente no ambiente Codex; não presumir que estejam no checkout Git.
- Integração visual Hatchable já foi realizada; não tratar como tarefa pendente. A fonte visual sincronizada pelo Gradle é `web-preview/hatchable/`; o adaptador nativo é `app/src/main/assets/pandora/android-adapter.js`.

## Código relevante
- `app/src/main/java/com/mxlfall/pandora/PandoraMediaIndex.kt`: consulta MediaStore, preview de 260 registros, catálogo completo limitado a 15.000, cache JSON, fallback de filesystem.
- `app/src/main/java/com/mxlfall/pandora/PandoraNativeBridge.kt`: endpoints `mediaIndex`, `mediaIndexFull`, `thumbnailUrl`, `thumbnailResponse`; cache LRU de miniaturas de 12 MiB.
- `app/src/main/assets/pandora/android-adapter.js`: indexação, atualização, assinatura de catálogo, cache de metadados, miniaturas e integração da Galeria.
- `web-preview/hatchable/app.js`: `galleryHTML`, `galleryMedia`, `galleryNavigate`, `gallerySelected`, `gallerySelectionAction`, `render` e menus.
- `web-preview/hatchable/style.css`: aparência da grade, seleção, controles e responsividade.
- `app/build.gradle.kts`: Android API 29+, Java 17, Gradle/AGP 8.7.3, Kotlin 2.0.21, `syncPandoraVisual`; assinatura release condicionada a variáveis `PANDORA_KEYSTORE_FILE`, `PANDORA_STORE_PASSWORD`, `PANDORA_KEY_ALIAS`, `PANDORA_KEY_PASSWORD`. Nunca armazenar chaves no Git.

## Trabalho já registrado na branch
- Paginação, proteção contra recursão circular, validação de mídia importada.
- Assinatura compacta do índice para evitar renderização quando o conteúdo não muda.
- Preservação da grade durante rescan manual.
- Agrupamento de respostas parcial/completa para reduzir piscadas.
- `af1cc86`: índice salvo ainda válido é entregue inteiro, sem preview de 260 seguido do mesmo catálogo.
- `11a3dd5`: seleções preservadas em atualização, pois índice truncado não prova exclusão. **A correção anterior de limpeza automática de seleção foi revertida.**
- Os commits são alterações de código, **não** evidência de testes funcionais.

## Problemas que Codex deve resolver e validar
1. **Piscadas e lentidão:** `render()` reconstrói `$('pages').innerHTML` e recria `<img>`; medir se indexação parcial/completa, ações, seleção e carregamento de metadados provocam recriações. Priorizar preservação de nós/URLs de miniaturas, renderização incremental ou atualização DOM localizada, sem quebrar outras abas.
2. **Cache de miniaturas:** investigar `thumbnailResponse` e `registerThumbnail`, requisições simultâneas, memória, decodificação de imagem/vídeo, tratamento de falhas, cancelamento, placeholders e cache reutilizável; medir com biblioteca grande e aparelhos fracos. Não confundir cache LRU em memória com cache persistente.
3. **Indexação:** verificar consistência MediaStore/fallback, cache obsoleto, índices parciais e truncados, pastas ocultas, permissões Android 10+, SD/USB, atualização após operações, e seleção preservada.
4. **Galeria funcional:** navegação por pastas, breadcrumb/voltar, álbuns, grade/lista, filtros, ordenação, pesquisa, paginação, multisseleção, selecionar tudo, menus e ações (abrir, reproduzir, compartilhar, localizar, propriedades, slideshow), arquivos ocultos e estados vazios/erro.
5. **Regressões:** não comprometer explorador de arquivos, editor/visualizadores, temas, abas, operações com arquivos, salvamento, segurança de caminhos e uso offline.

## Sequência de execução autônoma
1. Atualizar checkout da branch e ler código/testes/workflows reais; não pressupor que o README esteja atualizado.
2. Extrair metadados dos XAPK e comparar **comportamento observado** em Android/emulador quando possível. Registrar limites da comparação se os apps não puderem executar.
3. Reproduzir bugs com catálogo pequeno, 260+, milhares e >15.000 arquivos, imagens e vídeos mistos, reentrada na Galeria, rescan, seleção e rotação; capturar métricas de tempo, uso de memória, requisições e quantidade de reconstruções da grade.
4. Corrigir causas-raiz em commits pequenos e revisáveis; adicionar testes automatizados Kotlin/JS onde viável.
5. Executar `./gradlew testDebugUnitTest assembleDebug` (ou tarefas equivalentes verificadas no checkout) e instalar/testar no Android. Não afirmar teste de dispositivo se não executado.
6. Preparar APK assinado **somente** com credenciais de assinatura disponíveis e autorização vigente; verificar assinatura, package ID, versionCode/versionName e instalação. Se credenciais ausentes, deixar release bloqueado e informar exatamente o requisito; nunca improvisar uma nova chave como se fosse a assinatura existente.

## Critérios de aceite da Etapa 1
- Miniaturas não piscam em loop durante varredura, atualização, navegação ou seleção.
- Abertura inicial e retorno à Galeria responsivos; sem bloqueio da thread principal.
- Índice, cache, paginação, filtros, ordenação, pastas e pesquisa consistentes com arquivos reais.
- Seleção múltipla e ações operam corretamente inclusive com índice parcial/truncado.
- Sem perda de funcionalidades anteriores ou regressões em outros módulos.
- Evidências reproduzíveis de build e testes; pendências explicitamente identificadas.
- Só marcar Etapa 1 como concluída quando esses critérios forem demonstrados, não apenas quando compilar.

## Instrução pronta para Codex
“Continue autonomamente a Etapa 1 — Galeria do Pandora na branch `pandora/ui-consistency-pass`. Leia este handoff e o código real, use Galeria Pro e RS File Manager como referências observacionais, elimine as piscadas e lentidão das miniaturas, conclua e teste indexação, cache, navegação, seleção e menus. Preserve o tema preto e dourado e todas as funções existentes. Faça commits verificáveis, execute testes e build Android, reporte métricas e limitações. Não declare conclusão nem gere release assinado sem validação e credenciais apropriadas.”
