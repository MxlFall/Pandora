# Pandora v0.14.0 — candidato nativo
- Branch separada da versão anterior. Assinatura preservada; workflow de release também dispara nesta branch.
- Abertura de arquivos reais da Galeria e Explorador via Activity nativa, com fila mista em ordem visível, swipe, lista, propriedades, compartilhamento, lixeira recuperável e retorno à origem. O importador web e apresentação de slides ainda usam a prévia antiga.
- Media3 1.5.1 para vídeo local, controles, busca, velocidade, repetição, PiP. Contêineres suportados pelo Media3 e codecs do Android; não suporte universal.
- Android ImageDecoder para imagens estáticas/animadas conforme versão; zoom limitado a 6×. SVG/SVGZ sanitizado com AndroidSVG; PSD/PSB composto 8 bits RGB/cinza RAW/RLE; RPGMVP/PNG_ com chave legítima quando necessário, apenas durante sessão. Prévia de resolução limitada por memória, sem edição de camadas.
- Validar compilação e assinatura no Actions. Testar pasta e galeria com JPEG, PNG, GIF, WebP, MP4, MKV, SVG, PSD e RPGMVP; navegação, exclusão e restauração, fim/replay, troca de velocidade, orientação, PiP, arquivos danificados e sem codec. Nenhuma afirmação de estabilidade antes de testes de dispositivo.
