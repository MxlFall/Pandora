# Pandora v0.13.0 — player de vídeo e seleção de mídia

APK assinado pelo fluxo existente Pandora Signed Release, mesmo applicationId e configuração de assinatura; versionCode 14. Não alterar segredos.

## Seleção
- Toque longo 440 ms no Explorador e nos cartões de mídia da Galeria; limiar 14 px, cancelamento em scroll e multitouch, bloqueio do clique residual até o próximo gesto.
- Galeria usa chave de caminho completo, indicadores no canto, contagem, toque para alternar seleção e marcar todos. Mídias com nomes iguais em pastas diferentes não são confundidas.
- Propriedades agregadas, reprodução de vídeos selecionados pelo menu, apresentação e localizar na pasta. Operações de escrita continuam no Explorador; localizar seleciona os mesmos arquivos quando estão na mesma pasta. Evita usar erroneamente o caminho raiz da Galeria.
- Validar em Android 10+: toque longo em miniatura, nome, ícone de play; manter pressionado por mais de um segundo e soltar sem abrir; tocar outra mídia, marcar todos, cancelar, rolar sem seleção, selecionar mídia de nomes iguais em pastas diferentes, selecionar resultado de pesquisa, abrir imagem/vídeo por toque simples. Confirmar ações no Explorador.
- Player ampliado conforme docs/PLAYER_VIDEO_REVISAO.md. Vídeos de referência ainda não recebidos; recursos avançados e codecs dependem de implementação posterior.
- Sintaxe JS e unicidade de IDs verificadas; testes do APK executados pelo CI e validação manual pendente.
