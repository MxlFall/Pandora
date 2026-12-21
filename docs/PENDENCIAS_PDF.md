# Pendências dos PDFs — backlog da release

Este documento consolida `Pandora_Comparacao_Vibe_Completa.pdf` e as referências de
interface das páginas 9–16. Ele impede que uma tela, um botão ou uma implementação
parcial sejam tratados como conclusão.

**Regra da entrega:** não gerar APK intermediário nem novo APK signed enquanto qualquer
item obrigatório desta matriz estiver pendente, sem validação ou bloqueado por uma
dependência externa. A branch de trabalho permanece `vibe/pandora-039-3f2f4d`; não
há merge na `main`.

Legenda: **implementado no código** não significa validado em aparelho. **Parcial**
significa que faltam funções, correção ou validação. **Bloqueado** significa que a
implementação real depende de credenciais, API, codec ou amostra externa.

| Área do PDF | Estado atual | Trabalho restante / evidência necessária |
|---|---|---|
| 1. Identidade visual | Parcial | Os temas existentes foram preservados. Adicionar e validar a paleta Vibe `#121212/#24221D/#494233/#C6A45E/#E8E0D0`; padronizar tipografia, cabeçalhos, bordas, controles, espaçamentos, animações, mensagens e uniformidade entre telas nativas e WebView. |
| 2. SIT | Parcial | Existe base compartilhada de ícones, temas e diálogos. Falta uma camada visual central eficaz para todos os módulos, menus universais, barras de seleção, notificações e biblioteca de componentes. |
| 3. Tela inicial | Parcial | Cartões de armazenamento, ícones e barra inferior precisam de revisão visual. Módulos dedicados de Compartilhamento e Acesso remoto não existem; Nuvem ainda não tem integração direta. |
| 4. Galeria | Parcial | Álbuns, filtros, seleção e miniaturas existem. Revisar metadados completos, integração entre visualizador e editor, menus e desempenho com arquivos reais. |
| 5. Biblioteca | Parcial | Leitores e progresso existem. Completar e validar coleções, capas, histórico completo, continuação, leitores especializados e experiência de quadrinhos com arquivos reais. |
| 6. Música | Parcial | Player, fila, segundo plano e tags existem. Revisar equalizador, metadados iTag, controles de bloqueio/notificação, formatos e consumo de recursos. |
| 7. Imagens e editor | Parcial | Editor nativo, painel PSD/IPV e ferramentas Modificar, Filtro, Ajustar, Foco, Adesivo, Texto, Sobreposição e Pincel existem. A interface foi reorganizada com barra inferior, histórico/zoom flutuantes e grade 3×3; o Foco preserva pixels transparentes e o Voltar foi unificado. O salvamento assíncrono foi ajustado para não marcar como salvas alterações feitas durante a cópia; ações de impressão e papel de parede sem bridge nativo foram ocultadas do menu. Faltam validação visual em aparelho, rotação/recriação, ajuste fino de rotação, decodificação avançada PSD/IPV, grupos, miniaturas, visibilidade/transparência, exportação e teste de interação assíncrona. |
| 8. Vídeo | Parcial | O player existe. Revisar faixas de áudio, legendas, retomada, metadados técnicos, codecs e controles com arquivos reais. |
| 9. Conversor | Parcial | RPGMVP/MZ, imagens, PDF→imagem, imagens→PDF/CBZ, PDF→CBZ e CBZ/CBR→PDF têm motor no código. Validar com imagens/PDF/CBZ/CBR reais, lote, qualidade/compressão e metadados; RAR de escrita e conversões de áudio/vídeo ainda não têm codec/biblioteca e não devem ser anunciados. |
| 10. Compactados | Parcial | Edição transacional de ZIP, renomeação, exclusão, adição interna, senha e formatos de leitura existem. CBZ/CBR/CB7/CBT foram roteados para o navegador; validar edição, extração, senha e formatos avançados com arquivos reais. |
| 11. Aplicativos | Parcial | Pacotes e backup existem parcialmente. Validar APK/XAPK, ícones, instalação dividida, backup, compartilhamento e incompatibilidades/permissões. |
| 12. Nuvem | Bloqueado externamente | Não há integração direta confirmada com Drive, MEGA, TeraBox, OneDrive ou Dropbox. São necessárias APIs/OAuth, armazenamento seguro de tokens, contas, upload/download e operações remotas testadas; seletor Android não é equivalente. |
| 13. Compartilhamento | Pendente | O seletor de compartilhamento Android existe, mas não o módulo de descoberta, pareamento, envio/recepção em lote, progresso, cancelamento e confirmação entre aparelhos. |
| 14. Acesso remoto | Pendente | Não há módulo completo de acesso autorizado a outro aparelho, QR, criptografia, sessões, permissões e revogação. |
| 15. Opções do gerenciador | Parcial | Etiquetas locais com edição em seleção, indicadores, propriedades e remapeamento nos fluxos nativos de renomeação/movimento foram implementadas no código; faltam validação no WebView/Android e em aparelho. Histórico, permissões por arquivo, USB OTG, conflitos, recuperação de operações e integração local/remoto/nuvem continuam pendentes. |
| 16. Sistemas internos | Parcial | Existem catálogo de formatos, índices e componentes locais. Completar e validar Pandora Engine central, assinaturas reais, extensões, miniaturas compartilhadas, índice persistente, metadados, autenticação, comunicação, permissões remotas, modularização, recuperação e erros centralizados. |
| Referências 9–13: editor | Parcial | A distribuição foi alterada no commit `7c43834` e validada no runtime de `aa501af`: imagem central, barra inferior `X / EDITOR / Salvar`, confirmação por ferramenta, histórico/zoom flutuantes, presets de recorte e grade 3×3. Faltam conferir as cores em todos os temas, interação real, rotação/recriação, ajuste fino de rotação e validação em telas pequenas/grandes e no Moto E7. |
| Referências 14–16: camadas | Parcial | Painel e composição existem. Validar miniaturas à direita, ícone de visibilidade, rolagem independente, seleção dourada, propriedades por toque longo, menus, toque para ocultar barras e zoom independente. |

## Ordem de execução

1. Corrigir falhas funcionais confirmadas e eliminar simulações de sucesso.
2. Consolidar SIT, tema Vibe e padronização visual sem apagar temas existentes.
3. Completar conversor, compactados, editores, leitores e players com testes direcionados.
4. Implementar módulos de rede somente com autenticação oficial, segurança e testes reais;
   registrar bloqueios de credenciais/API sem fingir integração.
5. Executar toda a validação em APIs 29/35, aparelho físico/Moto E7, amostras reais,
   desempenho e upgrade. Somente depois disso preparar o APK signed final.

Nenhum item desta matriz autoriza alterar versão, assinatura, segredos ou publicar release.
