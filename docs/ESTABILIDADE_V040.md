# Pandora v0.40 — critérios de estabilidade

## Contratos revisados

- A interface Android não deve escrever em estruturas de demonstração.
- A identidade de uma pasta é o caminho relativo em segmentos JSON, não uma string de exibição.
- Uma aba inexistente não pode ser ativada ou fechada por um evento atrasado.
- Uma consulta de diretório abandonada libera seu snapshot; a resposta tardia não restaura cache invalidado. O orçamento de cache é flexível para a pasta ativa, que não pode ser expulsa por consultas auxiliares.
- Os identificadores nativos pertencem à sessão da WebView. Respostas recuperadas de tarefas usam o mesmo despacho que respostas ao vivo.
- Mudanças de permissão reconstroem a interface, inclusive quando o acesso é revogado; o despacho rejeita filas encerradas sem tentar escrever na WebView destruída.
- A leitura de disco das pastas ocorre fora do monitor de snapshots. A expiração é por inatividade, e uma invalidação impede a publicação de uma geração antiga.
- Os índices da Galeria e dos módulos são paginados, com offsets contíguos, contagem final validada e identificação por sessão.
- Uma página inválida, ou um índice finalizado sem página acessível, encerra a leitura com erro, em vez de manter polling infinito.
- Os snapshots compartilham uma implementação, com páginas limitadas, cópia independente e liberação terminal. Uma referência antiga de worker não pode repopular um snapshot liberado.
- Operações de arquivos em primeiro plano/segundo plano preservam seu ciclo de vida próprio: o encerramento da WebView não deve apagar operações ativas.

## Validação obrigatória

- Workflow Pandora Reconstruction Checks: sintaxe JS, testes de regressão, compilação e testes JVM.
- Workflow Pandora selection runtime smoke em API 29 e 35: gestos reais, seleção, miniaturas, renomeação, transferências de fixtures, toque em álbuns de Galeria e Imagens, abertura de imagem no visualizador nativo e retorno.
- Falhas de infraestrutura não são evidência de aprovação do teste.
- Não publicar APK intermediário.

## Fora do fechamento estrutural atual

A virtualização, a auditoria completa das operações SAF/cartão SD, o índice persistente em disco e as miniaturas públicas precisam de etapas próprias. A validação em aparelho físico, incluindo Moto E7, continua indispensável antes da release. Esta lista não constitui certificação de todos os caminhos de execução.

### Retorno do visualizador em Android 10/15
A primeira ampliação do smoke test revelou uma incompatibilidade real de sintaxe JavaScript no Android 10 (callback de retomada injetado diretamente pelo Kotlin). O callback agora usa uma verificação explícita de função. No Android 15 o diagnóstico registrou um toque em outro elemento após o retorno do visualizador; o teste recalibra a área nativa da WebView depois da transição, mantendo a asserção de navegação por toque real. A aprovação definitiva depende de nova execução nas duas APIs.
