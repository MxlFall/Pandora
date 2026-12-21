# Padrão visual Pandora
- A tela inicial usa a grade original de cinco colunas da v0.15.3, com a posição dos cartões e atalhos preservada. Removida a segunda Biblioteca; Compactados, Vídeo e Aplicativos com nome atualizado.
- Ícones e letras pequenos/médios, ações equivalentes reutilizam ICONS/actionIcons e os vetores nativos existentes. Sem textos descritivos nos atalhos da home.
- Módulos têm listas compactas, grade opcional, filtros com ícones, busca, ordenação e preferências persistentes. Biblioteca usa estante por padrão.
- Ícones reais de aplicativos instalados e APKs: carregamento lazy pelo WebView, PNG pequeno e cache limitado. Outros pacotes mantêm ícone de categoria.
- Preservar cores sépia e tokens de tema claro/escuro. Não redesenhar a tela inicial sem solicitação.
- Reconhecimento de extensão não implica decodificador nativo. Formatos sem suporte específico permanecem reconhecidos, com abertura externa quando disponível.

- Leitores nativos de documentos/áudio reutilizam os recursos mv_* nos controles e menus; miniaturas PDF, CBZ e APK também no explorador e lixeira. A compatibilidade de codecs depende do Android e do leitor correspondente.

## Editor e camadas nativas

- A tela de edição e o painel de camadas reutilizam `PandoraPalettes`: superfície, cartão, texto, texto secundário, borda e destaque dos temas claro, escuro, graphite, ocean e forest. Não foi criada uma paleta nova.
- Espaçamento base de 4/8 dp, cantos de 10–12 dp, áreas de toque de pelo menos 48 dp e rótulos acessíveis são usados nos novos controles. O zoom é visual e não altera a especificação da edição.
- `MediaZoomView` e `CheckerBackground` são reutilizados na composição de camadas; o fundo quadriculado é opcional e o painel informa quando a composição foi validada contra a prévia incorporada.
- A migração completa dos demais módulos para componentes visuais compartilhados permanece como trabalho separado; não se declara conclusão integral do sistema visual pelo editor isolado.
- O tema opcional `vibe` usa a paleta do PDF (`#121212`, `#24221D`, `#494233`, `#C6A45E`, `#E8E0D0`) no WebView e nas Activities nativas. Os temas anteriores continuam disponíveis. O backlog completo está em [PENDENCIAS_PDF.md](PENDENCIAS_PDF.md).
