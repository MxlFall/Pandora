# Player de vídeo — revisão em andamento

Base: v0.12.0. Os dois vídeos de referência mencionados ainda não estão anexados; este PR não afirma reproduzir todas as suas funções. A interface continua compartilhada entre o snapshot Hatchable e o APK Android pelo Gradle.

## Mudanças
- Controles próprios, sobreposição em tela inteira, toque para ocultar/exibir, duplo toque lateral ±10 s e central play/pause; arrasto horizontal ±10 s.
- Linha do tempo, tempos, anterior/próximo, fila clicável, ordem aleatória, repetição, avanço automático, velocidade de 0,25× a 2×, ajuste/preenchimento/esticar, mudo e bloqueio de controles.
- Retomada por arquivo e preferências locais, limitadas a 200 posições; salvamento em pausa, saída e periodicamente.
- Propriedades reais de duração/resolução; seleção múltipla de vídeos e abertura no visualizador comum; fila da Galeria Android baseada no índice local.
- Sem upload, transcodificação ou promessa de codec não suportado. Falhas oferecem abertura externa quando disponível.

## Verificação necessária
- Rodar node --check e testes do Android; testar vídeo MP4 e WebM reais no Android 10+, seek no meio de arquivo grande, saída/retorno, fila com 3 vídeos, ordem aleatória, repetição, bloquear/desbloquear, fallback de codec, arquivos ocultos e persistência após reinício. Verificar acessibilidade e orientação paisagem.
- Ainda não implementados: codecs via Media3/LibVLC, legendas e faixas de áudio, volume/brilho do sistema por gesto, PiP, orientação forçada, temporizador, zoom e pan, miniaturas da linha do tempo. Depende também da análise das referências.
- Este PR não altera a versão publicada nem a instância Hatchable ao vivo.
