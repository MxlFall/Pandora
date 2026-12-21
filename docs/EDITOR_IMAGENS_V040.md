# Editor de imagens — interface dedicada v0.40

## Decisão de arquitetura

A edição usa uma superfície nativa em tela cheia hospedada pelo `PandoraMediaActivity`, na implementação única de `PandoraImageEditorDialog`. Não foi criada uma segunda atividade nem uma rota WebView paralela. Isso preserva a sessão, o bridge, a abertura externa, a galeria e o retorno ao visualizador sem duplicar o motor de edição.

## Interface e comportamento

- Barra superior com voltar, título, desfazer, refazer e salvar cópia.
- Prévia central com comparação original/editada, pinça para zoom e arraste para deslocamento. O zoom é somente visual e é reiniciado ao entrar em recorte ou desenho para preservar as coordenadas das ferramentas.
- Barra inferior com Transformar, Recorte, Filtros, Desenho e Redimensionar, com ícone, texto e estado selecionado.
- Painel de opções rolável com Cancelar ferramenta/Aplicar. Cancelar restaura a especificação e o histórico do início da ferramenta.
- Histórico limitado a 40 especificações; comparar não cria entrada no histórico.
- Voltar fecha primeiro a ferramenta ativa. Com alterações não salvas, oferece continuar editando, descartar ou salvar cópia.
- Exportação continua como cópia segura, com PNG/JPEG e qualidade JPEG; não há sobrescrita implícita nem achatamento de PSD/IPV.
- Depois de uma cópia bem-sucedida, o estado salvo é registrado para não solicitar descarte innecesário ao voltar.
- Redimensionar usa as dimensões reais da imagem e a orientação EXIF, não as dimensões da prévia de 640 px.

## Validação

- Regressão de instrumentação verifica que comparação e zoom não modificam a especificação da edição.
- Os testes de gestos, recorte, desenho, rotação e exportação existente permanecem no `PandoraImageEditorEngineInstrumentedTest`.
- A compilação, os testes JVM/JS e a execução no emulador API 29 são acompanhados pelos workflows existentes; testes físicos e telas grandes continuam pendentes até evidência em aparelho.
- Resultado final no commit `197842e`: [editor API 29](https://github.com/MxlFall/Pandora/actions/runs/50868678826), checks/JVM e debug APK passaram.
