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
