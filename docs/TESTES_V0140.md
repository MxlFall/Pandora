# Pandora 0.14.0 — visualizadores compartilhados

- Galeria e Arquivos usam a mesma visualização de imagem e vídeo, com ações de arquivo delegadas ao gerenciador e ao backend Android existente.
- Apagar usa confirmação e Lixeira; renomear vídeo, copiar, cortar e localizar usam a pasta de origem. Nenhum arquivo é alterado por rotação, fundo ou zoom.
- Imagens: fundo persistente, cinza 25/50/75%, quadriculado, branco/preto/tema; zoom de pixels e aprofundado independentes. Originais são usados quando o decodificador suporta; miniatura temporária pode aparecer durante carregamento.
- Vídeos: próximo automático e ciclo mutuamente exclusivos; início automático independente; posição persistente habilitada por padrão. Rotação de quadro 90/-90/180 e orientação por sensor independentes. Zoom de 5× ou 32×.
- PiP depende do dispositivo. Captura PNG da resolução do quadro, sem controles, zoom ou rotação de visualização, em Documents/Pandora/Capturas de vídeo. Web: download, sem acesso direto a essa pasta.
- Limites de captura: frame decodificável, canvas acessível, memória e permissão de escrita. Sem alegar suporte a todos os codecs.
- Menu Futuramente apenas informativo, sem simular funções. Velocidade, proporção e som continuam funcionais em Melhorias.

## Checklist em aparelho
1. Instalar atualização por cima, verificar versão, preferências e dados preservados.
2. Abrir mesma mídia pela Galeria e Arquivos; conferir menus, filtro/ordem da fila, arquivos ocultos.
3. PNG transparente com elementos pretos/brancos; testar todos os fundos, persistência e zoom combinados; reset por duplo toque e rotação.
4. Alternar reprodução automática/avançar/ciclo, confirmar exclusão mútua, retomar posição, último item da fila, vídeo pausado e erro de decodificação.
5. Rotação manual, sensor mesmo com bloqueio do sistema, fechar e verificar orientação anterior; PiP em retrato/paisagem; pinça e pan.
6. Capturar PNG com vídeo pausado e em reprodução; verificar resolução, pasta, galeria e ausência de sobreposição. Testar armazenamento sem permissão, arquivo 4K e dispositivo de pouca memória.
7. Renomear, compartilhar, abrir com, localizar, copiar/cortar e apagar com confirmação, cancelar exclusão e restaurar da Lixeira. Testar arquivo importado sem acesso nativo (não simular gravação).
8. Validar layouts estreitos e paisagem, voltar pelo Android, tocar fora do menu, ausência de seleção de texto.
