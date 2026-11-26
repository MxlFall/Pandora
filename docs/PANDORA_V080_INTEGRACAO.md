# Pandora v0.8.0 — Migração visual Hatchable → Android

## Origem visual e atualização

- Projeto Hatchable: `https://pandora.hatchable.site`, ID `proj_DFf1cUo6CKJQ`.
- Snapshot exportado: **versão 32** (os seis arquivos HTML/CSS/JS/manifests foram conferidos byte a byte contra a fonte na importação).
- Cópia de referência no GitHub: `web-preview/hatchable/`.
- Assets Android gerados localmente a cada build pelo task `syncPandoraVisual` em `app/build.gradle.kts`.
- Script nativo adicional: `app/src/main/assets/pandora/android-adapter.js` (não alterado pela sincronização automática).
- App Android oficial: `app/src/main/java/com/mxlfall/pandora/`.
- A CI agora verifica sintaxe JavaScript e executa `testDebugUnitTest`, `assembleDebug` e `assembleRelease` com a chave permanente em GitHub Actions.
- **A importação do Hatchable para o GitHub ainda exige uma sincronização pelo conector.** Depois que os arquivos atualizados entram em `web-preview/hatchable`, o Gradle replica automaticamente a interface para o APK.

## Como usar

Na Home Kotlin existente, após a permissão de armazenamento, toque **Novo visual Hatchable · Android**. Isso abre a interface visual importada.

A Home antiga e o Explorador Kotlin continuam acessíveis enquanto a integração passa por testes em celular. No novo visual há a opção **Explorador clássico** no menu dos três pontinhos, para alternar para o núcleo existente.

Não é necessário acessar a internet para abrir o layout ou os arquivos de estilo: todos estão empacotados em `assets/pandora/` com o `WebViewAssetLoader`.

## Integração que já existe no código

`PandoraNativeBridge` oferece:
- Descoberta de volumes acessíveis, capacidade e espaço livre **reais** (sem valores DEMO no APK).
- Listagem de pastas e identificação de extensão e categoria.
- Tamanho e data de modificação reais; propriedades recursivas (contagem de pastas/arquivos e soma de bytes).
- Operações assíncronas de criação, renomeação, cópia, corte/movimentação, exclusão para Lixeira, restauração e remoção definitiva de itens na Lixeira.
- Compartilhamento e abertura via intents do Android.
- Miniaturas e visualização de imagens locais pela origem interna segura `https://appassets.androidplatform.net/media/...`, sem acesso público à imagem.
- Aba superior, busca, menus e gestos de navegação da interface Hatchable.

O adaptador `android-adapter.js` substitui os provedores demo por chamadas reais do Android, sem mudar o `app.js` original. As operações nativas são agendadas fora da thread de JavaScript e os resultados voltam a ela por callback.

## Medidas de segurança

- Aceita somente caminhos relativos a raízes reconhecidas de armazenamento; valida cada componente e compara caminhos canônicos.
- Bloqueia tráfego externo e navegação fora do HTML empacotado enquanto a ponte nativa está disponível.
- `WebView` não recebe acesso genérico a `file://` nem `content://`; assets são lidos somente da origem interna.
- Usa política de conteúdo (CSP) com scripts apenas locais e frames proibidos.
- Mantém o sistema de cópia com verificação SHA-256, proteção contra sobrescrita e lixeira com restauração.
- Arquivos de outras aplicações que o Android protege podem permanecer inacessíveis.

## Limitações honestas (v0.8.0)

- **Este é um caminho novo e experimental** ao lado do Explorador Compose anterior; não foi validado ainda em aparelho físico pela automação de CI.
- Galeria baseada na árvore do armazenamento pode demorar ou mostrar apenas resultados parciais em armazenamentos muito grandes. O adaptador limita o número de pastas lidas; a indexação por MediaStore é etapa futura.
- Vídeos/áudios normalmente usam o seletor Android de aplicativos; reprodução integrada completa ainda falta.
- Compactação, extração avançada, conversões, playlist, nuvem, redes, câmera com salvamento e outros módulos ainda precisam de backend real. Nunca devem apresentar conclusão fictícia.
- Prévia Hatchable no navegador continua usando arquivos DEMO; ela é apenas a interface rápida, sem permissões amplas do celular.
- A sincronização é **fonte visual comum**, não sincronização de arquivos do usuário entre navegador e celular.
- A semelhança visual é alta por compartilhar os mesmos arquivos, mas WebView e navegador podem renderizar alguns controles de forma diferente.

## Validação manual indispensável

1. Instale a **v0.8.0 assinada** sobre a versão oficial anterior; não desinstale.
2. Abra `Novo visual Hatchable · Android`; teste sem internet.
3. Confirme volumes e capacidades reais e ausência de pastas `DEMO` que não existam no aparelho.
4. Navegue por pastas e janelas; abra fotos reais, use rotação, zoom e gesto lateral.
5. Use somente arquivos descartáveis para criar, renomear, copiar e mover entre pastas.
6. Envie um arquivo descartável para Lixeira e restaure.
7. Teste `Explorador clássico` como alternativa de segurança.
8. Registre screenshots e erros para corrigir diferenças antes de tornar o novo visual a tela inicial padrão.

**Não trocar o launcher padrão antes dos testes de usabilidade e operações reais.**
