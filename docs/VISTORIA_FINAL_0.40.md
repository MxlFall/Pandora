# Vistoria final antes do APK Signed 0.40

Data: 19/12/2026; atualizado em 20/12/2026  
Branch: `vibe/pandora-039-3f2f4d`  
Fonte atual: `0.39` (`versionCode 85`); alvo futuro: `0.40` (`versionCode 86`).

## Conclusão da auditoria

O projeto não está pronto para gerar o APK Signed nesta etapa. Há implementações
substanciais nos seis grupos, mas ainda existem validações em aparelho, pendências de
módulos e uma decisão de escopo sobre nubem. Nenhum APK Signed foi gerado ou publicado
nesta vistoria.

A lista do ChatGPT foi comparada com o código, o `PANDORA_PROGRESSO.md`, os workflows
e as execuções disponíveis. Itens 🟢 abaixo significam implementação no código; não
equivalem a teste em aparelho.

## Comparação com os seis grupos

| Grupo | Estado verificado | O que ainda falta |
|---|---|---|
| 1 — Gerenciador e desempenho | Transferências, seleção, cache, lixeira e operações em segundo plano existem no código. | SAF/SD e cancelamento em aparelho; consumo de memória e desempenho no Moto E7. |
| 2 — Galeria e visualizadores | Galeria, seleção, visualizador, editor de imagens e painel de camadas PSD/IPV existem. | Validação visual e de gestos de vídeo e editor; arquivos PSD/PSB/IPV reais; desempenho em aparelho modesto. Editor de vídeo foi adiado deliberadamente. |
| 3 — Biblioteca e leitores | CBR/CBZ, CB7/CBT, PDF, EPUB, DOCX, FB2, capítulos, marcadores e leitura em disco existem. | Arquivos reais de cada formato, PDF/edição, SAF e livros grandes em aparelho. |
| 4 — Música e áudio | Player, fila, segundo plano, tags MP3, lote, renomeação e letras LRC existem. | Outros contêineres e formatos, padronização final do player, consumo de recursos e validação completa. |
| 5 — Integração e acabamento | Favoritos e listagem de Aplicativos foram corrigidos; Configurações e Hatchable foram revistas. | Conversor, Compactados, menus, botão Voltar, permissões e funções redundantes ainda precisam de revisão. |
| 6 — Validação e lançamento | Checks, JVM, APK debug e os smokes de seleção/abertura externa passaram nas APIs 29/35. | Repetir os smokes após mudanças, testar atualização 84→86, validar em aparelhos físicos, definir versão 86 e gerar o APK Signed apenas com autorização. |

## Correções e constatações desta vistoria

- Os workflows de seleção e abertura externa só executavam na branch
  `reconstrucao/pandora-0.39`. O commit `196f7d2` incluiu a branch atual e os caminhos
  de produção relevantes, sem alterar o workflow de release.
- `docs/ASSINATURA.md` ainda dizia versão 0.4 e assinatura pendente; foi atualizado
  para o estado real e para o procedimento de validação do 0.40.
- `docs/ORDEM_DE_TRABALHO_0.40.md` continha pendências já resolvidas e referências a
  `FileTransferEngine.kt`, removido do código. Foi corrigido e conectado a esta auditoria.
- A nubem está apenas reservada na interface. Não há implementação de Drive, MEGA,
  OneDrive, Dropbox, WebDAV ou OAuth no código auditado.
- A consulta `gh secret list` foi recusada pelo GitHub com
  `HTTP 403: Resource not accessible by integration`. Não houve leitura de valores nem
  tentativa de contornar a recusa. O mantenedor informa que a chave original está nos
  secrets; o certificado só será confirmado no build de release.
- A primeira execução do smoke de seleção (`50560547902`) falhou porque o Android
  exibiu acima do visualizador a introdução do sistema “Viewing full screen”. As
  capturas e o log confirmaram que os eventos de Voltar eram consumidos por essa janela
  do sistema. O commit `e00f198` ajustou somente o roteiro de teste para dispensar
  esse aviso identificado; as asserções do Pandora não foram relaxadas.

## Verificações

- [Checks e testes JVM do commit de favoritos](https://github.com/MxlFall/Pandora/actions/runs/50559397001): aprovado.
- [APK debug do commit de favoritos](https://github.com/MxlFall/Pandora/actions/runs/50559397020): aprovado.
- [Checks e testes JVM do commit de Aplicativos](https://github.com/MxlFall/Pandora/actions/runs/50559794120): aprovado.
- [APK debug do commit de Aplicativos](https://github.com/MxlFall/Pandora/actions/runs/50559794126): aprovado.
- [Editor de imagens no emulador API 29](https://github.com/MxlFall/Pandora/actions/runs/50555287212): 6 testes aprovados no commit anterior.
- [Seleção nas APIs 29/35 no commit `e00f198`](https://github.com/MxlFall/Pandora/actions/runs/50561547493): aprovado nas duas APIs.
- [Abertura externa nas APIs 29/35](https://github.com/MxlFall/Pandora/actions/runs/50560547833): aprovado nas duas APIs no commit `196f7d2`.
- `node --check .github/scripts/selection-runtime.cjs` e `node app/src/test/js/visual-regression.cjs`: aprovados localmente em 20/12/2026.

## Bloqueios antes do APK Signed

1. Os smokes atuais de seleção e abertura externa passaram nas APIs 29 e 35; repeti-los
   após qualquer mudança futura nesses fluxos. Isso não substitui o teste em aparelho.
2. Decidir se a nubem é obrigatória para a 0.40; se sim, ela é um bloqueio de escopo,
   não uma funcionalidade já disponível.
3. Validar em aparelho físico, inclusive Moto E7, SAF/SD, gestos, mídia, leitores e
   consumo de memória com muitos arquivos.
4. Confirmar a assinatura somente no workflow de release autorizado, sem exposição de
   secrets, e testar a atualização sobre a 0.38 (84) nas APIs 29 e 35.
5. Só então alterar a versão para 0.40/86, gerar o APK Signed e registrar artefato,
   commit e resultados.

## Pendências que não devem ser esquecidas

- Revisão do Conversor e dos Compactados.
- Padronização de menus, barras e comportamento do botão Voltar.
- Revisão de formatos de áudio e consumo de recursos do player.
- Validação de arquivos grandes, memória e branches antes da consolidação final.
- Amostras reais de PSD/PSB/IPV e de livros/compactados com recursos avançados.

## Atualização de 20/12/2026 — preparo para disparo manual

- O mantenedor definiu que Nuvem e editor de vídeo ficam para uma atualização
  futura; suas opções foram ocultadas sem excluir a estrutura. O editor de texto
  decorativo também foi ocultado. Os testes em aparelho físico serão feitos com o
  APK 0.40 assinado, como combinado.
- A revisão estática do Conversor não confirmou falha nova. Nos Compactados, a ação
  “Extrair ZIP” foi tornada acessível nas opções do item, com confirmação nativa.
  Menus e o override do botão Voltar foram conferidos no código atual.
- Nos runs [50564161135](https://github.com/MxlFall/Pandora/actions/runs/50564161135),
  [50564161134](https://github.com/MxlFall/Pandora/actions/runs/50564161134) e
  [50564161181](https://github.com/MxlFall/Pandora/actions/runs/50564161181), os
  checks/JVM, APK debug e seleção nas APIs 29/35 passaram no commit `a5e3965`.
- `app/build.gradle.kts` foi alterado para **0.40 (versionCode 86)**. O maior release
  público localizado continua sendo 0.38/build 84; `applicationId` e a configuração
  de assinatura não foram alterados.
- O workflow de release será disparado manualmente pelo mantenedor porque esta
  sessão recebeu HTTP 403 ao tentar `workflow_dispatch`. O APK, o certificado e o
  teste de atualização 84→86 ainda dependem dessa execução; nenhum merge na `main`
  foi feito.

## Resultado do primeiro disparo manual

- O run [50566337934](https://github.com/MxlFall/Pandora/actions/runs/50566337934)
  gerou o APK assinado 0.40/build 86 e passou no upgrade da API 35. Na API 29, a
  atualização 84→86 também foi instalada, mas o teste leu a interface antes do
  WebView renderizar. O diagnóstico posterior mostrou a home completa; a falha foi no
  roteiro, não na assinatura ou no pacote.
- O script de upgrade foi ajustado em `dc43735` para aguardar os elementos visíveis
  e repetir as asserções. Um novo disparo manual é necessário para confirmar a API
  29 e concluir a validação do artefato.

## Segundo disparo manual

- O run [50567852964](https://github.com/MxlFall/Pandora/actions/runs/50567852964)
  passou no `assemble-release` e na API 29. Na API 35, a atualização foi instalada,
  mas a leitura ADB do XML foi morta com código 137; o diagnóstico posterior também
  mostrou a home completa.
- O roteiro foi endurecido em `8ed7aab` com timeout e até três tentativas para
  falhas transitórias de ADB/XML, sem alterar as asserções. É necessário um novo
  disparo para confirmar uma execução completa nas duas APIs.

## Entrega validada — 20/12/2026

- O run [50568761322](https://github.com/MxlFall/Pandora/actions/runs/50568761322)
  terminou com sucesso no build assinado e nos upgrades das APIs 29 e 35. O APK foi
  produzido a partir do commit `bbcb339` e está disponível em
  [Pandora-signed-release](https://github.com/MxlFall/Pandora/actions/runs/50568761322/artifacts/17342721632).
- SHA-256 do `app-release.apk`:
  `da1b9ad115312782acc12e85e75cdc659410f86bb699f887142b3dd469f53beb`.
  O artefato foi extraído e passou no teste de integridade do ZIP local. O workflow
  confirmou o certificado original, `applicationId`, versão 0.40/build 86, minSdk 29
  e targetSdk 35.
- Testes em aparelhos físicos/Moto E7 e validação de amostras reais de formatos
  avançados continuam pendentes. PR #4 permanece em rascunho; não houve merge na
  `main` nem publicação de release.
