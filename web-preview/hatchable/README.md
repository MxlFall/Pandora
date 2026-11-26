# Pandora — Espelho da interface Hatchable

Origem: `https://pandora.hatchable.site/` — projeto `proj_DFf1cUo6CKJQ`, versão **32**.

Estes seis arquivos foram copiados do projeto Hatchable pelo conector, sem editar a interface original. Este diretório é um **snapshot da interface web**, não o código de gerenciamento real do aparelho.

## Mapa de arquivos
- `app.js` — SHA-256 de origem: `67351e9467b0a27aa812a829d6436551a56514a1e9b782eb13995e2eaa5e3241`
- `formats.js` — SHA-256 de origem: `a0bfa6c5b96cef11e3d2a1d2562f5eaab12a25a3db98905355602db7e238c95e`
- `image-viewer.js` — SHA-256 de origem: `42ad2d9bfac5f0a2430bc83ca0c0941f3df814a9d13ea5c7296b00ad25ba1df1`
- `index.html` — SHA-256 de origem: `02f8dda946ff2413062d67b434e34cff6e2e03972daf8b683fd312f750a34828`
- `manifest.webmanifest` — SHA-256 de origem: `df2fa169a4f303b31640ad901127991a62ebba51611fc1634296e84172880fd7`
- `style.css` — SHA-256 de origem: `969d351c97d00f71c955b7fe7fecf48f7879ee2a0746d14223262c281ca0fbae`

## Diferença fundamental
- **Hatchable:** protótipo web com dados de exemplo (`DEMO`) e arquivos escolhidos no navegador.
- **Android:** gerenciador nativo Kotlin com permissões e operações reais; assinatura e versionamento oficiais.

**Não** publicar esta cópia como substituta da versão Android sem adaptar o acesso ao armazenamento. O arquivo `app.js` começa com a descrição `protótipo de interface, sem acesso ao armazenamento real`.

## Política de evolução
1. Mudança visual: alterar a interface web, testar no Hatchable e aprovar.
2. Sincronizar os mesmos arquivos aqui, versionando a origem.
3. Ajustar/validar o núcleo nativo de arquivos Android e suas APIs de comunicação.
4. Gerar APK **assinado** somente quando testes e CI passarem.
5. Marcar na documentação o que funciona de verdade, o que é apenas demo e eventuais diferenças.

A sincronização inicial dos arquivos é manual pelo conector; **não existe ainda replicação automática** das alterações feitas diretamente no Hatchable para o GitHub, nem vice-versa.
