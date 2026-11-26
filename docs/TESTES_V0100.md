# Pandora v0.10.0 — Teste de desempenho, navegação e modelos de arquivos

Atualização oficial assinada: versão `0.10.0`, código `10`. Hatchable visual v34.

## Antes de testar
- Atualizar o APK **assinado** sobre a v0.9.0. Não desinstalar o aplicativo.
- Para copiar, mover, apagar ou renomear, usar apenas arquivos descartáveis.
- Comparar as operações com Wi-Fi desligado, pois a interface do APK é offline.

## Galeria — tempo de abertura
1. Abrir o Pandora diretamente na nova Home.
2. Abrir Galeria e observar se **as primeiras mídias** aparecem antes da indexação completa.
3. Abrir um álbum, voltar, abrir outro e alternar rapidamente com a aba Arquivos.
4. Na Galeria com muitos arquivos, rolar e confirmar que novos lotes aparecem **automaticamente**, sem renderização de milhares de miniaturas ao mesmo tempo.
5. Fechar o app, abrir novamente e comparar a velocidade (índice em cache).
6. Após criar/copiar arquivo descartável, verificar se a Galeria atualiza o índice.

**Implementação:** consulta inicial reduzida a ~260 itens, índice completo em segundo plano, cache em armazenamento privado com limite de validade, atualizações forçadas quando os arquivos mudam e renderização somente da aba ativa. O desempenho precisa de confirmação em aparelhos reais.

## Visualizador — gesto de imagem
1. Abrir uma pasta com pelo menos três fotos.
2. Sem zoom, deslizar ~30–44 px horizontalmente e verificar próxima/anterior.
3. Fazer pinça e arrastar imagem ampliada: **não deve trocar de arquivo**.
4. Dar dois toques para retornar ao enquadramento e repetir a troca horizontal.
5. Testar com controles visíveis e ocultos.
6. Conferir rotação, propriedades, renomeação e compartilhamento.

## Slideshow
1. Galeria → Álbum → menu ⋮ → **Reproduzir slider**.
2. Configurar intervalo de 5 segundos e testar Nenhum, Deslizar e Esmaecer.
3. Fotos grandes não devem aparecer em faixas progressivas: mostrar miniatura de espera até o original estar decodificado.
4. Verificar pré-carregamento da próxima imagem (depois da primeira), pausa/continuação e troca horizontal.
5. Testar ciclo, ordem aleatória e inversa.
6. Se houver vídeos, testar codec e reprodução com arquivos de teste; comportamento depende do Android WebView.

## Formatos compatíveis
- `PandoraFormats` continua sendo o catálogo compartilhado com **20 famílias e 277 extensões distintas** (282 entradas, contando formatos repetidos em categorias diferentes).
- `syncPandoraVisual` extrai seu JSON do `formats.js` e o coloca em `assets/pandora/formats.json`.
- `PandoraFileCatalog` usa **o mesmo catálogo** para classificar arquivos no Kotlin.
- Testar ícones e Propriedades com `.png`, `.mp4`, `.mp3`, `.pdf`, `.zip`, `.apk`, `.fb2.zip`, `.svg`, `.dng`, `.ttf`, `.rpgmvp`, `.sqlite` e sem extensão.
- Confirmar que uma extensão **reconhecida** sem decodificador continua com seu ícone e dados corretos; não afirmar visualização interna quando ainda não existe.

## O que ainda não foi prometido
- Todas as extensões do catálogo estão classificadas, mas ainda não possuem visualizador próprio.
- Miniaturas podem faltar em codecs e formatos não suportados pelo dispositivo.
- Caches e carregamento por lotes devem melhorar o tempo de resposta, mas as diferenças reais dependem do volume de arquivos, armazenamento e Android.
