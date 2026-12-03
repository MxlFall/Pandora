# Pandora — ciclo pós-v0.27

Base aprovada: v0.27, versionCode 67, commit 704cee8000d4ae481d46042b8b1acbfeec0457a3, branch feat/native-media-v014. Build assinado: https://github.com/MxlFall/Pandora/actions/runs/47063724161.

173 propostas aprovadas nas cinco análises, não 173 funções inéditas. EX = EX File Manager (19); SG = Simple Gallery (39); CB = Comic Book Reader (31); IT = iTag (35); RP = Reprodutor de música (49). Consolidar funções existentes; preservar assinatura, compatibilidade Android 10+, identidade visual e funcionamento offline quando possível. Não importar publicidade, nem propostas não aprovadas. Faixas de versões são metas preliminares, ajustáveis segundo testes e dependências; não garantem quantidade fixa de releases. Testes automatizados em cada release e testes de dispositivo a cada cinco atualizações; corrigir regressões antes de avançar. Nenhum checkbox marcado apenas por existir código parcial.

## Primeira atualização v0.28

Escopo inicial: cache de diretórios, invalidação localizada em criação e renomeação. Não substituir a arquitetura de acesso nem alterar SAF/assinatura nesta atualização. Testar criação e renomeação em armazenamento interno e SD, navegação entre abas, erros e respostas assíncronas antigas; operações de transferência/exclusão continuam invalidando cache globalmente. A aprovação depende do build assinado e dos testes disponíveis. v0.29–v0.32: acesso unificado e índice, cache incremental, abas/área de transferência e pesquisa/renomeação; revisar implementações existentes antes de ampliar.

## Fase 01 — Gerenciador e infraestrutura (v0.28–v0.32)

- [ ] Camada unificada de acesso ao armazenamento [EX]
- [ ] Otimização de indexação e cache [EX]
- [ ] Gerenciamento de múltiplas janelas [EX]
- [ ] Área de transferência centralizada [EX]
- [ ] Pesquisa avançada [EX]
- [ ] Renomeação avançada em lote [EX]
- [ ] Índice compartilhado de mídias [SG]
- [ ] Cache unificado de miniaturas [SG]
- [ ] Atualização incremental de arquivos [SG]
- [ ] Limite configurável de cache [SG]
- [ ] Carregamento progressivo das grades [SG]
- [ ] Redução do consumo de RAM [SG]
- [ ] Pastas ignoradas por módulo [SG]

## Fase 02 — Armazenamento, compactados, aplicativos e lixeira (v0.33–v0.37)

- [ ] Analisador de armazenamento [EX]
- [ ] Localizador de arquivos grandes [EX]
- [ ] Localizador de arquivos duplicados [EX]
- [ ] Localizador de pastas vazias [EX]
- [ ] Ampliação dos formatos compactados [EX]
- [ ] Instalador XAPK [EX]
- [ ] Informações detalhadas de aplicativos [EX]
- [ ] Backup de aplicativos [EX]
- [ ] Limpeza automática opcional da lixeira [SG]

## Fase 03 — Galeria e visualizador de imagens (v0.38–v0.42)

- [ ] Fixar pastas no topo [SG]
- [ ] Capas personalizadas [SG]
- [ ] Agrupamento por datas e formatos [SG]
- [ ] Agrupamento de subpastas [SG]
- [ ] Espaçamento de miniaturas [SG]
- [ ] Colunas independentes por orientação [SG]
- [ ] GIFs animados opcionais nas miniaturas [SG]
- [ ] Unificação dos visualizadores [SG]
- [ ] Pré-carregamento das imagens vizinhas [SG]
- [ ] Renderização de imagens por regiões [SG]
- [ ] Correção do atraso nas transições [SG]
- [ ] Zoom 1:1 [SG]
- [ ] Zoom aprofundado otimizado [SG]
- [ ] Zoom com um dedo [SG]
- [ ] Rotação por gestos [SG]
- [ ] Controle de brilho por gestos [SG]
- [ ] Fechar deslizando para baixo [SG]
- [ ] Detalhes personalizáveis [SG]
- [ ] Ampliação da leitura/exibição de metadados EXIF [SG]
- [ ] Remoção opcional de metadados EXIF [SG]
- [ ] Apresentação de slides com GIFs e vídeos [SG]
- [ ] Imagens panorâmicas 360° [SG]

## Fase 04 — Visualizador de vídeos e edição de imagens (v0.43–v0.47)

- [ ] Otimização dos gestos [SG]
- [ ] Memorizar posição de reprodução [SG]
- [ ] Preservar reprodução ao rotacionar [SG]
- [ ] Otimização do zoom de vídeos [SG]
- [ ] Otimização da reprodução em ciclo [SG]
- [ ] Controle de proporção [SG]
- [ ] Vídeos panorâmicos 360° [SG]
- [ ] Editor básico de imagens [SG]
- [ ] Redimensionamento em lote [SG]
- [ ] Legendas externas em vídeos [EX]

## Fase 05 — Biblioteca e leitores (v0.48–v0.52)

- [ ] Marcadores e progresso de leitura [EX]
- [ ] Consolidar leitor interno de CBR e CBZ [CB]
- [ ] Adicionar suporte a CB7 e CBT [CB]
- [ ] Compartilhar mecanismo de extração com Compactados [CB]
- [ ] Modo de economia de RAM (RGB_565) [CB]
- [ ] Cache temporário inteligente de páginas [CB]
- [ ] Ordenação numérica natural de páginas [CB]
- [ ] Coleções virtuais personalizadas [CB]
- [ ] Progresso individual e por coleção [CB]
- [ ] Filtros por estado de leitura [CB]
- [ ] Histórico de leitura [CB]
- [ ] Capas personalizadas por livro e coleção [CB]
- [ ] Leitura de metadados ComicInfo.xml [CB]
- [ ] Edição manual de informações editoriais [CB]
- [ ] Abrir último livro automaticamente [CB]
- [ ] Estatísticas de leitura [CB]
- [ ] Modo de leitura ocidental e oriental [CB]
- [ ] Modo de página única e dupla [CB]
- [ ] Preferências individuais por livro [CB]
- [ ] Ajuste à largura e altura [CB]
- [ ] Bordas e espaçamento personalizáveis [CB]
- [ ] Seleção direta de páginas [CB]
- [ ] Barra de progresso interativa [CB]
- [ ] Expansão dos marcadores com nomes personalizados [CB]

## Fase 06 — Conversor e ferramentas de quadrinhos (v0.53–v0.57)

- [ ] Extração seletiva de páginas [CB]
- [ ] Exportação PNG e JPEG com qualidade configurável [CB]
- [ ] Extração no formato original [CB]
- [ ] Conversão de quadrinhos em PDF [CB]
- [ ] Conversão de PDF em CBZ [CB]
- [ ] Conversão entre formatos de quadrinhos [CB]
- [ ] Criação de quadrinhos a partir de imagens [CB]
- [ ] Reorganização de páginas [CB]

## Fase 07 — Música: infraestrutura, player e filas (v0.58–v0.62)

- [ ] Serviço central de reprodução musical [RP]
- [ ] Sincronização entre player, notificações e minirreprodutor [RP]
- [ ] Otimização da reprodução em segundo plano [RP]
- [ ] Gerenciamento de interrupções de áudio [RP]
- [ ] Ampliação de formatos de áudio [RP]
- [ ] Otimização do consumo de bateria e RAM [RP]
- [ ] Reformulação do player musical [RP]
- [ ] Minirreprodutor compartilhado entre módulos [RP]
- [ ] Notificação musical reformulada [RP]
- [ ] Controles na tela de bloqueio [RP]
- [ ] Controles por fones de ouvido e Bluetooth [RP]
- [ ] Configuração para manter a tela ligada [RP]
- [ ] Gerenciador completo da fila de reprodução [RP]
- [ ] Reproduzir a seguir e adicionar ao final da fila [RP]
- [ ] Reorganização manual da fila [RP]
- [ ] Salvar fila como playlist [RP]
- [ ] Restaurar última música e posição [RP]
- [ ] Restaurar última fila de reprodução [RP]
- [ ] Pausar ao desconectar fones [RP]
- [ ] Reprodução aleatória sem repetições prematuras [RP]
- [ ] Histórico de reprodução musical [RP]

## Fase 08 — Música: metadados, capas, letras e organização (v0.63–v0.67)

- [ ] Ampliar leitura de metadados musicais [IT]
- [ ] Editor individual de metadados [IT]
- [ ] Editor de metadados em lote [IT]
- [ ] Campos avançados de informações musicais [IT]
- [ ] Correção de caracteres corrompidos [IT]
- [ ] Conversão de codificações antigas para Unicode [IT]
- [ ] Adicionar, substituir e remover capas incorporadas [IT]
- [ ] Aplicar capas em lote [IT]
- [ ] Extrair capas como imagens [IT]
- [ ] Localizar músicas e álbuns sem capas [IT]
- [ ] Preencher capas ausentes em lote [IT]
- [ ] Suporte a capas externas e virtuais [IT]
- [ ] Renomeação baseada em metadados [IT]
- [ ] Preenchimento de metadados pelo nome do arquivo [IT]
- [ ] Numeração automática de faixas [IT]
- [ ] Ordenação manual antes da numeração [IT]
- [ ] Categorias avançadas de músicas [IT]
- [ ] Filtros de músicas com informações incompletas [IT]
- [ ] Personalização das categorias exibidas [IT]
- [ ] Leitura e edição de letras incorporadas [IT]
- [ ] Importação e exportação de arquivos LRC [IT]
- [ ] Exibição de letras convencionais no player [IT]
- [ ] Exibição de letras sincronizadas no player [IT]
- [ ] Editor de sincronização de letras [IT]
- [ ] Backup antes de modificar arquivos [IT]
- [ ] Histórico de alterações de metadados [IT]
- [ ] Desfazer alterações individuais e em lote [IT]
- [ ] Validação de integridade após edição [IT]
- [ ] Pré-visualização das alterações em lote [IT]
- [ ] Mecanismo central de edição de metadados [IT]
- [ ] Ampliação dos formatos de metadados de áudio [IT]
- [ ] Atualização automática do índice após edição [IT]
- [ ] Cache compartilhado de capas musicais [IT]
- [ ] Edição sem recodificação do áudio [IT]
- [ ] Integração das edições em lote com tarefas em segundo plano [IT]
- [ ] Filtros de áudio por duração e tamanho [RP]
- [ ] Seleção manual de pastas para detecção musical [RP]
- [ ] Identificação de áudios de alta qualidade [RP]
- [ ] Informações técnicas avançadas dos arquivos de áudio [RP]
- [ ] Playlists automáticas [RP]
- [ ] Playlists inteligentes com regras personalizadas [RP]
- [ ] Importação e exportação M3U e M3U8 [RP]
- [ ] Backup e restauração de playlists [RP]

## Fase 09 — Música: áudio avançado e personalização (v0.68–v0.72)

- [ ] Equalizador de 5 bandas [RP]
- [ ] Equalizador de 10 bandas [RP]
- [ ] Configurações predefinidas de equalização [RP]
- [ ] Salvar configurações personalizadas de equalização [RP]
- [ ] Reforço de graves e agudos [RP]
- [ ] Virtualização sonora e efeito surround [RP]
- [ ] Efeitos de reverberação [RP]
- [ ] Normalização de volume [RP]
- [ ] Gapless Playback (reprodução sem intervalos) [RP]
- [ ] Controle de velocidade de reprodução [RP]
- [ ] Repetição de trechos A–B [RP]
- [ ] Reprodução simultânea opcional com outros aplicativos [RP]
- [ ] Temporizador de desligamento [RP]
- [ ] Aguardar término da música no temporizador [RP]
- [ ] Redução gradual de volume no temporizador [RP]
- [ ] Layouts alternativos do player musical [RP]
- [ ] Fundo baseado na capa do álbum [RP]
- [ ] Personalização do fundo e dos controles [RP]
- [ ] Intensidade configurável de desfoque [RP]
- [ ] Widgets musicais para a tela inicial [RP]

## Fase 10 — Downloads e conexões externas (v0.73–v0.77)

- [ ] Gerenciador de downloads [EX]
- [ ] Transmissão de mídia para TV [EX]
- [ ] Transferência entre dispositivos [EX]

## Critérios transversais

- Compartilhar índice, cache, metadados, armazenamento, tarefas, renderização e extração; não duplicar módulos.
- Preservar originais em edições/conversões; backups e restauração seguros; remoção EXIF apenas explicitamente. RGB_565 opcional. Capas locais prioritárias.
- Não adicionar pesquisa online de letras/capas, prazo/limite configurável de backup, crossfade, painel de estatísticas musicais, navegação por botões de volume em quadrinhos ou outros recursos não autorizados. Não confundir histórico musical com estatísticas.
- Conexões externas nas últimas fases. Não publicar APK debug como release. Usar a mesma assinatura e verificar instalação por cima da versão aprovada.
