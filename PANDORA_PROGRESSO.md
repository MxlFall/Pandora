# Pandora · reconstrução 0.39

Branch `reconstrucao/pandora-0.39`, criada a partir de `feat/native-media-v014` em 2535c20477f8555aafb71d89ea44688a63830013. A main c2f2b57 contém 0.14.0 (17). PRs 1 e 2 e tags de retenção conferidos. O corpo da [release anterior](https://github.com/MxlFall/Pandora/releases/tag/apk-retention-run-48094207685-1) identifica a origem do APK 0.38 (84), mesmo com a tag apontando para main. SHA-256 do APK conferido. apksigner validou o certificado dd8b245f3840c7ad6ad9b1c11048c35ec5703ac6275940822854f7e9364a569d. aapt confirmou com.mxlfall.pandora, mínimo 29, alvo 35. Manter assinatura e incrementar para 85.

## Vistoria e referências

- Aplicativo híbrido Android com Kotlin, WebView local, Compose, Media3, leitores e serviços nativos. A tarefa syncPandoraVisual sobrescreve arquivos Android com cópias externas durante a compilação. A interface efetivamente distribuída está no APK acima. Preservar o catálogo lido pelo Kotlin, a política de conteúdo local e a ponte.
- EX File Manager. Consultados os três documentos REFERENCIA_EX em docs, inclusive seleção, transferência, lixeira e navegação. Binário ainda indisponível.
- Home. Captura recebida com dois cartões, analisador, seis atalhos e seções expansíveis. As marcas foram exibidas na conversa. Conferir disponibilidade dos PNGs originais com transparência.
- Inspeção estática dos manifestos e recursos dos XAPKs, sem executá-los. Leitor 1.0.121 (ru.androidtools.comic_book_magazine_reader_cbr_cbz) inclui controles de coleções, marcadores, capas, seleção de páginas e direção oriental. iTag 3.1.1 (mobi.infolife.itag) tem campos de faixa, artista, álbum, edição em lote e opções de capa. Presença nos recursos não comprova comportamento.
- Conferidos ROADMAP-POS-V027 e requisitos do TXT. O leitor reconhece CBR e CBZ, faltam CB7 e CBT no roteamento. Música já tem serviço, fila e playlists. Editor de tags e equalização exigem verificação separada. Imagens têm edição e panorama. SAF, ZIP, RAR, 7Z, favoritos e restauração possuem código, ainda sem validação em aparelho. Rede não tem motor confirmado.
- Falhas reproduzíveis por inspeção do código da base. A confirmação lista nomes e bloqueia exclusão direta, Esconder rejeita seleção vazia, o painel não guarda minimização por tarefa e o menu da Galeria duplica colunas.
- Varredura inicial de nomes de arquivos e padrões de tokens e chaves no histórico sem correspondências. Releases listadas contêm APKs e ZIPs de builds. Isso não é garantia de ausência de segredos.
- Gradle 8.9 resolveu o grafo debugCompileClasspath. Sem /dev/kvm. Pendentes testes de compilação, de regressão e de aparelho. Próximo grupo inclui desacoplamento, identidade, navegação e operações compartilhadas.
