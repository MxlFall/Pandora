# v0.13.1 — correção visual do player
- Cabeçalho e rodapé compactos, ícones SVG Pandora, menu 156 px e submenus largos 210 px, sem painel central de transporte e sem escurecer a tela. O vídeo ocupa exclusivamente a região entre as barras; quando ocultas usa toda a área.
- Fundo preto e elemento de vídeo invisível até o primeiro quadro; abertura com preload auto e tentativa de play imediata; evita descarregar e carregar duas vezes na troca; WebView permite reprodução local automática.
- Busca temporal aplicada no final do arraste e respostas de mídia com Content-Length, Accept-Ranges, intervalos abertos/sufixos e status 416.
- Manter seleção de mídias e assinatura da v0.13.0. Validar instalação por cima, MP4/H.264, WebM, vídeo vertical/horizontal e arquivos grandes, tocar tela para ocultar/exibir, abrir/fechar menu, velocidade, busca, fila e fallback externo. Não afirmar melhora de velocidade sem medição em aparelho.
