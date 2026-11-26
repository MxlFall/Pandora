# Pandora — revisão visual e funcional após v0.6.0

**Status: levantamento de pendências, sem implementação nesta rodada.**
Fonte: prints enviados pelo usuário durante revisão e gravação de ~17 segundos `Screenrecorder-2026-11-26-02-06-40-682.mp4` do EX File Manager. A gravação foi examinada em sequência, não deve ser interpretada como auditoria de código do aplicativo de referência.

## Correções registradas anteriormente

1. Avisos de ações (arquivo existente, criado, movido, erro etc.) **no centro da tela**, temporários, desaparecem sozinhos após alguns segundos. Não exibir faixas persistentes com botão `Fechar` nem deslocar a grade.
2. Indicadores de seleção no **canto superior direito de cada item**, pequenos e sem cobrir ícones/miniaturas. Controles só no modo seleção.
3. Durante operação pendente, mostrar ações **Colar / Cancelar / Novo** na **parte inferior**, não acima da grade de arquivos.
4. O caminho/breadcrumb deve ficar compacto e utilizável, sem atrapalhar os itens da grade.

## Novos pedidos

5. **Um único botão alternável** no cabeçalho do modo seleção: `Selecionar tudo` se nem todos estiverem marcados e `Desmarcar tudo` se todos estiverem. Não usar segundo botão separado.
6. Manter sempre o menu de **três pontinhos no canto superior direito**, inclusive em modo seleção, com opções relevantes ao contexto.
7. **Remover `Atualizar` do menu** e atualizar listagens automaticamente após operações de arquivo e, quando apropriado, ao retomar o app; não pressupor atualização do armazenamento externo em tempo real sem observador.
8. Em `Visualizar > Ordenar`, adicionar alternância **Crescente/Decrescente** para Nome, Tipo, Tamanho e Data. Manter organização de pastas consistente.
9. **Janelas/abas de navegação na barra superior**: abrir várias localizações e trocar de uma para outra sem perder o caminho atual de cada uma.
10. Usar ícones compactos nas opções, conforme referências; nenhuma opção deve cobrir ou deformar a navegação.

## Gravação de referência: barra de janelas EX (~17 s)

- 0–2s: `Página Inicial` aparece como aba/pílula superior, com painel principal de armazenamento.
- 3–4s: alterna para aba `Local` e mostra conteúdo do armazenamento interno; transição horizontal visível.
- 5–6s: janela `Local` com botão `X` à direita do título, mostrando caminho do cartão SD em outra página.
- 7–8s: alterna entre localizações distintas (armazenamento interno e cartão) sem voltar à raiz para cada mudança.
- 9–14s: volta à `Página Inicial`, troca novamente para local e retorna; a navegação apresenta transições horizontais.
- 15–17s: exibe outra localização `Local` em armazenamento removível; aba mantém título e controle para fechar.

**Comportamentos desejados para Pandora, por decisão do usuário:** uma barra compacta de janelas no topo, seleção direta por aba, abrir nova janela, fechar janela, lembrar a pasta atual de cada janela e navegação fluida, idealmente com gesto horizontal. O vídeo sustenta alternância entre páginas/localizações; os detalhes exatos de criação de janelas devem ser validados em uso.

## Ordem recomendada (ainda não executar)
1. Corrigir notificações/indicadores/barra de transferência.
2. Simplificar cabeçalho e menus, ordenar em ambos os sentidos.
3. Implementar estado independente por janela (cada uma com pasta corrente, histórico, seleção e preferências).
4. Confirmar navegação por abas e gestos; validar primeiro com arquivos descartáveis.
5. Publicar apenas como **APK release assinado com a chave permanente e `versionCode` aumentado**, após CI verde.

Não interpretar o registro como funcionalidades já implementadas.
