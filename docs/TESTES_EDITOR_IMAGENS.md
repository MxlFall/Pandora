# Pandora — Editor de imagens

Implementação local/offline independente, com identidade visual do Pandora. A referência funcional é a Galeria Pro 6.28.1; não inclui os recursos gráficos, filtros, SDK ou interface proprietária daquela aplicação.

## Fluxos e ferramentas
- Galeria, visualizador (lápis e menu), seleção de imagem e abertura como editor.
- Recorte livre/proporcional (arraste dos quatro cantos), rotação, espelhamento, endireitamento.
- 14 ajustes de luz/cor, 12 filtros incluindo original e intensidade, foco total/radial/linear/espelhado.
- Textos (fonte, cor, alinhamento, fundo), símbolos, imagens importadas; posição, tamanho, rotação, visibilidade, opacidade e ordem de elementos.
- Desenho com cor, dureza, espessura e opacidade; texturas procedurais, modos de mesclagem e molduras.
- Comparação com original, desfazer/refazer, dimensões personalizadas, saída PNG/JPEG/WebP.
- Exportação na resolução escolhida; nome, qualidade e destino. Gravação nativa em trechos, sem sobrescrever arquivos, com limpeza de temporário e verificação da imagem. JPEG preenche transparência com branco.

## Validação
- `node scripts/test-image-editor-core.cjs`: modelo, histórico, transformações, limite de tamanho, ajustes e transparência.
- `node scripts/test-image-editor-browser.cjs`: Chromium real, entrada pelo visualizador, ferramentas, renderização e arquivo PNG codificado (destino Android simulado).
- `gradle :app:testDebugUnitTest`: teste JVM de gravação em trechos, colisão, entrada inválida, limites e limpeza, além da suíte de compactação anterior.
- Workflow de correções executa essas verificações sem montar ou publicar APK.
- Teste manual Android ainda necessário: abrir fotos da memória interna e cartão SD, arrastar recorte/elementos, usar teclado e seletor de imagem, salvar os três formatos, verificar dimensão, transparência e galeria, cancelar e testar destino sem permissão/arquivo existente.

## Limites explícitos
- 16 MP, 8192 px por lado, 64 MiB de cópia, até 80 elementos e até 8 imagens importadas na sessão. Imagens adicionais são redimensionadas a até 768 px por lado para reduzir memória.
- Animações GIF/APNG geram quadro estático; PSD/PSB, SVG e prévias RPG Maker não entram no editor raster.
- Exportação canvas não preserva metadados EXIF; o original não é modificado. Não há cópia de presets ou adesivos proprietários.
- Compatibilidade visual e desempenho precisam ser confirmados no WebView dos aparelhos reais. Nenhuma versão ou assinatura alterada; nenhum APK gerado.
