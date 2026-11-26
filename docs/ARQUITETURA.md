# Arquitetura — Pandora

## Decisões
- Único aplicativo Android, sem edição Lite.
- Kotlin + Jetpack Compose, Android 10+.
- Estrutura modular a ser expandida gradualmente (a fundação contém apenas o módulo app).
- Processamento local por padrão; rede opcional.
- Preservar originais nas conversões.
- Não solicitar acesso amplo aos arquivos antes de implementar as funções e seus fluxos de permissões.
- Leitura e escrita por MediaStore e Storage Access Framework sempre que viável; avaliar MANAGE_EXTERNAL_STORAGE apenas quando houver justificativa de gerenciador de arquivos e conformidade com distribuição.
- Leitores e conversores sob demanda, tarefas canceláveis e controle de RAM/CPU.
- Não incluir código ou recursos proprietários extraídos dos aplicativos de referência.

## Organização futura
- core: tipos e serviços comuns.
- storage: operações locais, permissões, índices.
- explorer: navegação e operações em arquivos.
- gallery: imagens e vídeos.
- library: documentos, livros e quadrinhos.
- music: reprodução, playlists, metadados.
- converter: cópias em outros formatos; qualidade e metadados.
- archive, viewers, network, security, settings.

## Critérios de qualidade
- Sem acesso obrigatório à internet para funções locais.
- Evitar scans totais contínuos.
- Listas e miniaturas paginadas.
- Conversões atômicas (arquivo temporário, validação, destino), com indicação de progresso.
- Tratar erros, arquivos corrompidos e armazenamento insuficiente.
