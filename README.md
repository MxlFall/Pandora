# Pandora

Gerenciador de arquivos para Android 10 ou superior. O explorador, a galeria, os leitores, a reprodução de mídia, as operações de arquivos e o conversor fazem parte de uma única instalação. O conteúdo local funciona offline.

Consulte [o acompanhamento da reconstrução](PANDORA_PROGRESSO.md) para conferir a versão, a origem dos arquivos, as limitações de cada módulo, os testes e os dados do APK. A [ordem de trabalho por grupo](docs/ORDEM_DE_TRABALHO_0.40.md) descreve as próximas entregas. Os planos históricos em [docs](docs) servem como referência.

## Desenvolvimento

O ponto de entrada é `PandoraWebActivity`. A interface local está em `app/src/main/assets/pandora`. O projeto usa Kotlin, Android WebView, Media3 e componentes Compose. O catálogo `formats.json` é gerado a partir de `formats.js` no build do Android. O protótipo antigo foi removido do repositório e permanece apenas no histórico do Git.

Use Java 17, Gradle 8.9, plataforma Android 35 e Build Tools 35.0.0. Execute na raiz do projeto em um ambiente com o SDK configurado.

```sh
gradle :app:testDebugUnitTest :app:assembleDebug
node app/src/test/js/visual-regression.cjs
```

O roteiro adicional `node app/src/test/js/android-ui.cjs` requer Playwright e Chromium. Use `CHROMIUM` para informar o caminho do executável e `CAPTURES` para escolher um diretório existente para as capturas. Os dados e a ponte nativa desse teste são simulados.

## Instalação

Para atualizar a versão assinada, use o APK do artefato **Pandora-signed-release** disponível na execução indicada no documento de acompanhamento. Extraia o ZIP do GitHub antes de instalar. A chave original permanece nos secrets do repositório. A compilação debug usa outra assinatura e não serve para atualizar uma instalação de distribuição. Preserve a instalação anterior e os dados se o Android indicar incompatibilidade.
