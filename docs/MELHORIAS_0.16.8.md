# Pandora 0.16.8 — experiência integrada de ZIP

Base: release assinada 0.16.7, run 46109890975. VersionCode 39, mesma chave.
- Miniaturas raster carregadas somente para itens próximos da tela, lotes de até 12, cache de 96 resultados; imagens internas acima de 8 MiB permanecem com ícone.
- Abrir mídia usa PandoraMediaActivity e fila da pasta, com zoom, navegação e recursos existentes. Arquivo interno original é materializado individualmente em cache privado (até 512 MiB por arquivo, 1 GiB de cache), sem extração integral. Arquivos antigos podem ser limpos depois de 24h. Prévia de vizinhos não extrai originais.
- Documentos usam PandoraDocumentActivity; APK usa instalador do Android com confirmação do usuário.
- Seleção múltipla por toque longo, marcar todos, Extrair para a pasta que contém o ZIP e Copiar/Colar para outra pasta. Extração seletiva em staging, CRC e limites, motor de tarefas e SAF existente. Não altera o ZIP.
- Testar imagens e gestos, seleção de pasta e arquivo, destino SD, espaço insuficiente, conflito de nome, APK legítimo, retorno ao ZIP e desempenho em arquivo grande. Alteração interna, charset alternativo, busca web e instalação de split APK ainda não incluídos.
