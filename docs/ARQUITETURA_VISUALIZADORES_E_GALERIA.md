# Pandora — Arquitetura técnica para Galeria, Explorador e visualizadores

**Situação:** plano iniciado em 26/11/2026, após relato de “Nenhuma mídia encontrada” na Galeria v0.10.0.

**Fontes verificadas:** código efetivo do repositório `MxlFall/Pandora` (`PandoraMediaIndex.kt`, `PandoraNativeBridge.kt`, `PandoraFileCatalog.kt`, `android-adapter.js`, `app.js`, `formats.js`, `image-viewer.js`, `AndroidManifest.xml` e `build.gradle.kts`); relatos e capturas recebidos no projeto. **Não houve pesquisa externa ao vivo nesta análise.** Versões recentes de bibliotecas, licenças e APIs devem ser confirmadas posteriormente antes de adicionar dependências.

## Compromissos inalteráveis

1. GitHub continua sendo a fonte oficial do APK assinado. Hatchable continua prévia visual rápida.
2. A linguagem de interface **marrom escuro e bege**, densidade compacta, aba superior, menus e comportamento de toque já definidos devem ser preservados.
3. O Android deve funcionar offline. WebView recebe somente HTML/CSS/JS locais, com acesso controlado à API nativa por ponte.
4. Nunca mostrar sucesso de operações não realizadas no armazenamento real.
5. O reconhecimento de extensão **não implica** decodificação, reprodução, instalação ou descompactação. Cada formato expõe a capacidade efetiva: `recognized`, `previewSupported`, `nativeViewer`, `externalOpen` e eventual motivo de indisponibilidade.
6. Toda operação destrutiva exige confirmação; exclusão deve preservar restauração pela Lixeira. Nenhum arquivo arbitrário obtém execução de scripts ou permissões ampliadas por estar aberto no visualizador.

## 1. Auditoria da Galeria v0.10.0

### Problema comprovado no código
- `PandoraMediaIndex.scan` consulta `MediaStore.Files`, filtra `MEDIA_TYPE_IMAGE` e `MEDIA_TYPE_VIDEO`, e só entrega os caminhos encontrados ao adaptador JS.
- `android-adapter.js` interpreta uma lista vazia como uma galeria sem mídia; `galleryHTML` apresenta “Nenhuma mídia encontrada”.
- O sistema não consultava as pastas de arquivos reais como alternativa. Portanto, **a mensagem não comprovava que não existiam imagens**.
- Uma varredura integral a cada abertura seria lenta; o cache, o lote inicial e a paginação devem continuar.

### Primeira correção em implementação
- Em `PandoraMediaIndex`, quando o MediaStore não encontra itens, procurar nas pastas acessíveis do armazenamento com limites de profundidade, diretórios e resultados.
- Dar prioridade a DCIM, Pictures, Movies, Download, Documents e Screenshots.
- Ignorar caminhos fora das raízes autorizadas, `Android/data`, `Android/obb`, cache e estruturas inacessíveis.
- Não reaproveitar indefinidamente caches vazios.
- Oferecer “Verificar novamente” quando nenhum item for localizado.
- Usar `MediaStore` quando disponível. A recuperação por arquivos é complementar, não substitui seu uso como índice principal.

### Melhorias posteriores
- Indexação incremental por volume, com persistência de caminhos e metadados (avaliar Room/SQLite).
- Reação a alterações usando observação apropriada do armazenamento, evitando varrer tudo a cada abertura.
- Fila separada para índices, miniaturas, visualizações e operações de arquivos.
- Miniaturas em memória e disco, tamanho e resolução adaptativos; abortar pedidos fora da área visível.
- Instrumentação de tempo de abertura e tempo até a primeira imagem, número de consultas/arquivos examinados, uso máximo de memória e falhas por codec.
- Tratamento específico para SD, diretórios não indexados, arquivos ocultos e formatos não convencionais.

## 2. Explorador

A listagem de pastas, a árvore de navegação, as miniaturas e a busca devem depender de um núcleo de dados compartilhado, não da reconstrução integral de páginas web.

- Modelo `FileEntry`: identificador, URI/caminho autorizado, pasta pai, nome, extensão, MIME validado, categoria, tamanho, datas, capacidade do visualizador, miniatura e estado da operação.
- Lista virtualizada e paginação para diretórios de milhares de itens, mantendo posição de rolagem entre abas.
- Ordenação e filtros consistentes em Galeria, Documentos, Música, Vídeos e pastas.
- Fila de operações com progresso, cancelamento, mensagens temporárias centrais, proteção contra conflito e logs recuperáveis.
- Operações reais validadas em arquivos descartáveis: copiar, mover entre volumes, renomear, propriedade recursiva, compartilhar, restaurar Lixeira.

## 3. Um registro central de formatos e capacidades

A referência atual `formats.js` registra **20 categorias**, **282 entradas** e **277 extensões únicas**. O Gradle extrai esse catálogo para `formats.json`, consumido por Kotlin via `PandoraFileCatalog`.

Manter um único registro com identificação por extensão e, quando necessário, assinatura do arquivo. Para cada entrada:
- extensão(ões), MIME(s), categoria e rótulo;
- método de leitura (nativo, biblioteca local, externo ou nenhum);
- capacidade de miniatura, propriedades, leitura, streaming, escrita ou extração;
- versão mínima do Android, codec necessário e limite de arquivo;
- motivo claro quando não for possível abrir internamente.

Não tentar visualizar como imagem um formato apenas porque seu `type` é `image`. RAW/PSD/SVG/JXL exigem decodificadores distintos ou fallback.

## 4. Visualizadores adequados — ordem de implementação

### Fase A — Fotos, vetores e vídeo (prioridade)
- Imagens comuns (JPG, JPEG, PNG, WebP, GIF, BMP, HEIC/HEIF, AVIF quando o Android suportar): visualização completa com toque para controles, zoom suave, pan somente quando ampliado, deslizar lateral com limiar curto, rotação e navegação sem reler toda a galeria.
- Decodificação controlada por tamanho/memória. Prévia imediata, original em resolução apropriada ao zoom e pré-carregamento de vizinhas, sem desenhar a foto progressivamente.
- RAW, TIFF, PSD/PSB, SVG/SVGZ, JPEG XL e similares: identificar primeiro; incorporar codecs/visualizadores específicos somente após pesquisa de bibliotecas e licenças.
- Vídeos: player offline adequado com faixa de progresso, pausa, velocidade, áudio e codecs disponíveis no dispositivo; avaliar integração Media3/ExoPlayer, confirmando versões/licenças antes do uso.

### Fase B — Textos, documentos e leitura
- TXT, MD, CSV, JSON, XML, programação e legendas: leitor de texto com codificação, pesquisa, numeração de linhas, seleção/cópia e limites para arquivos grandes; tratar conteúdo como texto, nunca executá-lo.
- PDF: renderizador de páginas com zoom, rolagem, miniaturas de páginas, pesquisa se houver extração de texto apropriada; avaliar API Android `PdfRenderer` e alternativas.
- EPUB/CBZ: leitores dedicados (paginação, índice, progresso e imagens), com parse seguro. CBR/CB7 exigem suporte a compactação adicional.
- DOCX/XLSX/PPTX/ODT/ODS/ODP: implementação por formato/bibliotecas verificadas, sem prometer compatibilidade completa de layouts complexos; fallback “Abrir com” transparente.

### Fase C — Música, arquivos e dados estruturados
- Música: biblioteca por tags, capas, reprodução em segundo plano e playlists, formatos e codecs detectados.
- ZIP, 7Z, TAR, GZ, RAR: navegar pelo índice do arquivo, pré-visualizar e extrair com proteção contra `../` (Zip Slip) e limites contra bombas de compressão. Licenças e capacidades precisam ser avaliadas.
- Fontes TTF/OTF: amostra tipográfica em tamanho ajustável.
- Modelos GLB/glTF/OBJ/STL: visualizador 3D local com limites de tamanho e bibliotecas confiáveis.
- APK: ícone, nome e propriedades do pacote; não executar código desconhecido para inspecioná-lo.
- Banco de dados SQLite: leitor de tabelas e esquemas em modo somente leitura, sem executar SQL arbitrário por padrão.
- Arquivos binários desconhecidos, imagens de disco e jogos: propriedades e visualização hexadecimal limitada; nada de declarar suporte visual completo sem decodificador específico.

## 5. Avaliação de opções técnicas — a verificar externamente

**Não verificadas com documentação atual nesta conversa:** versões recentes, licença/compliance, tamanho de dependência e segurança de Coil/Glide, AndroidX Media3, AndroidSVG, libarchive, bibliotecas para RAW, documentos Office, EPUB, CBR/RAR e 3D. Selecionar dependências só depois de revisão técnica documentada e teste em Android 10+.

Recomendação de arquitetura: camada visual compartilhada para consistência de menus e design; renderização/decodificação nativa em componentes isolados quando a WebView não atende desempenho ou formato. Isso preserva a aparência sem obrigar todas as mídias a passarem por código JavaScript.

## 6. Qualidade e validação antes da versão assinada

- Matriz: Android 10, 11/12, 13+, 15+; armazenamento interno e SD; permissões concedidas e recusadas.
- Galerias de referência: vazia, 10, 100, 1.000, 10.000 imagens; fotos 48 MP e tamanhos mistos; vídeos; arquivos .nomedia; arquivos não indexados.
- Testes: cold start, cache quente, primeira miniatura, scroll contínuo, abertura do visualizador, troca de foto, zoom, slideshow e consumo de memória.
- Proteger usuário: arquivos de teste para mudanças destrutivas, nunca usar dados reais sem respaldo.
- Publicação: mesmas alterações visuais sincronizadas Hatchable/GitHub, build Debug, testes de unidade, APK Release com mesma chave e verificação da assinatura, teste manual antes de considerar a regressão resolvida.

## 7. Critério de aceite da regressão atual

A Galeria precisa mostrar imagens que o Explorador consegue listar em `Pictures` ou `DCIM`, mesmo quando o índice MediaStore retorna zero, desde que o Android tenha autorizado acesso. Caso não haja permissões, mostrar erro de acesso em vez de “sem mídia”. O primeiro lote precisa aparecer sem carregar toda a biblioteca. O modo Galeria e o Explorador devem continuar usando a mesma paleta e organização visual.
