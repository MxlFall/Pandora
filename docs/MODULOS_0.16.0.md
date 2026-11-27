# Pandora 0.16.0 — módulos especializados
- Início organizado em armazenamento, mídias e ferramentas, sem Biblioteca duplicada. Módulos com identidade sépia e tokens existentes para claro/escuro.
- Índice local separado da Galeria, executor dedicado; até 60 mil arquivos, 25 mil por classe, 20 mil diretórios, profundidade 32. Pesquisa, ocultos, ordenação e paginação de 80 itens. Não acessa dados privados do Android. Metadados MediaStore; arquivos não indexados ficam sem metadados/duração.
- Música: todos, músicas (MediaStore/is_music ou Music), álbum/artista/gênero/outros; fila Media3 até 500 faixas, inclusive entre pastas. Reprodução em segundo plano ainda não implementada.
- Vídeo: todos/pastas, filmes acima de 75 min, episódios 20–75, curtos abaixo de 20, duração desconhecida. Miniaturas e visualizador existente.
- Biblioteca: PDF, ebooks e quadrinhos conforme catálogo; capa tipográfica, leitores PDF/CBZ/CBR existentes. EPUB e outros formatos sem leitor interno usam abertura externa.
- Favoritos: arquivos e pastas, caminho persistente, remapeamento em renomeação via gerenciador.
- Conversor: RPGMVP/PNG_ para PNG, JPG para PNG, PNG para JPG, WebP para PNG (primeiro quadro). Imagens comuns até 12 MP, JPEG 95% com fundo branco, original mantido, nomes únicos. Não preserva metadados EXIF.
- Aplicativos: pacotes locais e aplicativos instalados visíveis ao Android; abrir e detalhes do sistema. Instalação via confirmação do Android, sem instalação silenciosa; visibilidade de pacotes restrita.
- Compactados: lista formatos do catálogo, extrai ZIP individual para Documents/Pandora/Compactados/nome-do-ZIP, opção de enviar original à lixeira só após êxito. Outros formatos: abertura externa. CBR é leitor de quadrinhos, não extrator geral.
- Nuvem reservada. Lixeira, armazenamento e Galeria preservam mecanismos existentes, inclusive SAF. Testes físicos e revisão visual completos pendentes.

- Revisão: miniaturas reais para PDF/CBZ (primeira página, limites de memória), demais capas tipográficas; análise de tags/duração ausentes em lotes explícitos de até 60 via MediaMetadataRetriever. Permissão QUERY_ALL_PACKAGES para lista local de apps, sujeita às regras de distribuição Google Play e perfil Android. Ações de módulo usam o arquivo capturado ao abrir o diálogo. Lixeira: corrigidos botões Selecionar/Esvaziar quando não há seleção; subpastas permanecem em modo de leitura.
