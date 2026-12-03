# Pandora — ciclo pós-v0.27

Base aprovada: v0.27, versionCode 67, commit 704cee8000d4ae481d46042b8b1acbfeec0457a3, branch feat/native-media-v014. Build assinado: https://github.com/MxlFall/Pandora/actions/runs/47063724161.

173 propostas aprovadas nas cinco análises, não 173 funções inéditas. EX = EX File Manager (19); SG = Simple Gallery (39); CB = Comic Book Reader (31); IT = iTag (35); RP = Reprodutor de música (49). Consolidar funções existentes; preservar assinatura, compatibilidade Android 10+, identidade visual e funcionamento offline quando possível. Não importar publicidade, nem propostas não aprovadas. Cronograma compacto: 30 atualizações previstas de v0.28 a v0.57, contra 50 anteriormente. Agrupar no mínimo três objetivos aprovados e relacionados por release a partir da v0.29, sempre que tecnicamente seguro; a v0.28 já enviada é exceção. As propostas são unidades de rastreabilidade, não necessariamente tarefas isoladas. Faixas ajustáveis conforme dependências, segurança e testes; não sacrificar integridade para cumprir quantidade. Testes automatizados em cada release e testes de dispositivo a cada cinco atualizações; corrigir regressões antes de avançar. Nenhum checkbox marcado apenas por existir código parcial.

## Primeira atualização v0.28

Escopo inicial: cache de diretórios, invalidação localizada em criação e renomeação. Não substituir a arquitetura de acesso nem alterar SAF/assinatura nesta atualização. Testar criação e renomeação em armazenamento interno e SD, navegação entre abas, erros e respostas assíncronas antigas; operações de transferência/exclusão continuam invalidando cache globalmente. A aprovação depende do build assinado e dos testes disponíveis. v0.29–v0.31: acesso unificado e índice, cache incremental, abas/área de transferência e pesquisa/renomeação; revisar implementações existentes antes de ampliar.

## Fase 01 — Gerenciador e infraestrutura (v0.28–v0.31)

### v0.28 — Cache de diretórios: primeira entrega

- [ ] Otimização de indexação e cache [EX]

Entrega inicial parcial, já enviada; concluir objetivos transversais de cache nas versões seguintes. Não considerar a proposta integralmente concluída.

### v0.29 — Armazenamento e indexação

- [ ] Camada unificada de acesso ao armazenamento [EX]
- [ ] Índice compartilhado de mídias [SG]
- [ ] Atualização incremental de arquivos [SG]
- [ ] Pastas ignoradas por módulo [SG]

### v0.30 — Miniaturas, memória e grades

- [ ] Cache unificado de miniaturas [SG]
- [ ] Limite configurável de cache [SG]
- [ ] Carregamento progressivo das grades [SG]
- [ ] Redução do consumo de RAM [SG]

### v0.31 — Navegação e operações avançadas

- [ ] Gerenciamento de múltiplas janelas [EX]
- [ ] Área de transferência centralizada [EX]
- [ ] Pesquisa avançada [EX]
- [ ] Renomeação avançada em lote [EX]

## Fase 02 — Armazenamento, compactados, aplicativos e lixeira (v0.32–v0.33)

### v0.32 — Análise de armazenamento e lixeira

- [ ] Analisador de armazenamento [EX]
- [ ] Localizador de arquivos grandes [EX]
- [ ] Localizador de arquivos duplicados [EX]
- [ ] Localizador de pastas vazias [EX]
- [ ] Limpeza automática opcional da lixeira [SG]

### v0.33 — Compactados e aplicativos

- [ ] Ampliação dos formatos compactados [EX]
- [ ] Instalador XAPK [EX]
- [ ] Informações detalhadas de aplicativos [EX]
- [ ] Backup de aplicativos [EX]

## Fase 03 — Galeria e visualizador de imagens (v0.34–v0.36)

### v0.34 — Organização e miniaturas da Galeria

- [ ] Fixar pastas no topo [SG]
- [ ] Capas personalizadas [SG]
- [ ] Agrupamento por datas e formatos [SG]
- [ ] Agrupamento de subpastas [SG]
- [ ] Espaçamento de miniaturas [SG]
- [ ] Colunas independentes por orientação [SG]
- [ ] GIFs animados opcionais nas miniaturas [SG]

### v0.35 — Renderização e zoom

- [ ] Unificação dos visualizadores [SG]
- [ ] Pré-carregamento das imagens vizinhas [SG]
- [ ] Renderização de imagens por regiões [SG]
- [ ] Correção do atraso nas transições [SG]
- [ ] Zoom 1:1 [SG]
- [ ] Zoom aprofundado otimizado [SG]

### v0.36 — Gestos, detalhes e apresentações

- [ ] Zoom com um dedo [SG]
- [ ] Rotação por gestos [SG]
- [ ] Controle de brilho por gestos [SG]
- [ ] Fechar deslizando para baixo [SG]
- [ ] Detalhes personalizáveis [SG]
- [ ] Ampliação da leitura/exibição de metadados EXIF [SG]
- [ ] Remoção opcional de metadados EXIF [SG]
- [ ] Apresentação de slides com GIFs e vídeos [SG]
- [ ] Imagens panorâmicas 360° [SG]

## Fase 04 — Visualizador de vídeos e edição de imagens (v0.37–v0.38)

### v0.37 — Reprodução e controles de vídeo

- [ ] Otimização dos gestos [SG]
- [ ] Memorizar posição de reprodução [SG]
- [ ] Preservar reprodução ao rotacionar [SG]
- [ ] Otimização do zoom de vídeos [SG]
- [ ] Otimização da reprodução em ciclo [SG]
- [ ] Controle de proporção [SG]
- [ ] Legendas externas em vídeos [EX]

### v0.38 — Panoramas e edição de imagens

- [ ] Vídeos panorâmicos 360° [SG]
- [ ] Editor básico de imagens [SG]
- [ ] Redimensionamento em lote [SG]

## Fase 05 — Biblioteca e leitores (v0.39–v0.41)

### v0.39 — Motor dos leitores e desempenho

- [ ] Consolidar leitor interno de CBR e CBZ [CB]
- [ ] Adicionar suporte a CB7 e CBT [CB]
- [ ] Compartilhar mecanismo de extração com Compactados [CB]
- [ ] Modo de economia de RAM (RGB_565) [CB]
- [ ] Cache temporário inteligente de páginas [CB]
- [ ] Ordenação numérica natural de páginas [CB]

### v0.40 — Organização e metadados da Biblioteca

- [ ] Coleções virtuais personalizadas [CB]
- [ ] Progresso individual e por coleção [CB]
- [ ] Filtros por estado de leitura [CB]
- [ ] Histórico de leitura [CB]
- [ ] Capas personalizadas por livro e coleção [CB]
- [ ] Leitura de metadados ComicInfo.xml [CB]
- [ ] Edição manual de informações editoriais [CB]
- [ ] Abrir último livro automaticamente [CB]
- [ ] Estatísticas de leitura [CB]

### v0.41 — Navegação e preferências de leitura

- [ ] Marcadores e progresso de leitura [EX]
- [ ] Modo de leitura ocidental e oriental [CB]
- [ ] Modo de página única e dupla [CB]
- [ ] Preferências individuais por livro [CB]
- [ ] Ajuste à largura e altura [CB]
- [ ] Bordas e espaçamento personalizáveis [CB]
- [ ] Seleção direta de páginas [CB]
- [ ] Barra de progresso interativa [CB]
- [ ] Expansão dos marcadores com nomes personalizados [CB]

## Fase 06 — Conversor e ferramentas de quadrinhos (v0.42–v0.43)

### v0.42 — Extração e exportação

- [ ] Extração seletiva de páginas [CB]
- [ ] Exportação PNG e JPEG com qualidade configurável [CB]
- [ ] Extração no formato original [CB]

### v0.43 — Conversão, criação e reorganização

- [ ] Conversão de quadrinhos em PDF [CB]
- [ ] Conversão de PDF em CBZ [CB]
- [ ] Conversão entre formatos de quadrinhos [CB]
- [ ] Criação de quadrinhos a partir de imagens [CB]
- [ ] Reorganização de páginas [CB]

## Fase 07 — Música: infraestrutura, player e filas (v0.44–v0.46)

### v0.44 — Serviço de áudio, estabilidade e formatos

- [ ] Serviço central de reprodução musical [RP]
- [ ] Sincronização entre player, notificações e minirreprodutor [RP]
- [ ] Otimização da reprodução em segundo plano [RP]
- [ ] Gerenciamento de interrupções de áudio [RP]
- [ ] Ampliação de formatos de áudio [RP]
- [ ] Otimização do consumo de bateria e RAM [RP]
- [ ] Pausar ao desconectar fones [RP]

### v0.45 — Interface e controles musicais

- [ ] Reformulação do player musical [RP]
- [ ] Minirreprodutor compartilhado entre módulos [RP]
- [ ] Notificação musical reformulada [RP]
- [ ] Controles na tela de bloqueio [RP]
- [ ] Controles por fones de ouvido e Bluetooth [RP]
- [ ] Configuração para manter a tela ligada [RP]

### v0.46 — Fila, retomada e histórico

- [ ] Gerenciador completo da fila de reprodução [RP]
- [ ] Reproduzir a seguir e adicionar ao final da fila [RP]
- [ ] Reorganização manual da fila [RP]
- [ ] Salvar fila como playlist [RP]
- [ ] Restaurar última música e posição [RP]
- [ ] Restaurar última fila de reprodução [RP]
- [ ] Reprodução aleatória sem repetições prematuras [RP]
- [ ] Histórico de reprodução musical [RP]

## Fase 08 — Música: metadados, capas, letras e organização (v0.47–v0.52)

### v0.47 — Motor de metadados e edição segura

- [ ] Ampliar leitura de metadados musicais [IT]
- [ ] Editor individual de metadados [IT]
- [ ] Campos avançados de informações musicais [IT]
- [ ] Backup antes de modificar arquivos [IT]
- [ ] Validação de integridade após edição [IT]
- [ ] Mecanismo central de edição de metadados [IT]
- [ ] Ampliação dos formatos de metadados de áudio [IT]
- [ ] Edição sem recodificação do áudio [IT]
- [ ] Atualização automática do índice após edição [IT]

### v0.48 — Edição em lote, correção e recuperação

- [ ] Editor de metadados em lote [IT]
- [ ] Correção de caracteres corrompidos [IT]
- [ ] Conversão de codificações antigas para Unicode [IT]
- [ ] Renomeação baseada em metadados [IT]
- [ ] Preenchimento de metadados pelo nome do arquivo [IT]
- [ ] Numeração automática de faixas [IT]
- [ ] Ordenação manual antes da numeração [IT]
- [ ] Histórico de alterações de metadados [IT]
- [ ] Desfazer alterações individuais e em lote [IT]
- [ ] Pré-visualização das alterações em lote [IT]
- [ ] Integração das edições em lote com tarefas em segundo plano [IT]

### v0.49 — Capas musicais

- [ ] Adicionar, substituir e remover capas incorporadas [IT]
- [ ] Aplicar capas em lote [IT]
- [ ] Extrair capas como imagens [IT]
- [ ] Localizar músicas e álbuns sem capas [IT]
- [ ] Preencher capas ausentes em lote [IT]
- [ ] Suporte a capas externas e virtuais [IT]
- [ ] Cache compartilhado de capas musicais [IT]

### v0.50 — Letras e sincronização

- [ ] Leitura e edição de letras incorporadas [IT]
- [ ] Importação e exportação de arquivos LRC [IT]
- [ ] Exibição de letras convencionais no player [IT]
- [ ] Exibição de letras sincronizadas no player [IT]
- [ ] Editor de sincronização de letras [IT]

### v0.51 — Categorias, filtros e qualidade

- [ ] Categorias avançadas de músicas [IT]
- [ ] Filtros de músicas com informações incompletas [IT]
- [ ] Personalização das categorias exibidas [IT]
- [ ] Filtros de áudio por duração e tamanho [RP]
- [ ] Seleção manual de pastas para detecção musical [RP]
- [ ] Identificação de áudios de alta qualidade [RP]
- [ ] Informações técnicas avançadas dos arquivos de áudio [RP]

### v0.52 — Playlists inteligentes e portabilidade

- [ ] Playlists automáticas [RP]
- [ ] Playlists inteligentes com regras personalizadas [RP]
- [ ] Importação e exportação M3U e M3U8 [RP]
- [ ] Backup e restauração de playlists [RP]

## Fase 09 — Música: áudio avançado e personalização (v0.53–v0.56)

### v0.53 — Equalização e perfis

- [ ] Equalizador de 5 bandas [RP]
- [ ] Equalizador de 10 bandas [RP]
- [ ] Configurações predefinidas de equalização [RP]
- [ ] Salvar configurações personalizadas de equalização [RP]

### v0.54 — Efeitos sonoros e normalização

- [ ] Reforço de graves e agudos [RP]
- [ ] Virtualização sonora e efeito surround [RP]
- [ ] Efeitos de reverberação [RP]
- [ ] Normalização de volume [RP]

### v0.55 — Reprodução avançada e temporizador

- [ ] Gapless Playback (reprodução sem intervalos) [RP]
- [ ] Controle de velocidade de reprodução [RP]
- [ ] Repetição de trechos A–B [RP]
- [ ] Reprodução simultânea opcional com outros aplicativos [RP]
- [ ] Temporizador de desligamento [RP]
- [ ] Aguardar término da música no temporizador [RP]
- [ ] Redução gradual de volume no temporizador [RP]

### v0.56 — Personalização e widgets

- [ ] Layouts alternativos do player musical [RP]
- [ ] Fundo baseado na capa do álbum [RP]
- [ ] Personalização do fundo e dos controles [RP]
- [ ] Intensidade configurável de desfoque [RP]
- [ ] Widgets musicais para a tela inicial [RP]

## Fase 10 — Downloads e conexões externas (v0.57–v0.57)

### v0.57 — Downloads, transferência e transmissão

- [ ] Gerenciador de downloads [EX]
- [ ] Transmissão de mídia para TV [EX]
- [ ] Transferência entre dispositivos [EX]

## Critérios transversais

- Compartilhar índice, cache, metadados, armazenamento, tarefas, renderização e extração; não duplicar módulos.
- Preservar originais em edições/conversões; backups e restauração seguros; remoção EXIF apenas explicitamente. RGB_565 opcional. Capas locais prioritárias.
- Não adicionar pesquisa online de letras/capas, prazo/limite configurável de backup, crossfade, painel de estatísticas musicais, navegação por botões de volume em quadrinhos ou outros recursos não autorizados. Não confundir histórico musical com estatísticas.
- Conexões externas nas últimas fases. Não publicar APK debug como release. Usar a mesma assinatura e verificar instalação por cima da versão aprovada.
