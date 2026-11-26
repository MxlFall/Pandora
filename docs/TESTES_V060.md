# Pandora v0.6.0 — Teste da atualização assinada

Esta etapa prioriza a fidelidade aos prints do EX File Manager e elimina a tela de dispositivos na navegação normal.

1. Instale **Pandora-signed-release**, não o APK Debug, sobre a v0.5.0 assinada.
2. Na Home, toque em **Armazenamento interno**: deve abrir imediatamente `/storage/emulated/0`, sem tela de seleção de dispositivos.
3. Volte da raiz: deve retornar diretamente à **Home Pandora**.
4. Na Home, toque em **Cartão SD**: quando disponível, abre a raiz do cartão. Quando indisponível, mostra mensagem, sem tela intermediária.
5. Dentro do Explorador, observe o cabeçalho **compacto**, botão pesquisar à direita e menu `⋮` à direita.
6. No menu `⋮`: **Novo**, **Atualizar**, **Visualizar**, **Selecionar**. Os menus Analisar, Janelas e Histórico não aparecem.
7. **Novo**: teste Pasta, Arquivo de texto e Arquivo com nomes inéditos. Não use arquivos importantes.
8. **Pesquisar**: digite parte do nome de um item da pasta; a lista deve filtrar os resultados. Feche a pesquisa.
9. **Visualizar**: teste Grade, Compacto e Lista. Na Grade, teste Maior, Médio e Menor.
10. **Ordenar**: Nome, Tipo, Tamanho e Data.
11. **Aplicar a todas as pastas**: marque, altere a visualização, abra uma subpasta e confirme o efeito. Depois desmarque para ter preferências locais.
12. **Mostrar ficheiros ocultos**: marque/desmarque e observe a visibilidade dos nomes iniciados por ponto.
13. Confirme **grade média de 4 colunas**, arquivos sem cartão/contorno, pastas sem foto dos conteúdos.
14. Toque longo num arquivo e confirme: `X 1/N`, seleção sem caixas antes do toque, cinco ações na parte inferior.
15. Confira **Mais** abaixo à direita com Compartilhar, Propriedades, Mover para e Copiar para.
16. **Apagar** ainda não exclui: a lixeira será implementada separadamente.
17. Confira que a atualização assinada instala sem desinstalar a anterior e preserva os dados privados do aplicativo.

**Segurança:** use somente arquivos descartáveis para testar copiar, cortar, mover e renomear. A movimentação de pastas permanece bloqueada até a validação do mecanismo recursivo. A indexação e ferramentas universais continuam em desenvolvimento.
