# Pandora · reconstrução 0.39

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
