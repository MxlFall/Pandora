# Pandora: Hatchable como bancada visual e GitHub como Android oficial

> **Documento histórico.** O diretório `web-preview/hatchable` foi removido do
> repositório. Este texto preserva o registro da proposta original e não
> descreve a arquitetura atual. Consulte `README.md` e `PANDORA_PROGRESSO.md`
> para a interface Android atual e seus assets locais.

## Decisão arquitetural

O layout do Hatchable está escrito em HTML/CSS/JavaScript puro. O Pandora Android existente usa Kotlin + Jetpack Compose. A correspondência visual perfeita por reescrita manual em Compose não é garantida.

### Estratégia recomendada: uma interface web empacotada localmente e um núcleo Android nativo

- Preservar `web-preview/hatchable` como snapshot verificável da versão Hatchable.
- Evoluir uma camada visual compartilhada baseada nos mesmos HTML/CSS/JS, carregada no Android com `WebViewAssetLoader` em URL local (`appassets.androidplatform.net`), sem dependência do site remoto.
- Em produção, substituir a simulação `DEMO` por um adaptador JavaScript assíncrono que consuma chamadas nativas Kotlin para listar, buscar, copiar, mover, renomear, consultar metadados, gerenciar mídia e permissões.
- No Hatchable, manter um adaptador de demonstração que reproduza a mesma interface mas **nunca alegue acesso pleno ao dispositivo**.
- Código visual compartilhado é o mesmo; dados/provedores são diferentes por natureza. O núcleo Android continua sendo o oficial e offline.
- Restringir a ponte JavaScript à origem local conhecida; não permitir execução de JS arbitrário de arquivos do usuário, nem expor métodos destrutivos sem validação/confirmacão. Proteger contra caminhos fora da área concedida.
- Não incluir chave de assinatura ou segredos em arquivos web, Hatchable ou assets Android. A assinatura permanece no GitHub Actions Secrets.

## Já verificado no Hatchable v32
- `public/index.html`: cabeçalho, janelas, pesquisa, barra inferior, visor de imagens.
- `public/style.css`: paleta marrom e bege, grades, menus compactos, estilos da galeria e visualizador.
- `public/app.js`: gerenciador de interface com arquivos DEMO, seleção, visualizações, janelas, galeria.
- `public/formats.js`: catálogo de formatos e identificação por extensão (não garante decodificação).
- `public/image-viewer.js`: zoom, rotação, gestos e propriedades na experiência web.
- `public/manifest.webmanifest`: metadados PWA.

## Migração incremental segura
1. **Exportação da referência** — realizada em `web-preview/hatchable`.
2. **Protótipo Android isolado** — mostrar a interface visual offline a partir de assets locais; manter o Explorador Compose antigo como acesso aos dados reais até haver ponte segura.
3. **Ponte de armazenamento** — operações reais assíncronas em Kotlin com SAF/gerenciamento amplo conforme permissões, tratamento de falhas e testes em arquivos descartáveis.
4. **Módulos** — Galeria, Música, Biblioteca, Vídeos, Conversor, Compactador, Lixeira compartilham o mesmo backend Android.
5. **Troca da tela padrão** somente após equivalência funcional comprovada em aparelhos reais.
6. **Rotina de mudanças pareadas:** Hatchable recebe a mudança visual e deploy; GitHub recebe o mesmo código e só publica APK assinado após CI e testes. Uma versão web não corresponde automaticamente a uma versão de APK.

## Restrições honestas
- O Hatchable não consegue gerenciar todos os arquivos do aparelho apenas por ser aberto num navegador.
- O APK não pode executar o JavaScript da web como se isso lhe concedesse permissões do Android.
- O modo offline exige empacotar HTML/CSS/JS localmente; não depender de `https://pandora.hatchable.site`.
- Uma interface visual comum não significa que todo recurso estará implementado em ambas as plataformas. A tela deve indicar recursos simulados/inexistentes.
- Alterações feitas no Hatchable fora deste fluxo **não aparecerão automaticamente no GitHub** até haver mecanismo autenticado de sincronização.
