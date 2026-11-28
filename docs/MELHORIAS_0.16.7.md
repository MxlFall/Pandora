# Pandora 0.16.7 — ZIP no explorador

Base: release assinada 0.16.6 (run 46108929107), mesmo applicationId, chave e fluxo Signed Release. VersionCode 38.

- Tocar ZIP abre aba independente, com grade, lista, compacto, ícones, preferências e navegação de pasta do explorador. Sem modal para listar arquivos.
- Voltar sobe diretórios; na raiz fecha aba e retorna à origem se disponível. Várias abas ZIP independentes.
- Metadados em lotes de 500, sem extrair conteúdo; renderização em lotes de 100 com continuação automática e botão de fallback. Ordenação e pesquisa local da pasta após metadados carregados.
- Prévia individual permanece em modal até a integração futura com visualizadores completos.
- Arquivos internos somente leitura; sem operações de escrita, seleção múltipla ou extração seletiva nesta versão.
- Testar ZIP com pastas implícitas, mais de 500 itens, abrir duas abas, voltar e fechar, trocar lista/grade, pesquisar e abrir prévia. Confirmar ausência de alterações no ZIP original.
