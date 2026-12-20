# Ordem de trabalho · Pandora 0.40 (versionCode 86)

Leia antes: o [TXT de continuidade](PANDORA_PROGRESSO.md) traz as regras; o progresso traz o estado. A [vistoria final de 19/12/2026](VISTORIA_FINAL_0.40.md) é a referência atual para pendências e bloqueios. Este documento preserva o planejamento histórico; itens já resolvidos não devem ser reabertos sem evidência nova.

## Restrições técnicas

- **Edição de arquivos grandes:** o conector GitHub do chat não tem edição parcial. Cada alteração exige o conteúdo inteiro do arquivo. Arquivos acima de cerca de 20 KB não devem ser editados por esse caminho. Use um clone local com diff, como no Codex ou no ChatGPT com terminal.
- **Compilação:** o ambiente local não tem Android SDK configurado. Os workflows `android-checks.yml` e `android-debug.yml` validam a branch de desenvolvimento; os smokes de emulador são separados do release assinado.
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
| `app/src/main/java/com/mxlfall/pandora/BatchRename.kt` | ~4.500 (com `naturalCompare`, commit `da19019`) |

## Grupo 1 · Gerenciador de arquivos e desempenho (referência: EX File Manager)

O motor de transferência, a movimentação de pastas, a confirmação compacta de exclusão,
o "Esconder do módulo" e a ordenação natural já estão implementados. A verificação
SHA-256 foi mantida propositalmente para integridade. Pendências reais:

1. Validar SAF, cartão SD e cancelamento em aparelho físico.
2. Medir consumo de memória e desempenho no Moto E7 em aparelho real.
3. Os smokes de seleção e abertura externa passaram nas APIs 29/35 na branch atual;
   repeti-los após alterações futuras antes do release.

Aceite: testes JVM e smokes passando; validação de aparelho para SAF, SD e cancelamento.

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
3. Editor de tags: título, artista, álbum, artista do álbum, faixa, ano, gênero e capa. A edição individual e em lote de MP3 e a renomeação por tags já existem (`PandoraMusicTags.kt`). Outros contêineres e a revisão completa de formatos continuam pendentes.
4. Toda edição: backup antes, validação de integridade depois, prévia, desfazer. Sem recodificar o áudio.
5. Atualizar o índice de mídia e as listas após qualquer edição.

Aceite: SHA-256 do áudio decodificado inalterado após editar só as tags.

## Grupo 5 · Menus, avisos, configurações e integração

1. **Avisos de beta, teste ou demonstração** removidos das telas em uso. Preservar avisos de permissão, erro, segurança e confirmação de ação irreversível.
2. **Configurações gerais e específicas** com uma única fonte de verdade, acessíveis por ambos os caminhos, sem duplicação.
3. **Hatchable:** `web-preview/` já foi removido (commits `33930ce`–`089535b`). `docs/HATCHABLE_ANDROID_INTEGRACAO.md` foi marcado como histórico; menções restantes em documentos antigos devem ser mantidas apenas como registro, sem reapresentar o fluxo obsoleto como arquitetura atual.
4. Padronizar menus compactos, com ícones, sem textos descritivos repetidos, e o comportamento do botão Voltar (fecha só a camada mais recente).

Aceite: nenhum aviso de beta visível; Voltar retorna à origem com o contexto preservado.

## Escopo adicional herdado — decisão do mantenedor antes do APK 0.40

A seção abaixo foi herdada do planejamento anterior e **não está implementada**. Se
algum item for obrigatório para a 0.40, ele continua sendo um bloqueio real; não deve
ser marcado como concluído nem tratado como funcionalidade já existente.

- APK/XAPK: miniatura do ícone real, cache e fallback; XAPK lê APK base interno com limites de tamanho, sem instalar. Explorar ambos como ZIP em modo de leitura, copiar/extrair entradas com validação de caminhos; instalação separada. Não modificar pacote assinado implicitamente.
- Integração Android: ACTION_VIEW com MIME e extensões adequadas para imagens, vídeos, áudio, PDF, EPUB, DOCX, quadrinhos, ZIP/RAR/7Z, APK/XAPK. Aceitar content URI com concessão de leitura, sem exigir caminho físico; usar motor compartilhado, preservar original, cache limitado e limpar temporários. Testar abertura externa e retorno à origem nas APIs 29/35; escolha de padrão depende do Android.
- Reprodução: música e vídeo com preferências independentes, padrão manual (sem continuar após sair do player); botão de fones ativa segundo plano para sessão. Modo automático opt-in. Testar Home, Voltar, troca de módulo, tela bloqueada, notificação X e ausência de serviço residual.
- Nuvens: seção recolhível na Home, contas múltiplas por provedor, nomes personalizados, navegação nativa de pastas, listar/pesquisar/criar/renomear/excluir/copiar/mover quando suportado, upload/download com progresso/cancelamento, abrir mídia/documentos nos motores internos. Drive e MEGA prioritários; TeraBox (antigo DuBox) depende de API autorizada; OneDrive, Dropbox e WebDAV adicionais propostos. Autenticação oficial, tokens protegidos, sem senhas em logs, sem segredos no APK, revogação e isolamento por conta. Não substituir integração por link externo; OAuth pode usar navegador de autorização e retornar ao app. Backup existente é independente do explorador remoto. Validar operações reais e permissões de cada provedor; não declarar suporte sem teste. Dependências de credenciais, aprovação OAuth, SDK/API ou disponibilidade devem ser explicitadas antes da release.

- Desenhos em camadas (PSD/PSB e ibisPaint IPV): visualizador de camadas somente leitura, integrado ao visualizador compartilhado de imagens. Painel recolhível com nome, miniatura sob demanda, hierarquia/grupos e estado original de visibilidade quando identificáveis; alternar individualmente ou por grupo, mostrar/ocultar todas, isolar camada e restaurar visibilidade original. Recompor a imagem na ordem correta preservando transparência, opacidade e modos de mistura/máscaras suportados. Exportar PNG das camadas atualmente visíveis, com fundo transparente quando aplicável, resolução original como padrão, exportação incremental por faixas sem exigir bitmap completo; resolução reduzida somente mediante escolha explícita, com limites de segurança documentados e mensagem clara em falha; nunca editar/sobrescrever PSD/PSB/IPV. Estado de visibilidade apenas da sessão. Não adicionar desenho, pincéis ou edição de camadas. Estado atual: `PandoraPsdLayers` e `PandoraIpvLayers` implementam leitura e composição de camadas nos perfis reconhecidos, com limites de memória e exportação PNG; `PandoraPsdPreview` e `PandoraIpvPreview` mantêm a prévia achatada como fallback. Recursos avançados não suportados devem ser sinalizados, sem apresentar composição inexata como fiel. A validação com PSD/PSB/IPV reais do usuário continua pendente; não prometer compatibilidade universal sem amostras.

## Grupo 6 · Validação, compatibilidade e APK

Ordem obrigatória:

1. Compilação e testes JVM passando na branch (`gradle :app:testDebugUnitTest`).
2. `visual-regression.cjs` passando.
3. A falha antiga de rótulos no WebView 74 da execução `49707157074` já teve smokes posteriores aprovados na branch base. Na branch atual, seleção e abertura externa passaram nas APIs 29/35 (`50561547493` e `50560547833`); repetir após mudanças e não desabilitar asserções.
4. Versão: `versionCode = 86` e `versionName = "0.40"` em `app/build.gradle.kts` **somente** neste ponto.
5. Workflow de release assinado; conferir certificado, `applicationId`, `minSdk 29` e `targetSdk 35`.
6. Teste de upgrade a partir da 0.38 (84) nas APIs 29 e 35.
7. Registrar no `PANDORA_PROGRESSO.md` o link do artefato, o SHA do commit e os testes executados.

Definição de pronto: um item só é marcado como concluído com teste executado. Compilar não basta.
