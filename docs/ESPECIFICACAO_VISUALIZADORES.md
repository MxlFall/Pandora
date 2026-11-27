# Pandora — especificação dos visualizadores (v0.14.3)

## Regras comuns
- Uma tela nativa para imagens, imagens animadas e vídeos reais da Galeria e do Explorador. Ordenação da origem, lista mista, swipe, controles sobrepostos, tela inteira, retrato/paisagem/automático, propriedades, compartilhar, abrir com, lixeira recuperável. Não confundir reconhecimento de extensão com decodificação.
- Ações futuras: favoritos, renomear, localizar, carrossel de miniaturas, seleção múltipla, pré-carregamento limitado, transição contínua acompanhando dedo, persistência de posição, acessibilidade e tratamento de arquivo removido.
- Documentos e áudio não entram na Galeria; no Explorador, visualizador específico por categoria. Segurança: leitura local, não executar scripts/macros; limites de memória; erros claros.

## Imagem
- Disponível em código: ImageDecoder, pinça 1–6×, duplo toque 2,5×, pan, girar 90°, ajustar ao espaço, reset de zoom, dimensões da prévia. JPEG/PNG/WebP/BMP; HEIF/HEIC/AVIF conforme Android; SVG/SVGZ sanitizado; PSD/PSB RGB/cinza composto 8-bit RAW/RLE; RPGMVP/PNG_ simples ou chave legítima. Sem edição de camadas.
- Pendente: renderização por tiles para imagens gigantes, TIFF/RAW/ICO/TGA/DDS/JXL conforme decodificadores específicos, EXIF completo, exportar cópia rotacionada, fundo quadriculado de transparência, comparação.

## Animação
- Novo: GIF e WebP animado quando ImageDecoder retorna AnimatedImageDrawable; pausar/retomar sem trocar de arquivo, zoom/pan/rotação, manter pausa ao retornar de segundo plano.
- Pendente: APNG real, velocidade, avançar quadro, linha de tempo, exportar quadros. Não declarar APNG animado se o decodificador só mostrar o primeiro quadro.

## Vídeo
- Disponível em código: Media3 local, play/pause/replay, seek, ±10s, velocidade 0,5–2×, repetir, PiP, fullscreen, swipe, retrato/paisagem. Novo: TextureView, zoom 1–5× com pinça e deslocamento, reset por duplo toque quando ampliado, ajustar/preencher/esticar. Ao mudar arquivo reseta zoom, orientação permanece. Em PiP reseta zoom. Codecs dependem do Android.
- Pendente: áudio/legendas, seleção de faixa, brilho/volume, salvar posição, fila automática configurável, bloqueio dos controles, prévia de seek, capturar quadro, reprodução de fundo apropriada, avaliar LibVLC para codecs/contêineres adicionais.

## Outros
- Já existente: listar/extrair ZIP e abrir externamente outros tipos. Ainda não há visualizadores internos completos de PDF, texto/código, áudio, Office, quadrinhos, 3D e binários.
- Ordem proposta: texto/código (UTF-8, busca, números de linha e somente leitura), PDF (PdfRenderer, paginação, zoom, miniaturas, depois busca), áudio (Media3, filas, tags), quadrinhos CBZ/CBR com limites, documentos de escritório (conversão segura, compatibilidade parcial), binários/hex (leitura paginada), 3D (OBJ/glTF com limites). Nunca executar HTML/SVG ativo, macros ou scripts.

## Aceitação antes de promover para main
1. Gradle compila, testes unitários, assinatura válida.
2. Mesma sequência JPG/GIF/MP4/PSD/SVG/MKV/RPGMVP pela Galeria e Explorador. Excluir e restaurar, abrir formato inválido sem travar.
3. Pinça, pan, duplo toque e reset em imagem/vídeo; rotação e modo paisagem preservam reprodução e enquadramento. Verificar TextureView e PiP no Android 10 e 15.
4. GIF animado pausa/retoma e não reinicia involuntariamente ao voltar do segundo plano; WebP animado quando suportado.
5. Seek por botão e barra com mídia curta/longa e no fim; replay, velocidade, ausência de codec; controle e barras ocultam sem deslocar conteúdo.
6. Nenhuma versão é considerada estável apenas com compilação. Testes físicos ainda necessários.

## Lote 1 — operações compartilhadas (v0.14.4)
- Renomear mídia individual mantendo extensão (mesmo backend BatchRename); fila atualizada após sucesso.
- Copiar e cortar: retorna à pasta de origem e usa clipboard nativo do Explorador; usuário escolhe destino e confirma Colar aqui.
- Localizar: abre a pasta de origem com o arquivo selecionado.
- Selecionar várias mídias na lista e mover para lixeira após confirmação; só remove da fila os arquivos efetivamente movidos.
- Na seleção da Galeria, copiar/cortar/renomear/compartilhar/apagar encaminham ao fluxo existente do Explorador, quando todos os arquivos estão na mesma pasta. Seleção entre pastas não é suportada por esse atalho.
- Validar renomear com colisão, nomes inválidos, extensão diferente; copiar/cortar e cancelar; localizar; lixeira com falha parcial, restauração; ação pela Galeria e Explorador. Compilação e testes reais pendentes.

## Lote 02 (v0.14.5)
- Barras sem fundo, vetores de traço da identidade Pandora, popup escuro e tema dos diálogos. Faixa de miniaturas compacta (janela de até 11), toque para navegar, badge de vídeo.
- Swipe acompanha dedo com prévia vizinha, snap/cancelamento; pré-carrega miniaturas anterior/próxima em worker separado, cache 8 MiB, não decodifica vídeos inteiros antecipadamente. Restaura última mídia pela lista em sequência idêntica (não ignora arquivo tocado). Busca ±10s usa comando disponível e seek exato, acumulação de toques e relógio otimista até confirmação. Não garante seek em arquivos sem índice/codec.
- Testar toque/arraste/zoom, seek em mesmo arquivo via as duas origens, vídeo sem busca, rotação, lixeira, lista após renomear, limite de memória, desempenho e contraste sobre vídeos claros. Compilação não equivale a teste físico.

## Lote 03 — v0.14.6
- Tema claro/escuro persistente na tela Configurações; menus nativos acompanham, superfície de mídia permanece preta. Nomes em uma linha com reticências sem alterar nome real.
- RPGMVP/PNG_: reconstrução do cabeçalho PNG padrão, validação CRC/IHDR/IDAT/IEND e fallback de chave explícita para formatos não compatíveis; arquivos originais intocados. Teste JVM de wrapper e corrupção. Não houve consulta ao site externo (web indisponível).
- Galeria: índice por pasta, evita renderizações quando snapshot idêntico, primeiras 20 miniaturas carregam com prioridade, cache de miniaturas 24 MiB incluindo PSD e RPGMVP; não promete ausência de atraso em mídia pesada.
- Transições: miniatura do destino fica até imagem/primeiro quadro pronto, mensagem de carregamento só após 350 ms sem prévia; descarta tarefas de decodificação obsoletas antes de executar.
- Lote 03: brilho (deslize vertical esquerdo), volume (direito), bloqueio (botão de desbloqueio), posição de reprodução persistente por versão do arquivo, reprodução automática do próximo vídeo opcional (ignora imagens, desativada por padrão). Gestos só fora dos controles com vídeo sem zoom; brilho local à janela. Testar vídeo curto, seek, rotação, PiP, pasta mista, suspensão, tema e arquivo grande. Sem validação física ainda.

## Lote 04 — v0.14.7
- Zoom de pixels opcional, 32–128× relativo ao ajuste, vizualização sem interpolação em BitmapDrawable quando ampliado. Limite real da prévia decodificada permanece (não recupera pixels descartados de imagens gigantes). Fundo automático quadriculado para transparência e dourado/tema para outras imagens, opções branco/preto/tema/quadriculado. Vídeo mantém preto. Barra inferior só miniaturas e lixeira; fila completa acessível por Mais > Ir para mídia. Diálogos de velocidade/enquadramento e novos seletores usam painel comum.
- IPV: classificação, indexação e tentativa de prévia PNG incorporada validada por CRC, maior área encontrada, limites de memória. Não há amostra real nem especificação confirmada; não é decodificação de camadas ou garantia de render final. Abrir com ibisPaint quando sem prévia.
- Lote 04: faixas internas de texto/áudio suportadas pelo Media3, importar SRT/VTT/SSA/ASS/TTML via seletor Android, captura PNG do TextureView (até 1920px), temporizador de pausa em sessão. Não garante estilo complexo de ASS nem grava captura em resolução original. Validar em aparelho.

## v0.14.9 — operações e transições
- Progresso real de cópia/movimento, ZIP e lixeira no Explorador: bytes do arquivo atual, itens totais, ocultar/reabrir, cancelamento cooperativo. Concluídos não são desfeitos. Duplicatas em transferência: pular/manter ambos, 40 s sem resposta pula; nunca substitui. ZIP mantém política de não sobrescrever. Exclusão permanente apenas na lixeira, confirmada. Painel é interno ao app, não serviço Android em segundo plano.
- Fundo selecionado aplicado também à prévia e à mídia vizinha durante swipe. Vídeo preto.

### Lote 05
- Cache de miniaturas local em disco (alvo 64 MiB/1800 itens, limpeza periódica) e memória, chave por versão do arquivo; mantém transparência de PNG/WebP/GIF. Não há benchmark físico.
- Espelhamento horizontal/vertical apenas na visualização; metadados EXIF via Android, sem edição. Conversor individual PNG/JPG/WebP via seletor de destino; RPGMVP→PNG recupera bytes originais; imagens especiais usam prévia composta, animações viram quadro estático, limite de 16 MP para outras imagens. JPG fundo branco; Android 10 WebP legado. Sem ZIP de conversões ainda.
- Zoom aprofundado: região de alta resolução carregada após gesto, somente JPEG/PNG opacos, orientação EXIF normal, quando prévia reduzida. Experimental; não é renderizador universal de tiles.
- Lixeira do visualizador recebe progresso e cancelamento, lixeira do Explorador recebe painel com ocultar/reabrir e resultado. Cancelamento não desfaz arquivos já finalizados.

- Testes de regressão: duplicata ignorada preserva origem/destino e continua transferência; cancelamento prévio não remove origem. Lixeira do visualizador: ocultar e reabrir pelo botão de status.

## v0.15.0 — desempenho, PSD e lixeira
- Galeria complementa MediaStore com imagens/vídeos comuns e especiais em volumes acessíveis, incluindo pastas ocultas e .nomedia; limite 50 mil mídias, 16 mil diretórios, profundidade 32, exclui diretórios privados/cache/lixeira. Não garante acesso a áreas restritas Android. Primeira página 48, miniaturas comuns 192px. Cache existente preservado.
- PSD/PSB 8-bit RAW/RLE: amostragem durante leitura, até 300 MP de origem, até 6 MP na prévia, não aloca bitmap integral. ZIP/ZIP prediction e outros modos não suportados.
- Conversão individual grava cópia em Documents/Pandora/Cópia de Conversão, nome único, temporário e commit sem sobrescrever.
- Lixeira: miniaturas, visualização nativa de mídia na raiz por ID, abrir outros arquivos externamente, ações de restauração/exclusão na barra, modo somente leitura no visualizador. Pastas inteiras restauráveis, sem navegação interna nesta etapa. Seleção em lista sobre o ícone.

### Lote 06 — GIF
- Decodificador GIF nativo adicional android-gif-drawable: velocidades, navegação por quadro, barra de quadros com contador de tempo, exportação de quadro PNG e todos os quadros ZIP para Cópia de Conversão. Limites 4 MP por quadro para controles avançados, 500 quadros/120 MP cumulativos para exportar todos. WebP animado e GIF acima do limite mantêm reprodução básica pelo ImageDecoder. APNG não recebe controles avançados. Dependência nova exige validação de build e aparelho.

## Lote 07 — v0.15.1
- Visualizador nativo de documentos, leitura apenas, com tema claro/escuro, propriedades, compartilhamento e abrir com. Texto/código UTF-8/UTF-16 por blocos de 32 KiB, fonte monoespaçada, busca na página, cópia e tamanho da fonte; não executa HTML, macros ou scripts. Hexadecimal por 4 KiB, endereço, bytes e ASCII. PDF via PdfRenderer, página única em resolução limitada, navegação e zoom; sem busca de texto, PDF protegido ou anotação. CBZ via ZipFile, ordem natural, somente imagens reconhecidas, sem extrair para disco, limites de tamanho e páginas; CBR/EPUB pendentes. Áudio via Media3, fila da pasta até 500 itens, seek, velocidade, repetição, metadados de título/artista, pausa ao sair. Codecs dependem do sistema. Não há serviço de áudio em segundo plano. Lixeira usa leitura por ID. Testes unitários de classificação, UTF-8, hex e nomes CBZ; validação física pendente.

- Revisão: PDF/CBZ reutilizam MediaZoomView (pinça, duplo toque, pan, swipe sem zoom); texto/código com numeração opcional por bloco e destaque simples de palavras-chave. Menu Abrir como oferece leitor hexadecimal inclusive para extensão desconhecida. Não é editor de código nem realce sintático completo.
