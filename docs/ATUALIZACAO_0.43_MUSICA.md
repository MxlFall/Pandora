# Pandora 0.43 — etapa 2: Música

Referência funcional: Music Player & MP3 Player 4.6.0 fornecido no projeto (inventário de layouts do APK: player completo e compacto, filas, playlists, categorias, equalizador, edição de tags e temporizador). O código, recursos visuais e aparência do aplicativo de referência não foram copiados.

## Implementação
- Histórico local registrado após três segundos de reprodução efetiva por faixa; posição de seek, pausas e reabertura do mesmo player não são novas reproduções. Histórico limitado a 5.000 identidades de arquivo (SHA-256 do caminho canônico); se o arquivo for movido/renomeado a identidade pode mudar. Limpar histórico não apaga músicas.
- Recentes, Mais ouvidas, Adicionadas (data real do MediaStore quando disponível), Modificadas (data real do arquivo); artista do álbum quando suportado pelo provedor Android. Álbum com miniatura disponível.
- Playlists: seleção pesquisável/paginada, criação, renomeação, remoção, ordem manual via opções da faixa, preservação de referências indisponíveis, exportação JSON em Documents/Pandora/Playlists, importação validada sem substituir playlists existentes. Backup guarda referências, não áudio; os nomes das raízes e caminhos precisam corresponder ao dispositivo para reproduzir.
- Miniplayer: título, artista, anterior/próxima, play/pause, encerramento, posição/duração e seek quando suportado; indicação de pausa programada. Atualização independente da notificação.
- Temporizador de sono no player nativo: 15/30/45/60/90/120 minutos, cancelamento e continuidade da mesma instância durante handoff para o serviço.
- Equalizador Android: opção de zerar sliders antes de aplicar; continua usando bandas e níveis reais, sem efeitos simulados.
- Preservadas edição de tags MP3 em cópias, capas, letras, fila, velocidade, preferências, notificações e temas. Não há nova promessa de edição de metadados para outros codecs.

## Validação
- Testes JS: listas automáticas, datas reais, ordenação, validação do backup e merge sem sobrescrever, além das regressões anteriores.
- Teste instrumentado: ExoPlayer com duas faixas WAV silenciosas geradas como fixtures, história ao reproduzir, não contar pausa/seek e reanexação, troca de faixa, disparo/cancelamento do timer. Workflow API 29 e 35 inclui os testes completos da Biblioteca.
- Versão e assinatura do APK de distribuição não alteradas. A execução em aparelhos físicos, controles Bluetooth e equalizador dependente do dispositivo devem ser avaliados em teste manual.

### Resultado verificado
- Commit de implementação: `5364efd14aa3a3db130bbd8f4264d5a21900d8c5`.
- Reconstruction Checks: aprovado — https://github.com/MxlFall/Pandora/actions/runs/52352487098
- Biblioteca e Música (Android 10/API 29 e Android 15/API 35): ambos aprovados; logs `OK (4 tests)` por API, incluindo `PandoraMusicRuntimeTest.playbackHistoryAndSleepTimerUseRealPlayer` — https://github.com/MxlFall/Pandora/actions/runs/52352487216
- A etapa não gerou APK de distribuição. Testes físicos e revisão visual interativa permanecem pendentes.
