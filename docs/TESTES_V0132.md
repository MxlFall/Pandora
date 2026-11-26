# v0.13.2 — controles sobrepostos e estabilidade

- Vídeo mantém exatamente a mesma área CSS com controles visíveis/ocultos; botões sobrepostos e fundos individuais translúcidos. Menu compacto fecha ao tocar fora; sem Fechar. Rotação nativa e PiP por botões próprios. PiP depende do suporte do Android, não é simulação.
- Pinça 1×–5×, pan no zoom, duplo toque com zoom volta a 1×. Duplo toque lateral sem zoom mantém avanço/retrocesso; central alterna play/pause.
- Estado explícito de finalização e replay, repetição e fila; alteração de velocidade protegida, tentativa de recuperação em 1× se detectar estagnação, botão de nova tentativa. Não simular sucesso de decodificação.
- Manifest lida com mudanças de orientação/dimensões sem recriar a Activity. A rotação manual é desfeita ao fechar o player. PiP mantém a mesma Activity e oculta controles durante a janela pequena.
- Testes manuais: tocar para exibir/ocultar e verificar enquadramento idêntico; tocar fora do menu; pinça e pan; duplo toque reset; rotação automática em pasta/galeria/imagem/vídeo; rotação manual e voltar; PiP iniciar/expandir; assistir arquivo completo e repetir com fila de 1 ou mais, alternar 0,25–2× inclusive pausado, testar arquivos grandes. Verificar versão 0.13.2 e instalação por cima.
- WebView permanece o decodificador. A causa exata da falha perto do final e do travamento de velocidade precisa ser reproduzida em aparelho; o tratamento de erros não é garantia de correção universal.
