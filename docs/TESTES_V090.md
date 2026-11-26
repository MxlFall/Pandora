# Pandora v0.9.0 — Verificação do novo visual como aplicativo oficial

Esta versão corrige os quatro problemas encontrados nos screenshots e nos dois vídeos de referência recebidos em 26/11/2026. **Testar operações de modificação somente com arquivos descartáveis.**

## 1. Única tela inicial
- [ ] Atualizar o APK **assinado** sobre a v0.8.0, sem desinstalar.
- [ ] Ao tocar no ícone Pandora, abrir diretamente a Home Hatchable (sem dashboard Compose anterior).
- [ ] Em uma instalação que nunca autorizou armazenamento, o novo fluxo solicita permissão. Ao conceder, a lista deve mostrar os volumes reais.
- [ ] Confirmar funcionamento offline. O layout é empacotado no APK e não acessa `pandora.hatchable.site`.

## 2. Miniaturas
- [ ] Abrir pasta com PNG/JPG/WEBP/GIF e observar miniaturas reais em vez do desenho genérico de imagem.
- [ ] Abrir pasta com MP4/MKV/WebM e confirmar miniaturas quando houver codec Android compatível.
- [ ] Verificar grade com quatro colunas, modo compacto e lista sem sobreposição do nome e miniatura.
- [ ] Abrir imagem e verificar que o visualizador utiliza o arquivo **original**, não a miniatura de 288 px.
- [ ] Confirmar que pastas permanecem com ícone de pasta, não com foto do conteúdo.

## 3. Galeria e desempenho
- [ ] Abrir Galeria pela Home, observar o primeiro carregamento do índice MediaStore; abrir novamente e comparar a resposta.
- [ ] Confirmar arquivos em DCIM, Pictures, Screenshots, pastas de imagem e cartão SD autorizado.
- [ ] Verificar álbuns, agrupamento, fotos/vídeos e filtro de arquivos ocultos.
- [ ] Abrir Galeria e Explorador em abas diferentes e alternar sem que a barra superior altere de altura ou comprima títulos exageradamente.
- [ ] Em muitos arquivos, rolar pelas miniaturas e confirmar que os grandes arquivos originais não são carregados na grade.
- [ ] Em caso de vídeo sem codec suportado, aceitar ícone genérico no lugar de miniatura.

## 4. Visualizador de imagens
- [ ] Imagem abre em fundo preto, controles ocultos.
- [ ] Um toque revela a barra superior e miniaturas; outro toque oculta.
- [ ] Zoom por gesto de pinça; arrastar imagem ampliada.
- [ ] Duplo toque para ampliar ou voltar ao enquadramento padrão.
- [ ] Deslizar horizontalmente sem zoom para próxima imagem e anterior.
- [ ] Girar 90° esquerda, direita e 180°; testar retorno ao enquadramento padrão.
- [ ] Abrir menu de propriedades, renomear imagem real, compartilhar e abrir externamente com Android.

## 5. Apresentação de slides — vídeos de referência
- [ ] Abrir um álbum com pelo menos três fotos e usar menu **Reproduzir slider**.
- [ ] Configurar intervalo de 5 segundos.
- [ ] Testar três animações: **Nenhuma**, **Deslizar**, **Esmaecer**.
- [ ] Alternar os filtros incluir imagens, vídeos, GIFs; ordem aleatória, inversa e apresentação em ciclo.
- [ ] Durante a apresentação, fotos devem ser enquadradas inteiras com faixas pretas quando necessário (sem corte).
- [ ] A contagem do intervalo da foto começa quando a mídia carregou.
- [ ] Tocar na imagem revela/oculta as opções. Deslizar horizontalmente altera a foto.
- [ ] Pausar/continuar, próxima/anterior, repetição e finalização.
- [ ] Para vídeos, o Android WebView pode depender de codecs e formato; testar reprodução e busca no fluxo de vídeo.

## 6. Compatibilidade e segurança
- [ ] Menu de criar, selecionar, copiar, mover, renomear, compartilhar, Lixeira e propriedades devem continuar presentes.
- [ ] Mover um arquivo de teste entre duas pastas; conferir integridade de origem/destino antes de apagar qualquer arquivo importante.
- [ ] Não permitir acesso a arquivos de fora das raízes autorizadas.
- [ ] Verificar teste unitário, compilação e assinatura no workflow GitHub Actions.

## Sincronização
- **Hatchable v33:** prévia visual com exemplos, sem acesso a todos os arquivos do celular.
- **GitHub v0.9.0:** mesmos HTML/CSS/JS compartilhados e adaptador nativo Kotlin.
- O Android incorpora os arquivos de `web-preview/hatchable` no Gradle a cada build.
- Alterações realizadas diretamente no Hatchable precisam ser sincronizadas para o repositório; depois desse passo, o build incorpora o mesmo visual automaticamente.
