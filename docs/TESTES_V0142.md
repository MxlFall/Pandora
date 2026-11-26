# Pandora 0.14.2 — controles e navegação

- PlayerView/Media3 mantém decodificação nativa; controles próprios com seekTo limitado à duração, indicador visual e seekbar. O mesmo player atende Galeria e Explorador. Gestos de troca só começam na mídia e nunca sobre controles. Duplo toque lateral busca ±10s, central play/pause.
- Layout sobreposto em tons #302a25/#e4d0b0/#b59a76; viewport não muda ao ocultar. Tela inteira imersiva com barras do Android ocultas, controles voltam por toque simples, modo normal se Back.
- Swipe entre imagens e vídeos, preserva estado de controles na transição, fade curto de imagens, fila/lixeira existentes. Sem alegação de swipe contínuo ou pré-carregamento.
- Referências de conhecimento: VLC, Aves Libre, Fossify e Android Media3. Busca web indisponível; não houve pesquisa atualizada.
- Verificar build assinado, seek em MP4 local aberto pela Galeria/Explorador, seekbar, sequência rápida, vídeo curto, vídeo sem seek, duplo toque, controle sem mudança de geometria, Android 10/15, rotação/PiP, exclusão e restauração. Testes físicos não executados.
