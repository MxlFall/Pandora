# EX File Manager — Observações da gravação de primeira utilização

Fonte: vídeo enviado pelo usuário `Screenrecorder-2026-11-25-23-13-29-715.mp4` (aprox. 85,5 s, 720×1650). Análise visual de comportamento; **não é** auditoria de código-fonte, teste de todas as funções ou autorização para copiar recursos proprietários.

## Evidências observadas

| Tempo aproximado | Evidência |
| --- | --- |
| 00–11 s | Primeiro acesso: boas-vindas, orientação para permissão **acesso a todos os arquivos** nas Configurações do Android, solicitação de notificações e splash. |
| 12–17 s | Página inicial com cartões de ocupação de armazenamento interno e cartão SD, Analisador de arquivos, grade de atalhos e acesso direto aos diretórios. |
| 18–27 s | Menu lateral (gaveta) com categorias expansíveis: Armazenamento, Rede, Favoritos, Tipo, Ferramentas; opções de mídia/arquivos ocultos e Configurações. |
| 24 s | Armazenamento expandido: Página Inicial, Armaz. Interno, Cartão SD, Sistema e raiz. |
| 26 s | Rede expandida: Unid. de nuvem, LAN, FTP, Gestor Remoto, WebDAV, EX Navegador, FlashAir e Bluetooth. **Somente presença de menus confirmada.** |
| 30–43 s | Navegação interna e cartão SD: visualização em **grade de 4 colunas**, miniaturas de imagens, ícones diferenciados, caminho atual na faixa superior, percentual ocupado no canto superior direito. |
| 38–39 s | Dentro da pasta Pictures são vistos arquivos mistos: imagens com pré-visualização, texto e outros formatos com ícones. |
| 40–45 s | Alteração entre locais, incluindo caminho no SD; barra superior com abas/localização e ação de busca. |
| 46 s | Menu superior: Novo, Atualizar, Visualizar, Janelas, Analisar, Histórico, Fechar outras páginas (texto visível parcialmente). |
| 47–53 s | Menu Novo: Pasta, Arquivo de texto e Arquivo. Criação de pasta por diálogo com nome editável e confirmação; item aparece na grade. |
| 54–55 s | Abertura da pasta recém-criada e estado vazio. |
| 57–60 s | Entrada em modo de seleção, contagem **1/2**, indicador de seleção, barra inferior Copiar, Cortar, Apagar, Renomear, Mais. |
| 59–60 s | Menu Mais oferece Esconder, Adicionar ao desktop, Compartilhar, Adicionar à reprodução, Reproduzir, Adicionar aos favoritos, Desencriptar, Encriptar, Compactar, Topo, Pesquisar na Web, Propriedades, Mover para e Copiar para. Alguns rótulos truncados na captura. A aparição no menu **não demonstra funcionamento**. |
| 61–65 s | Apagar mostra confirmação com opção **Mover para a lixeira** marcada; após confirmação a pasta desaparece e surge mensagem de sucesso. Observada a exclusão da pasta, **não** a restauração. |
| 76–80 s | Tela vazia de unidades de nuvem, botão + e diálogo com Dropbox, OneDrive, Google Drive, Yandex, MEGA, Box e Nextcloud. Não foram testadas conexões. |

## Implicações para Pandora

### Prioridade A — Fundamentos do explorador
1. **Navegação por locais:** armazenamento interno, cartão SD/OTG quando acessíveis, não apenas uma pasta escolhida.
2. **Visualizações:** grade e lista; miniaturas reais; diferenciação de tipos.
3. **Caminho / trilha de navegação:** localização visível, retorno e abas/histórico conforme viabilidade.
4. **Seleção:** seleção por item, contagem, seleção múltipla, barra de ações contextual.
5. **Operações:** criar pastas/arquivos, renomear, copiar, cortar/mover, propriedades.
6. **Lixeira:** operações destrutivas com confirmação; possibilidade de recuperação antes de permitir exclusão definitiva.
7. **Tarefas assíncronas:** cópia, movimentação, indexação e criação em segundo plano, com progresso e cancelamento.

### Prioridade B — Central de arquivos
1. Painel inicial de armazenamento e análise de espaço.
2. Categorias de fotos, vídeos, áudio, aplicativos, compactados, livros e recém-criados.
3. Favoritos, arquivos ocultos, pesquisa e ordenação.
4. Rede: LAN, FTP, WebDAV e nuvem somente quando implementados e testados.

### Observações de segurança e implementação
- `MANAGE_EXTERNAL_STORAGE` no Android 11+ é acesso especial e exige justificativa; avaliar conformidade de distribuição e fallback com SAF/MediaStore. Android 10 tem particularidades de armazenamento.
- Suporte ao cartão SD via SAF e provedores de documentos deve considerar limites de permissão.
- Não copiar anúncios, identidade visual, recursos gráficos ou código proprietário do EX.
- No vídeo há banners promocionais na parte inferior; **Pandora não deve reproduzir isso**.
- Tratar funções que aparecem somente nos menus como **hipóteses de suporte**, não funcionalidades validadas.

## Aceitação funcional sugerida
- Entrar na pasta de origem, criar subpasta, voltar e reabri-la.
- Renomear arquivo/pasta com tratamento de nomes duplicados.
- Selecionar um ou vários itens e confirmar contador/contexto.
- Copiar entre duas pastas sem apagar originais.
- Mover para lixeira e restaurar.
- Navegar entre armazenamento interno e SD (se disponível).
- Exibir miniaturas e propriedades sem travar com listas grandes.

## Status
Esta é documentação de referência; nenhum novo recurso Android foi implementado por este documento. Projetar testes antes de marcar funções como concluídas.
