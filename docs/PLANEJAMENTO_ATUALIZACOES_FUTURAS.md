# Pandora
## Planejamento de atualizações futuras

Documento de orientação para as próximas releases do gerenciador de arquivos Android.

**Status:** planejamento de trabalho, não release. Implementado no código não significa validado em aparelho. Este documento não altera versão, assinatura, segredos ou publicação de APK.

## 1. Critério de prioridade

- Corrigir primeiro falhas confirmadas e remover controles que não executam nenhuma função.
- Consolidar os módulos locais com arquivos reais e testes automatizados.
- Tratar nuvem, rede, codecs avançados e refatorações grandes como projetos separados.
- Alterar versão e gerar release assinada somente no portão final de validação.

## 2. O que pode avançar primeiro

Prioridade maior e esforço relativamente menor:

- Limpeza de menus, home, compartilhamento e ações de “Abrir como”.
- Correções pontuais de seleção, botão Voltar e salvamento assíncrono.
- Padronização visual e testes de interface.

Esses itens reutilizam código existente e não exigem reescrita do aplicativo.

<!-- pagebreak -->
## 3. Pacote 1 — Limpeza e estabilidade

- Revisar menus e ocultar opções sem bridge ou funcionalidade, preservando rotas e configurações.
- Manter as correções de contexto de seleção e do instantâneo de estado do editor, com testes de regressão.
- Unificar o comportamento do Voltar: fechar somente a camada mais recente e preservar o contexto de origem.
- Eliminar botões decorativos ou mensagens que simulem sucesso sem executar a ação.

**Saída do pacote:** testes JS/JVM e smokes das APIs 29/35 verdes.

## 4. Pacote 2 — Módulos locais com arquivos reais

- **Conversor:** validar RPGMVP/MZ, imagens e PDF, lote, qualidade, erros e cancelamento. RAR de escrita e conversões de áudio/vídeo permanecem fora do escopo até haver codec e biblioteca.
- **Compactados:** validar edição transacional de ZIP, senha, extração e leitura de CBZ/CBR/CB7/CBT com amostras reais.
- **Leitores:** completar coleções, capas, histórico, continuação e experiência de quadrinhos; preservar os motores de EPUB, DOCX e FB2.
- **Música:** revisar player, notificação, tags, backup, integridade e atualização das listas; outros contêineres continuam pendentes.
- **Aplicativos:** validar APK/XAPK, ícones, backup, compartilhamento, permissões e incompatibilidades.

**Saída do pacote:** testes direcionados com arquivos reais nas APIs 29/35 e limitações explícitas.

<!-- pagebreak -->
## 5. Pacote 3 — Aparência, galeria e desempenho

- Consolidar SIT e tema Vibe sem apagar os temas existentes.
- Validar galeria e editor em aparelho: rotação, recriação, interação assíncrona e telas pequenas.
- Medir memória e desempenho no Moto E7, incluindo arquivos grandes e cache limitado.
- Validar SAF, cartão SD e cancelamento em aparelho físico.

**Saída do pacote:** validação visual e de desempenho registrada, sem prometer compatibilidade sem amostras.

## 6. Projetos separados

- **Nuvem:** Drive, MEGA e demais provedores exigem APIs/OAuth, tokens protegidos, contas e operações remotas reais.
- **Compartilhamento e Acesso remoto:** descoberta, pareamento, QR, criptografia, sessões, permissões e revogação.
- **Vídeo e decodificadores avançados:** editor de vídeo, codecs, legendas, faixas de áudio e formatos específicos.
- **Formatos e engine:** RAR de escrita, conversões de áudio/vídeo e refatoração do Pandora Engine.

Esses projetos não devem ser misturados a correções pequenas sem escopo, segurança e testes próprios.

<!-- pagebreak -->
## 7. Ordem recomendada

1. Concluir o Pacote 1 com testes de regressão.
2. Executar o Pacote 2 com arquivos reais e APIs 29/35.
3. Executar o Pacote 3 com validação visual e desempenho no Moto E7.
4. Somente depois, alterar versão, gerar o APK signed, conferir certificado e testar upgrade.
5. Iniciar nuvem, rede e formatos avançados como projetos independentes.

## 8. Portão da release

- Não gerar APK intermediário.
- Não fazer merge na `main` sem autorização.
- Preservar `applicationId` e a assinatura original.
- Testar upgrade a partir da versão distribuída nas APIs 29/35.
- Registrar link do artefato, SHA do commit, testes e limitações.

## 9. Definição de pronto

Um item só é concluído com implementação, teste executado e evidência. Testes em aparelho físico e dependências externas permanecem explicitamente pendentes até serem validados.
