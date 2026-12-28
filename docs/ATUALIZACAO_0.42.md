# Pandora 0.42 (build 88) — integração e validação

Base: correcoes/pandora-0.41 (0.41/build 87; e92c1045ac74dd2a01bdf803f4a408b93afc0f2c).
A assinatura/release permanece manual nesta branch até validação. Nenhum APK anterior deve ser sobrescrito.

## Alterações
- Editor: controles de ferramenta em faixa horizontal inferior, área de imagem predominante, painel contextual, proporções e corte, rotação fina no processamento de pixels, confirmação/cancelamento por ferramenta, prévia comparativa e exportação PNG/JPEG.
- Camadas PSD/IPV: tela com composição à esquerda, painel lateral de miniaturas e visibilidade, seleção independente, isolamento, restauração e exportação. Mantém as limitações dos decodificadores originais para recursos não reconhecidos.
- Galeria: cache inicial persistente de até 260 registros (sem limite artificial na busca completa), prévia inicial quando disponível, primeira publicação sem cache e publicação final; conserva os cartões DOM quando possível e mantém a política de publicação dos demais catálogos. Não usa arquivos originais como cache de miniaturas. A reconstrução do índice não deve substituir a galeria inteira a cada página.
- RPA 2.0/3.0 (índice pickle restrito, sem executar código), ISO9660/Joliet, Rock Ridge pelo libarchive existente. Navegação, prévia e extração; somente leitura do contêiner. ISO UDF e imagens multidisco/multiextensão não são garantidas.
- PRX/ELF/BIN/RPYC: inspeção binária, sem executar ou decriptar. SFO: metadados. RPY/KS: texto. PMF/AT3: preparação local por FFmpegKit; fallback de inspeção se o arquivo/codec for incompatível. Limite de 256 MiB e 3 minutos de processamento. Nenhuma garantia de reprodução de todo arquivo PSP.
- Bibliotecas: usa o artefato Maven dev.ffmpegkit-maintained:ffmpeg-kit-min:8.1.7 (variante min não-GPL, conferir licença e fontes de terceiros antes da publicação da distribuição). https://central.sonatype.com/artifact/dev.ffmpegkit-maintained/ffmpeg-kit-min/8.1.7

## Validação
- node app/src/test/js/visual-regression.cjs
- python3 tools/test-pandora-containers.py
- CI: Pandora Reconstruction Checks, Pandora Image Editor Runtime e Android Debug APK.
- Antes de assinar: confirmar compilação, instrumentação de editor, abertura de arquivos reais RPA/ISO, vídeo PMF e áudio AT3, e regressão visual no Android com PSD/IPV de várias camadas e galeria extensa. Os testes sintéticos não substituem esses testes no aparelho.

## Validação suplementar e distribuição
- Fixtures próprios (sem arquivos de jogos): RPA2/3, ISO9660, Joliet, Rock Ridge, SFO, PRX, BIN, ATRAC3 de silêncio e vídeo H.264 sintético encapsulado em PSMF.
- `tools/generate-pandora-runtime-fixtures.py` prepara essas fixtures; o teste Android `PandoraFormatsRuntimeTest` usa o explorador real e o leitor multimídia, verificando também a integridade dos originais e a limpeza do cache.
- A atualização assinada deve instalar a 0.42/build 88 sobre o build 87 da 0.41 nas APIs 29 e 35. O APK de origem é o artefato oficial da execução 52163160395, conferido por SHA-256.
- Os avisos e textos de licença do FFmpegKit Min (LGPL-3.0) estão incluídos em `app/src/main/assets/licenses/`, com as referências à versão fixa e ao código-fonte. O teste de mídia utiliza amostras produzidas localmente; não promete reprodução universal de arquivos de jogos reais.
