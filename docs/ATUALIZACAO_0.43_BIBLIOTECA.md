# Pandora — etapa 1 da próxima atualização: Biblioteca

Base assinada de distribuição: 0.42/build 88, commit 6a52cb930c1a1dde7cc10b1d6d0ca9ca86878e68.
A nova branch de trabalho é correcoes/pandora-0.43. Ainda não há alteração de versão, assinatura, release ou entrega de APK.

## Implementação

- Na Biblioteca, CBZ/CBR/CB7/CBT usam o leitor nativo em vez do navegador de arquivos compactados. O Explorador/Compactados continuam com as rotas de arquivo existentes. Documentos usam a fila visível do mesmo leitor, respeitando ordenação e grupo/coleção, com uma janela de até 500 itens que contém o volume atual. Formatos apenas reconhecidos no catálogo indicam leitor externo; não há simulação de suporte.
- Histórico, Continuar, Não lidos e Concluídos têm critérios separados; progresso do livro retém página de retorno e página mais avançada alcançada, inclusive a segunda página de uma dupla. O leitor salva somente página exibida com sucesso, não a solicitada enquanto carrega. Retomada de texto conserva também a posição aproximada de rolagem dentro da seção; o formato de chave anterior e os marcadores são preservados. Histórico de todos os livros lidos na sessão retorna à Biblioteca, inclusive se o índice estiver carregando. Renomear/mover preserva os campos novos junto aos antigos.
- Coleções podem buscar nome/pasta e marcar por páginas de 100 itens, sem limite artificial nos primeiros 150 livros. Seleções mantidas ao trocar pesquisa/página; sem copiar, excluir ou alterar livros.
- FB2.ZIP: leitura offline quando há exatamente um FB2 seguro, com limites de tamanho, sem extração de conteúdo; capas raster declaradas em FB2/FB2.ZIP são decodificadas em miniatura. Capa ausente/incompatível mantém fallback do Pandora. Nenhuma alteração no original.
- Foram mantidos os leitores PDF, EPUB, DOCX, FB2, TXT e de quadrinhos existentes e seus controles (direção, páginas duplas, navegação, marcadores, zoom). Não se declara suporte a DRM, MOBI/Kindle ou formatos não implementados.

## Verificação

- Testes JS de regressão (incluindo rotas, filas, progresso, pesquisa/paginação): executados localmente e aprovados; verificação de sintaxe compatível com WebView 74.
- Testes JVM acrescentados para FB2 compactado (texto e capa declarada, caminhos/ambiguidade), fila, chave/estado de leitura e abertura externa; a compilação Kotlin/JVM é responsabilidade do CI.
- Teste instrumentado biblioteca: arquivos sintéticos originais, leitura e fila de volumes CBZ, progresso de dupla, histórico multivolume, capa de FB2 compactado e retomada em TXT. Workflow dedicado nas APIs 29 e 35, sem artefato APK de distribuição. Verificar resultado nos runs da branch.
- Pendente: uso em aparelho físico (Moto E7), amostras variadas e desempenho da Biblioteca extensa. Leitura de EPUB/DOCX/FB2 é refluída como texto, sem prometer renderização integral de CSS, imagens ou DRM. A nova versão assinada fica para a conclusão dos demais módulos.

## Resultado da validação desta etapa

- Fonte validada: commit ee0abe5842bada61e17dce3db8524912ae7e0fb5.
- [Pandora Reconstruction Checks — 52348992878](https://github.com/MxlFall/Pandora/actions/runs/52348992878): aprovado, incluindo JS, contêineres, compilação Kotlin e testes JVM.
- [Pandora Library Runtime — 52348993043](https://github.com/MxlFall/Pandora/actions/runs/52348993043): **3/3 testes em cada API 29 e 35**. Leitura CBZ/múltiplos volumes, progresso/histórico, posição de texto e capa FB2.ZIP validados com arquivos sintéticos originais. Nenhuma falha.
- Ainda não validado no aparelho físico nem com uma coleção real extensa. EPUB/DOCX/FB2 com layouts avançados e formatos sem motor próprio continuam limitados. Sem alteração de versão, assinatura ou distribuição. A etapa seguinte pode começar sobre esta branch.
