# EX File Manager — Operações, lixeira, configurações e visualização

**Fonte:** três gravações fornecidas pelo usuário em 25/11/2026, examinadas em sequência com inspeção visual de quadros. Este documento distingue comportamento demonstrado de recursos apenas exibidos em menus. Não copia código, assets ou identidade visual proprietária do EX File Manager.

## Vídeo A — 23:23:27 (103,17 segundos)
Arquivo: `Screenrecorder-2026-11-25-23-23-27-112.mp4`.

| Tempo aprox. | Evidência visual observada |
|---|---|
| 00–15 s | Explorador em grade; menu superior `Novo` abre diálogo para nome de pasta; pasta criada com mensagem de sucesso e exibida na listagem. A primeira ação ocorre na raiz de armazenamento e depois na pasta de testes. |
| 18–24 s | Pasta de testes com subpastas e imagens PNG renderizadas por miniaturas. Modo de seleção exibe contagem `2/19` e marcadores sobre itens; barra inferior `Copiar`, `Cortar`, `Apagar`, `Renomear`, `Mais`. |
| 25–28 s | Ao escolher `Cortar`, muda para modo de destino com barra inferior `Colar`, `Novo`, `Cancelar`. |
| 29–34 s | Mensagem curta de movimentação; arquivo aparece na pasta de destino. Posteriormente, modo equivalente de `Copiar` e mensagem informativa de cópia para destino. A aparência final evidencia o arquivo na pasta; testes com colisões ou grandes volumes não foram feitos. |
| 39–51 s | Seleção de pasta e renomeação individual. Diálogo aceita novo nome, apresenta progresso `renomeando...` e mensagem `Renomear Com sucesso`. |
| 54–66 s | Ação `Renomear Fornada` (rótulo da versão no vídeo) abre renomeação em lote com opções `Novo nome + número` e `Prefixo + nome original`, campos de número inicial e prefixo, opção ligada a extensões. Após confirmar, são vistos dois arquivos com novo nome numerado. |
| 69–82 s | Menu `Visualizar`: grade, compacto e lista; variação do tamanho das miniaturas (`Maior`, `Médio`, `Menor`), ordenação (`Nome`, `Tipo`, `Tamanho`, `Data`); controles `Aplicar a todas as pastas` e `Mostrar ficheiros ocultos`. |
| 84–103 s | Criação de pasta com nome começando por ponto (`.pasta oculta`). Nas imagens finais, após alterar `Mostrar ficheiros ocultos`, a pasta oculta aparece em listagem. Isso demonstra o uso do ponto inicial para ocultação de pasta, sob as regras do sistema de arquivos. |

### Detalhes importantes do fluxo
- Modo seleção com contador **selecionados/total**, ativado com seleção por item.
- Ao copiar/recortar, a navegação continua enquanto a barra inferior muda de contexto, e o usuário escolhe uma pasta de destino antes de pressionar `Colar`.
- Renomeação em massa é comportamento distinto de renomear um arquivo.
- Lista/grade são modos da **mesma** pasta, não bibliotecas separadas.
- Criar com ponto inicial é diferente de criptografar uma pasta: arquivos ocultos por nome não ficam protegidos.

## Vídeo B — 23:26:18 (93,64 segundos)
Arquivo: `Screenrecorder-2026-11-25-23-26-18-737.mp4`.

| Tempo aprox. | Evidência visual observada |
|---|---|
| 00–13 s | Na pasta de testes, arquivo PNG é selecionado. `Apagar` mostra diálogo `Mover para a Reciclagem`, caixa `Mover para a lixeira` marcada e botões `Cancelar` e `OK`. Após confirmação arquivo deixa a pasta; mensagem indica sucesso. |
| 15–49 s | Menu lateral expandido apresenta grupos `Armazenamento`, `Rede`, `Favoritos`, `Tipo`, `Ferramentas`, atalhos e configurações. Em `Tipo` aparecem Fotografia, Vídeos, Áudio, APP, Livros e Compactado; em `Ferramentas`, Novos arquivos, Limpar, Reciclagem, EX Downloader, Analisar, Esconder Lista e EX Editor de Texto. |
| 51–60 s | Configurações: tema e idioma, layout, arquivos ocultos, miniaturas, ícones de pasta, botão flutuante, notificações; segurança por senha/biometria, proteção de lista de ocultos; configurações de backup; diretório de download, multiprocessamento, lixeira, USB OTG, mecanismos de busca, apps integrados, manter sessão Chromecast, modo de compatibilidade. **Aparecer em configurações não equivale a testar.** |
| 66–78 s | Limpador de lixo faz varredura com contador de tamanho, categorias `Cache`, `Arquivos residuais`, `Lixo do sistema`, `Anúncio de lixo`, `APKs inúteis`, `Reciclagem`, `Meus arquivos`; barra de progresso e botão de parar. Ao terminar, a lista permite selecionar grupos com tamanhos e apresenta `APAGAR ...`. Não há comprovação da exclusão executada pelo limpador. |
| 80–93 s | Seleção de PNG e menu `Mais > Propriedades`: diálogo inicial e tela detalhada mostram nome, tipo, caminho, tamanho, espaço usado, data de modificação, resolução, legível, gravado, escondido e arquivo de verificação (opção `Mostrar verificação`). |

### Segurança e privacidade
- Desativar ou selecionar o limpador pode afetar dados; não classificar arquivos como seguros para exclusão apenas pela extensão.
- Para o Pandora, toda limpeza deve mostrar arquivos candidatos e exigir confirmação explícita, idealmente com recuperação pela lixeira.
- Verificação/hash aparece como opção na tela de propriedades; **o algoritmo, resultado e confiabilidade não foram mostrados**.

## Vídeo C — 23:28:02 (23,98 segundos)
Arquivo: `Screenrecorder-2026-11-25-23-28-02-3.mp4`.

| Tempo aprox. | Evidência visual observada |
|---|---|
| 0–4 s | Abertura da `Reciclagem`. Um PNG está presente e pode ser selecionado. A barra inferior mostra `Apagar`, `Restaurar`, `Propriedades`, `Pesquisar na...`. |
| 6–9 s | O comando `Apagar` na Reciclagem abre alerta de exclusão definitiva com mensagem de que o arquivo não poderá ser restaurado após ser eliminado. Após confirmar, a Reciclagem aparece vazia e uma mensagem confirma exclusão. |
| 12–24 s | Retorno às pastas e à página inicial; navegação entre armazenamento interno e cartão SD, com indicadores de ocupação. |

**Importante:** o botão `Restaurar` é visível, mas o vídeo C **não mostra uma restauração sendo concluída**. A distinção entre mandar à lixeira e excluir definitivamente está demonstrada.

## Prioridades para Pandora

### P0 — Operações seguras
1. Navegar e criar pastas em diretórios explicitamente autorizados (já implementado em estágio inicial).
2. Renomear arquivos/pastas, informar erro e checar colisão de nomes.
3. Seleção múltipla, indicador selecionados/total e barra contextual.
4. Copiar e colar sem substituir silenciosamente; destino explícito; validação de tamanho e integridade quando possível.
5. Recortar/mover com tratamento de erro e recuperação: **nunca apagar a origem antes de confirmar cópia íntegra** quando a movimentação precisar emular cópia+exclusão.
6. Propriedades detalhadas básicas: nome, tipo, caminho, tamanho e data.

### P1 — Lixeira real
1. Ao escolher Apagar, propor lixeira, com confirmação e informações de destino.
2. Registrar local original e data da exclusão.
3. Ação `Restaurar` com tratamento de colisão.
4. Exclusão definitiva separada e advertida.
5. Não fazer remoção silenciosa de arquivos quando houver erro.

### P2 — Usabilidade sem design final
1. Alternar grade/compacto/lista; ordenação por nome/tipo/tamanho/data.
2. Miniaturas assíncronas e cache limitado.
3. Exibir ocultos; configurar por pasta/global.
4. Renomeação em lote com prévia e reversão quando possível.
5. Navegação interno/SD/OTG conforme permissões e versões Android.
6. Histórico, favoritos, busca e abas conforme necessidade.

### P3 — Depois da estabilidade
- Limpador com revisão por arquivo, sem exclusão automática.
- Backup, controle de segurança e recursos remotos.
- Refinamento visual quando acordado com o usuário.

## Critérios de aceitação/testes
- Copiar arquivo pequeno e grande: original permanece, cópia abre.
- Mover entre pastas diferentes, incluindo cartão SD: verificar destino antes de retirar origem, se permitido.
- Tentar renomear para nome existente: perguntar como resolver, nunca sobrescrever silenciosamente.
- Selecionar múltiplos itens e alternar de pasta sem perder controle indevido do estado.
- Enviar à lixeira, conferir localização original registrada e restaurar.
- Excluir definitivamente **somente com confirmação expressa**.
- Grade/lista, ocultos, ordenação e miniaturas não podem travar com muitas entradas.

## Estado
Registro de referência da interface e comportamento observado; **não significa que funções tenham sido implementadas ou testadas no Pandora**.
