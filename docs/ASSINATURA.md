# Assinatura permanente do Pandora

**Nunca publique a chave JKS, senhas ou valores de secrets no repositório.**

## Estado atual — 20/12/2026

- Identificador oficial: `com.mxlfall.pandora`.
- A fonte atual está em `0.40` (`versionCode 86`), gerada a partir do commit
  `bbcb339` na branch `vibe/pandora-039-3f2f4d`.
- O release usa as variáveis de ambiente configuradas no workflow e a chave original
  do proprietário. O mantenedor informa que os quatro secrets já estão configurados.
  Esta sessão não conseguiu listar os secrets porque o GitHub recusou a consulta com
  `HTTP 403: Resource not accessible by integration`; nenhum valor foi lido.
- O certificado esperado pelo workflow é `dd8b245f3840c7ad6ad9b1c11048c35ec5703ac6275940822854f7e9364a569d`.
  A confirmação efetiva acontece no build de release, com `apksigner`.

## Antes de gerar o APK Signed 0.40

1. Concluir o código e as validações dos grupos, sem marcar item como pronto só por
   compilar.
2. Alterar somente então `versionCode = 86` e `versionName = "0.40"`.
3. Executar o workflow `Pandora Signed Release` manualmente somente com autorização
   explícita do mantenedor.
4. Conferir certificado, `applicationId`, `minSdk 29`, `targetSdk 35` e versão 86.
5. Testar a atualização sobre a 0.38 (84) nas APIs 29 e 35 e registrar o artefato,
   o commit e os resultados em `PANDORA_PROGRESSO.md`.

## Compatibilidade de atualização

Para atualizar sem apagar dados, são necessários o mesmo `applicationId`, a mesma
chave de assinatura e um `versionCode` maior. O APK debug usa outra assinatura e não
deve ser instalado por cima da versão de distribuição sem backup e avaliação do
Android. Em emuladores descartáveis, use sempre uma instalação limpa para os testes.

## Segurança

- Nunca commitar `*.jks`, `*.keystore`, senhas ou arquivos com secrets.
- Não colocar segredos em issues, comentários, capturas ou logs.
- Preservar a chave original fora do repositório; sem ela não há atualização transparente.
- Se um segredo vazar, reavaliar a segurança e a cadeia de distribuição.

## Entrega 0.40 — 20/12/2026

- O run [50568761322](https://github.com/MxlFall/Pandora/actions/runs/50568761322)
  terminou com sucesso no `assemble-release` e nos upgrades das APIs 29 e 35.
- APK assinado: [Pandora-signed-release](https://github.com/MxlFall/Pandora/actions/runs/50568761322/artifacts/17342721632).
  O arquivo `app-release.apk` tem SHA-256
  `da1b9ad115312782acc12e85e75cdc659410f86bb699f887142b3dd469f53beb`.
- O `apksigner` confirmou o certificado esperado `dd8b245f3840c7ad6ad9b1c11048c35ec5703ac6275940822854f7e9364a569d`;
  o `aapt` confirmou `com.mxlfall.pandora`, versão 0.40/build 86, minSdk 29 e targetSdk 35.
- A atualização 0.38/build 84 → 0.40/build 86 e a navegação Início/Música/Voltar
  passaram nos emuladores das APIs 29 e 35. O APK extraído do artefato também passou
  no teste de integridade do ZIP local.
- Testes em aparelhos físicos, inclusive Moto E7, e amostras reais de formatos avançados
  continuam pendentes. Nenhum merge na `main` ou publicação de release foi feito.
