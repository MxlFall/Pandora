# Ordem de trabalho · Pandora 0.40 (versionCode 86)

Leia antes: o [TXT de continuidade](PANDORA_PROGRESSO.md) traz as regras; o progresso traz o estado. Este documento organiza a execução por grupo. Não repita a vistoria: os arquivos e tamanhos abaixo já foram conferidos na branch `reconstrucao/pandora-0.39`.

## Restrições técnicas

- **Edição de arquivos grandes:** o conector GitHub do chat não tem edição parcial. Cada alteração exige o conteúdo inteiro do arquivo. Arquivos acima de cerca de 20 KB não devem ser editados por esse caminho. Use um clone local com diff, como no Codex ou no ChatGPT com terminal.
- **Compilação:** o ambiente de chat não tem Android SDK. Só há compilação pelo workflow `android-release.yml`, que roda em push que altere `app/build.gradle.kts` na branch de reconstrução.
- **Versão:** `versionCode = 86` e `versionName = "0.40"` só entram no último commit de código, porque disparam o release assinado.
- **Assinatura e identificador:** não alterar `applicationId` (`com.mxlfall.pandora`), keystore nem secrets. A checagem de identidade em `android-release.yml` espera o certificado `dd8b245f…64a569d`.

## Tamanhos verificados (bytes, branch `reconstrucao/pandora-0.39`)

| Arquivo | Tamanho |
|---|---|
| `app/src/main/java/com/mxlfall/pandora/PandoraMediaActivity.kt` | 147.291 |
| `app/src/main/java/com/mxlfall/pandora/PandoraNativeBridge.kt` | 118.661 |
| `app/src/main/java/com/mxlfall/pandora/LocalExplorerActivity.kt` | 60.937 |
| `app/src/main/java/com/mxlfall/pandora/PandoraDocumentActivity.kt` | 60.835 |
| `app/src/main/assets/pandora/app.js` | 183.816 |
| `app/src/main/assets/pandora/style.css` | 127.061 |
| `app/src/main/assets/pandora/android-adapter.js` | 211.246 |
| `app/src/main/java/com/mxlfall/pandora/PandoraPlaybackService.kt` | 17.210 |
| `app/src/main/java/com/mxlfall/pandora/PandoraWebActivity.kt` | 21.569 |
| `app/src/main/java/com/mxlfall/pandora/PandoraSafStorage.kt` | 21.252 |
| `app/src/main/java/com/mxlfall/pandora/PandoraArchiveEditor.kt` | 14.613 |
| `app/src/main/java/com/mxlfall/pandora/PandoraMusicTags.kt` | 6.352 |
| `app/src/main/java/com/mxlfall/pandora/LocalFileOperations.kt` | 8.733 |
| `app/src/main/java/com/mxlfall/pandora/FileTransferEngine.kt` | 5.011 |
| `app/src/main/java/com/mxlfall/pandora/BatchRename.kt` | ~4.500 (com `naturalCompare`, commit `da19019`) |

## Grupo 1 · Gerenciador de arquivos e desempenho (referência: EX File Manager)

Pendências já identificadas:

1. **Mover pastas** é recusado em `FileTransferEngine.kt` ("use Copiar"). Implementar com cópia recursiva verificada e remoção da origem somente depois da verificação, sem apagar parcial.
2. **Verificação SHA-256** relê o destino inteiro, dobrando o I/O. Manter a verificação (integridade é exigência do TXT). Medir antes de qualquer otimização no Moto E7.
3. **Confirmação de exclusão** do explorador legado (`LocalExplorerActivity.kt`) ainda lista nomes. Mostrar somente quantidade de arquivos e pastas e o tamanho total, com a escolha "Mover para a lixeira" marcada por padrão.
4. **Esconder do módulo** deve aceitar seleção vazia e restaurar a visibilidade. Verificar `app.js` e `PandoraNativeBridge.kt`.
5. **Ordenação natural** em listas: reutilizar `naturalCompare` (já em `BatchRename.kt`) em vez de criar outra função.

Aceite: testes JVM para a lógica de transferência e ordenação; teste de aparelho para SAF, SD e cancelamento.

## Grupo 2 · Galeria e visualizadores (referência: Galeria)

1. Imagens: fechar arrastando para cima **somente sem zoom**, sem conflito com panorâmica e navegação (`PandoraMediaActivity.kt`).
2. Zoom por toque duplo seguido de arrastar, além do zoom por pinça já existente.
3. Menu de visualização: colunas de 1 a 8 em linha única, uma configuração para retrato e paisagem, sem configuração de espaçamento e sem agrupamento de mídias.
4. GIF animado: uma única caixa de seleção, desativada por padrão.
5. Ações compartilhadas com o explorador: renomear, compartilhar, abrir com, apagar (com a escolha de lixeira), copiar, cortar, favoritar, propriedades.
6. Edição (`PandoraImageEdit.kt`): corte, rotação, ajustes e exportação com qualidade, preservando o original.

Aceite: mesmo visualizador ao abrir imagem pelo Arquivos ou pela Galeria; mesmo player ao abrir vídeo pelos três caminhos.

## Grupo 3 · Biblioteca e leitores (referência: Leitor de Quadrinhos)

1. Organização: capas, coleções, progresso, histórico e "continuar de onde parou" (`PandoraBookReader.kt`, `PandoraArchiveBrowser.kt`).
2. CBR, CBZ, CB7 e CBT: extração compartilhada com Compactados, ordem numérica natural das páginas, carregamento sob demanda e cache limitado.
3. Direção ocidental e oriental, página única e dupla, zoom e ajuste de largura e altura, seleção direta de página, marcadores.
4. PDF: corrigir extração e exportação. Ao cortar páginas, oferecer cópia ou alteração explícita do original; nunca sobrescrever sem escolha.
5. Não tratar EPUB, DOCX e FB2 como imagens. Preservar os motores existentes (`PandoraDocumentActivity.kt`, 60 KB).

Aceite: abrir o mesmo arquivo pelo Arquivos e pela Biblioteca leva ao mesmo leitor e ao mesmo progresso.

## Grupo 4 · Música e metadados (referência: iTag e Música)

1. Player: uma só barra inferior, sem rodapé duplicado; controles de anterior, play, próximo, aleatório, repetição e progresso.
2. Notificação: ação X para parar e remover; preservar a estrutura já aprovada.
3. Editor de tags: título, artista, álbum, artista do álbum, faixa, ano, gênero e capa. Hoje só MP3 individual (`PandoraMusicTags.kt`). Falta edição em lote, outros contêineres e renomeação por tags.
4. Toda edição: backup antes, validação de integridade depois, prévia, desfazer. Sem recodificar o áudio.
5. Atualizar o índice de mídia e as listas após qualquer edição.

Aceite: SHA-256 do áudio decodificado inalterado após editar só as tags.

## Grupo 5 · Menus, avisos, configurações e integração

1. **Avisos de beta, teste ou demonstração** removidos das telas em uso. Preservar avisos de permissão, erro, segurança e confirmação de ação irreversível.
2. **Configurações gerais e específicas** com uma única fonte de verdade, acessíveis por ambos os caminhos, sem duplicação.
3. **Hatchable:** `web-preview/` já foi removido (commits `33930ce`–`089535b`). `docs/HATCHABLE_ANDROID_INTEGRACAO.md` foi marcado como histórico; menções restantes em documentos antigos devem ser mantidas apenas como registro, sem reapresentar o fluxo obsoleto como arquitetura atual.
4. Padronizar menus compactos, com ícones, sem textos descritivos repetidos, e o comportamento do botão Voltar (fecha só a camada mais recente).

Aceite: nenhum aviso de beta visível; Voltar retorna à origem com o contexto preservado.

## Escopo adicional obrigatório antes do APK 0.40 (17/12/2026)

- APK/XAPK: miniatura do ícone real, cache e fallback; XAPK lê APK base interno com limites de tamanho, sem instalar. Explorar ambos como ZIP em modo de leitura, copiar/extrair entradas com validação de caminhos; instalação separada. Não modificar pacote assinado implicitamente.
- Integração Android: ACTION_VIEW com MIME e extensões adequadas para imagens, vídeos, áudio, PDF, EPUB, DOCX, quadrinhos, ZIP/RAR/7Z, APK/XAPK. Aceitar content URI com concessão de leitura, sem exigir caminho físico; usar motor compartilhado, preservar original, cache limitado e limpar temporários. Testar abertura externa e retorno à origem nas APIs 29/35; escolha de padrão depende do Android.
- Reprodução: música e vídeo com preferências independentes, padrão manual (sem continuar após sair do player); botão de fones ativa segundo plano para sessão. Modo automático opt-in. Testar Home, Voltar, troca de módulo, tela bloqueada, notificação X e ausência de serviço residual.
- Nuvens: seção recolhível na Home, contas múltiplas por provedor, nomes personalizados, navegação nativa de pastas, listar/pesquisar/criar/renomear/excluir/copiar/mover quando suportado, upload/download com progresso/cancelamento, abrir mídia/documentos nos motores internos. Drive e MEGA prioritários; TeraBox (antigo DuBox) depende de API autorizada; OneDrive, Dropbox e WebDAV adicionais propostos. Autenticação oficial, tokens protegidos, sem senhas em logs, sem segredos no APK, revogação e isolamento por conta. Não substituir integração por link externo; OAuth pode usar navegador de autorização e retornar ao app. Backup existente é independente do explorador remoto. Validar operações reais e permissões de cada provedor; não declarar suporte sem teste. Dependências de credenciais, aprovação OAuth, SDK/API ou disponibilidade devem ser explicitadas antes da release.

- Desenhos em camadas (PSD/PSB e ibisPaint IPV): visualizador de camadas somente leitura, integrado ao visualizador compartilhado de imagens. Painel recolhível com nome, miniatura sob demanda, hierarquia/grupos e estado original de visibilidade quando identificáveis; alternar individualmente ou por grupo, mostrar/ocultar todas, isolar camada e restaurar visibilidade original. Recompor a imagem na ordem correta preservando transparência, opacidade e modos de mistura/máscaras suportados. Exportar PNG das camadas atualmente visíveis, com fundo transparente quando aplicável, resolução original como padrão, exportação incremental por faixas sem exigir bitmap completo; resolução reduzida somente mediante escolha explícita, com limites de segurança documentados e mensagem clara em falha; nunca editar/sobrescrever PSD/PSB/IPV. Estado de visibilidade apenas da sessão. Não adicionar desenho, pincéis ou edição de camadas. Estado atual confirmado: PandoraPsdPreview lê apenas a composição achatada RGB/cinza 8-bit RAW/RLE e pula a seção layer/mask; PandoraIpvPreview busca PNG incorporado validado por CRC e não decodifica camadas. Priorizar parser/compositor PSD/PSB com limites de registros, canais, offsets, pixels e descompressão, testes com camadas reais e comparação de exportação; investigar estrutura IPV com arquivos de teste reais (não confundir PNGs embutidos com camadas). Sinalizar recursos não suportados (máscaras, clipping, efeitos, modos de mesclagem, profundidades etc.) e não apresentar composição inexata como fiel. Manter prévia achatada como fallback claramente identificado. Suporte IPV por camadas depende de análise de formato e amostras; não prometer compatibilidade universal sem validar. Solicitação incluída no escopo pré-APK 0.40.

## Grupo 6 · Validação, compatibilidade e APK

Ordem obrigatória:

1. Compilação e testes JVM passando na branch (`gradle :app:testDebugUnitTest`).
2. `visual-regression.cjs` passando.
3. Falha conhecida: a navegação na API 29 (Android 10) não encontrou rótulos no WebView 74 na execução `49707157074`. Capturar tela e árvore de acessibilidade antes de corrigir; não desabilitar a asserção.
4. Versão: `versionCode = 86` e `versionName = "0.40"` em `app/build.gradle.kts` **somente** neste ponto.
5. Workflow de release assinado; conferir certificado, `applicationId`, `minSdk 29` e `targetSdk 35`.
6. Teste de upgrade a partir da 0.38 (84) nas APIs 29 e 35.
7. Registrar no `PANDORA_PROGRESSO.md` o link do artefato, o SHA do commit e os testes executados.

Definição de pronto: um item só é marcado como concluído com teste executado. Compilar não basta.
